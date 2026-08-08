package pt.finances.management.invoice.ocr;

import pt.finances.management.invoice.model.TextToken;
import pt.finances.management.invoice.model.VisualLine;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class OcrAttemptScorer {

    private static final Pattern MONEY_PATTERN = Pattern.compile("\\b\\d{1,5}[,.]\\d{2}\\b");
    private static final Pattern DATE_PATTERN = Pattern.compile("\\b\\d{1,2}[-/.]\\d{1,2}[-/.]\\d{2,4}\\b|\\b\\d{4}[-/.]\\d{1,2}[-/.]\\d{1,2}\\b");
    private static final Pattern LETTER_PATTERN = Pattern.compile("\\p{L}");
    private static final Pattern DIGIT_PATTERN = Pattern.compile("\\d");
    private static final Pattern PUNCTUATION_ONLY = Pattern.compile("[\\p{Punct}\\p{IsPunctuation}\\s]+");
    private static final Set<String> RECEIPT_VOCABULARY = Set.of(
            "fatura",
            "recibo",
            "total",
            "euros",
            "iva",
            "nif",
            "atcud",
            "cartao",
            "bancario",
            "certificado",
            "processado",
            "programa",
            "desconto",
            "imediato",
            "gasolina",
            "combustivel"
    );

    public Score score(String rawText, List<TextToken> tokens, List<VisualLine> visualLines) {
        List<TextToken> safeTokens = tokens == null ? List.of() : tokens;
        if (safeTokens.isEmpty()) {
            return new Score(0, 0, 0, 0, 0, 0, List.of("NO_TOKENS"));
        }

        List<Double> confidences = safeTokens.stream()
                .map(TextToken::sourceConfidence)
                .map(this::clamp)
                .sorted(Comparator.naturalOrder())
                .toList();
        double mean = confidences.stream().mapToDouble(Double::doubleValue).average().orElse(0);
        double median = median(confidences);
        double above50 = ratio(confidences.stream().filter(value -> value >= 0.50).count(), confidences.size());
        double above70 = ratio(confidences.stream().filter(value -> value >= 0.70).count(), confidences.size());
        double above85 = ratio(confidences.stream().filter(value -> value >= 0.85).count(), confidences.size());

        long useful = safeTokens.stream().filter(this::usefulToken).count();
        long punctuationOnly = safeTokens.stream().filter(token -> punctuationOnly(token.text())).count();
        long singleCharacter = safeTokens.stream().filter(token -> normalizedToken(token.text()).length() == 1).count();
        long zeroConfidence = safeTokens.stream().filter(token -> token.sourceConfidence() <= 0.02).count();
        long garbage = safeTokens.stream().filter(this::garbageToken).count();
        long alphabeticWords = safeTokens.stream().filter(token -> alphabeticWord(token.text())).count();

        String normalizedText = normalizeText(rawText == null ? "" : rawText);
        int vocabularyHits = vocabularyHits(normalizedText);
        int moneyMatches = countMatches(MONEY_PATTERN, normalizedText);
        int dateMatches = countMatches(DATE_PATTERN, normalizedText);
        double lineShape = lineShapeScore(visualLines);
        double usefulRatio = ratio(useful, safeTokens.size());
        double coverage = Math.min(1.0, useful / 70.0);
        double vocabularyScore = Math.min(1.0, vocabularyHits / 7.0);
        double numericPatternScore = Math.min(1.0, (moneyMatches + dateMatches) / 7.0);
        double alphabeticCoverage = Math.min(1.0, alphabeticWords / 45.0);

        double negative = ratio(punctuationOnly, safeTokens.size()) * 0.10
                + ratio(singleCharacter, safeTokens.size()) * 0.06
                + ratio(zeroConfidence, safeTokens.size()) * 0.12
                + ratio(garbage, safeTokens.size()) * 0.13;

        double quality = mean * 0.25
                + median * 0.20
                + usefulRatio * 0.16
                + above50 * 0.07
                + above70 * 0.09
                + above85 * 0.04
                + coverage * 0.05
                + alphabeticCoverage * 0.04
                + vocabularyScore * 0.07
                + numericPatternScore * 0.05
                + lineShape * 0.04
                - negative;

        List<String> reasons = new ArrayList<>();
        reasons.add("MEAN_CONFIDENCE");
        reasons.add("MEDIAN_CONFIDENCE");
        reasons.add("USEFUL_TOKEN_RATIO");
        if (vocabularyHits > 0) {
            reasons.add("PORTUGUESE_RECEIPT_VOCABULARY");
        }
        if (moneyMatches > 0) {
            reasons.add("MONEY_PATTERNS");
        }
        if (dateMatches > 0) {
            reasons.add("DATE_PATTERNS");
        }
        if (negative > 0.12) {
            reasons.add("GARBAGE_TOKEN_PENALTY");
        }

        return new Score(
                round(mean),
                round(median),
                round(usefulRatio),
                round(above70),
                round(above85),
                round(clamp(quality)),
                reasons
        );
    }

    private boolean usefulToken(TextToken token) {
        String text = normalizedToken(token.text());
        if (text.length() < 2 || punctuationOnly(text)) {
            return false;
        }
        return (LETTER_PATTERN.matcher(text).find() || DIGIT_PATTERN.matcher(text).find())
                && token.sourceConfidence() >= 0.20;
    }

    private boolean garbageToken(TextToken token) {
        String text = normalizedToken(token.text());
        if (text.isBlank()) {
            return true;
        }
        if (punctuationOnly(text)) {
            return true;
        }
        long digits = text.chars().filter(Character::isDigit).count();
        long letters = text.chars().filter(Character::isLetter).count();
        long punctuation = text.chars().filter(ch -> !Character.isLetterOrDigit(ch)).count();
        boolean noisyMixedToken = text.length() >= 8
                && digits > 0
                && letters > 0
                && punctuation > 1
                && !text.startsWith("atcud");
        boolean repeatedNoise = text.matches(".*([|_/\\\\~^])\\1{2,}.*");
        return noisyMixedToken || repeatedNoise;
    }

    private boolean alphabeticWord(String value) {
        String text = normalizedToken(value);
        long letters = text.chars().filter(Character::isLetter).count();
        return letters >= 3 && letters >= text.length() * 0.65;
    }

    private boolean punctuationOnly(String value) {
        return value == null || value.isBlank() || PUNCTUATION_ONLY.matcher(value).matches();
    }

    private int vocabularyHits(String normalizedText) {
        int hits = 0;
        for (String word : RECEIPT_VOCABULARY) {
            if (normalizedText.contains(word)) {
                hits++;
            }
        }
        return hits;
    }

    private int countMatches(Pattern pattern, String text) {
        Matcher matcher = pattern.matcher(text);
        int count = 0;
        while (matcher.find()) {
            count++;
        }
        return count;
    }

    private double lineShapeScore(List<VisualLine> visualLines) {
        List<VisualLine> lines = visualLines == null ? List.of() : visualLines;
        if (lines.isEmpty()) {
            return 0.0;
        }
        long plausible = lines.stream()
                .filter(line -> line.text() != null && line.text().strip().length() >= 4)
                .filter(line -> line.width() > 0.04 && line.height() > 0.004)
                .count();
        return ratio(plausible, lines.size());
    }

    private String normalizedToken(String value) {
        return normalizeText(value == null ? "" : value).strip();
    }

    private String normalizeText(String value) {
        String decomposed = Normalizer.normalize(value, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "");
        return decomposed.toLowerCase(Locale.ROOT);
    }

    private double median(List<Double> sortedValues) {
        if (sortedValues.isEmpty()) {
            return 0.0;
        }
        int middle = sortedValues.size() / 2;
        if (sortedValues.size() % 2 == 1) {
            return sortedValues.get(middle);
        }
        return (sortedValues.get(middle - 1) + sortedValues.get(middle)) / 2.0;
    }

    private double ratio(long numerator, long denominator) {
        return denominator <= 0 ? 0.0 : numerator / (double) denominator;
    }

    private double clamp(double value) {
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            return 0.0;
        }
        return Math.max(0.0, Math.min(1.0, value));
    }

    private double round(double value) {
        return BigDecimal.valueOf(value).setScale(4, RoundingMode.HALF_UP).doubleValue();
    }

    public record Score(
            double meanConfidence,
            double medianConfidence,
            double usefulTokenRatio,
            double confidenceAtLeast70Ratio,
            double confidenceAtLeast85Ratio,
            double qualityScore,
            List<String> reasons
    ) {
        public Score {
            reasons = reasons == null ? List.of() : List.copyOf(reasons);
        }
    }
}
