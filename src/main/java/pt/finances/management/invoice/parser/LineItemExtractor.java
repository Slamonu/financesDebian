package pt.finances.management.invoice.parser;

import pt.finances.management.invoice.model.LineItem;
import pt.finances.management.invoice.model.ReconstructedRow;
import pt.finances.management.invoice.model.RowClassification;
import pt.finances.management.invoice.model.RowRole;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

public class LineItemExtractor {

    private static final Pattern DATED_ROW_PATTERN = Pattern.compile("^\\s*(\\d{4}-\\d{2}-\\d{2})\\s+(\\d{1,2}:\\d{2})\\s+(.*)$");
    private static final Pattern TAX_AMOUNT_PATTERN = Pattern.compile("\\(?\\s*(\\d{1,2})(?:[,.]0+)?\\s*%\\s+([+-]?(?:\\d{1,3}(?:[ .]\\d{3})+|\\d{1,8})[,.]\\d{2})");
    private static final Pattern FUEL_ROW_PATTERN = Pattern.compile(
            "^(.*?)\\s+(\\d{1,5}[,.]\\d{1,3})\\s*(l|lt|litro|litros)\\s+(\\d{1,4}[,.]\\d{2,4})\\s+(\\d{1,6}[,.]\\d{2})\\s*$",
            Pattern.CASE_INSENSITIVE
    );
    private static final Set<String> FUEL_PRODUCT_TERMS = Set.of("gasolina", "gasoleo", "diesel", "combustivel");

    private final PortugueseNumberParser numberParser;

    public LineItemExtractor(PortugueseNumberParser numberParser) {
        this.numberParser = numberParser;
    }

    public List<LineItem> extract(List<ReconstructedRow> rows, List<RowClassification> classifications) {
        Map<String, RowClassification> byRowId = classifications.stream()
                .collect(Collectors.toMap(RowClassification::rowId, Function.identity()));
        List<LineItem> items = new ArrayList<>();
        int itemIndex = 1;
        for (ReconstructedRow row : rows) {
            RowClassification classification = byRowId.get(row.id());
            if (classification == null || classification.role() != RowRole.ITEM || classification.confidence() < 0.68) {
                continue;
            }
            parseLineItem(row, classification, itemIndex).ifPresent(item -> {
                items.add(item);
            });
            if (items.size() == itemIndex) {
                itemIndex++;
            }
        }
        return items;
    }

    private Optional<LineItem> parseLineItem(ReconstructedRow row, RowClassification classification, int index) {
        Matcher datedMatcher = DATED_ROW_PATTERN.matcher(row.rawText());
        if (datedMatcher.find()) {
            return parseDatedRow(row, classification, index, datedMatcher);
        }
        if (looksLikeNoisyFuelRow(row.rawText())) {
            return parseConservativeFuelRow(row, classification, index);
        }
        Matcher fuelMatcher = FUEL_ROW_PATTERN.matcher(row.rawText().strip());
        if (fuelMatcher.find()) {
            return parseFuelRow(row, classification, index, fuelMatcher);
        }
        return parseGenericAmountRow(row, classification, index);
    }

    private Optional<LineItem> parseDatedRow(ReconstructedRow row,
                                            RowClassification classification,
                                            int index,
                                            Matcher datedMatcher) {
        String transactionDate = datedMatcher.group(1);
        String transactionTime = datedMatcher.group(2);
        String body = datedMatcher.group(3);
        Matcher taxMatcher = TAX_AMOUNT_PATTERN.matcher(body);
        if (!taxMatcher.find()) {
            return parseGenericAmountRow(row, classification, index);
        }

        String name = cleanItemName(body.substring(0, taxMatcher.start()));
        if (!isUsableName(name)) {
            return Optional.empty();
        }

        BigDecimal lineTotal = numberParser.parseMoney(taxMatcher.group(2)).orElse(null);
        BigDecimal taxRate = numberParser.parseDecimal(taxMatcher.group(1)).orElse(null);
        return Optional.of(new LineItem(
                "item-%04d".formatted(index),
                itemType(name),
                name,
                null,
                null,
                null,
                null,
                null,
                lineTotal,
                lineTotal,
                taxRate,
                inferredCategory(name),
                classification.confidence(),
                List.of(row.id()),
                transactionDate,
                transactionTime
        ));
    }

    private Optional<LineItem> parseFuelRow(ReconstructedRow row,
                                           RowClassification classification,
                                           int index,
                                           Matcher fuelMatcher) {
        String name = cleanItemName(fuelMatcher.group(1));
        if (!isUsableName(name)) {
            return Optional.empty();
        }
        BigDecimal quantity = numberParser.parseDecimal(fuelMatcher.group(2)).orElse(null);
        String unit = fuelMatcher.group(3).toUpperCase();
        BigDecimal unitPrice = numberParser.parseDecimal(fuelMatcher.group(4)).orElse(null);
        BigDecimal lineTotal = numberParser.parseMoney(fuelMatcher.group(5)).orElse(null);

        return Optional.of(new LineItem(
                "item-%04d".formatted(index),
                "FUEL",
                name,
                quantity,
                unit,
                unitPrice,
                null,
                null,
                lineTotal,
                lineTotal,
                null,
                "fuel",
                classification.confidence(),
                List.of(row.id()),
                null,
                null
        ));
    }

    private Optional<LineItem> parseConservativeFuelRow(ReconstructedRow row, RowClassification classification, int index) {
        String name = conservativeFuelName(row.rawText());
        if (!isUsableName(name)) {
            return Optional.empty();
        }
        return Optional.of(new LineItem(
                "item-%04d".formatted(index),
                "FUEL",
                name,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                "fuel",
                Math.min(0.78, classification.confidence()),
                List.of(row.id()),
                null,
                null
        ));
    }

    private Optional<LineItem> parseGenericAmountRow(ReconstructedRow row, RowClassification classification, int index) {
        List<BigDecimal> values = numberParser.moneyValues(row.rawText());
        if (values.isEmpty()) {
            return Optional.empty();
        }
        Matcher matcher = PortugueseNumberParser.MONEY_PATTERN.matcher(row.rawText());
        if (!matcher.find()) {
            return Optional.empty();
        }
        String name = cleanItemName(row.rawText().substring(0, matcher.start()));
        if (!isUsableName(name)) {
            return Optional.empty();
        }
        BigDecimal lineTotal = values.getLast().setScale(2, RoundingMode.HALF_UP);
        return Optional.of(new LineItem(
                "item-%04d".formatted(index),
                itemType(name),
                name,
                null,
                null,
                null,
                null,
                null,
                lineTotal,
                lineTotal,
                null,
                inferredCategory(name),
                Math.min(0.72, classification.confidence()),
                List.of(row.id()),
                null,
                null
        ));
    }

    private String cleanItemName(String name) {
        return name == null ? "" : name
                .replaceAll("(?i)\\bdebito\\s+a\\b.*$", "")
                .replaceAll("(?i)\\bpagamento\\b.*$", "")
                .replaceAll("\\s*\\(?\\s*$", "")
                .replaceAll("^[*#\\-\\s]+", "")
                .replaceAll("\\s{2,}", " ")
                .strip();
    }

    private boolean looksLikeNoisyFuelRow(String rawText) {
        String normalized = TextNormalizer.normalize(rawText);
        boolean fuelLike = SemanticTextMatcher.bestTokenMatch(normalized, FUEL_PRODUCT_TERMS, 0.74).isPresent();
        return fuelLike && numberParser.decimalValues(rawText).size() >= 3 && !normalized.contains("litro");
    }

    private String conservativeFuelName(String rawText) {
        return SemanticTextMatcher.tokens(rawText)
                .stream()
                .filter(token -> SemanticTextMatcher.bestTokenMatch(token, FUEL_PRODUCT_TERMS, 0.74).isPresent())
                .findFirst()
                .orElseGet(() -> cleanItemName(rawText.replaceAll("\\d.*$", "")));
    }

    private boolean isUsableName(String name) {
        if (name == null || name.length() < 2) {
            return false;
        }
        long letters = name.chars().filter(Character::isLetter).count();
        long digits = name.chars().filter(Character::isDigit).count();
        return letters >= 2 && digits <= Math.max(6, name.length() / 2);
    }

    private String itemType(String name) {
        String normalized = TextNormalizer.normalize(name);
        if (normalized.contains("portagem") || normalized.contains("servico")) {
            return "SERVICE";
        }
        return "PRODUCT";
    }

    private String inferredCategory(String name) {
        String normalized = TextNormalizer.normalize(name);
        if (normalized.contains("gasoleo")
                || normalized.contains("gasolina")
                || normalized.contains("diesel")
                || normalized.contains("combustivel")) {
            return "fuel";
        }
        if (normalized.contains("portagem")) {
            return "toll";
        }
        return null;
    }
}
