package pt.finances.management.invoice.parser;

import pt.finances.management.invoice.model.Adjustment;
import pt.finances.management.invoice.model.Amounts;
import pt.finances.management.invoice.model.CandidateValue;
import pt.finances.management.invoice.model.EvidenceSource;
import pt.finances.management.invoice.model.LineItem;
import pt.finances.management.invoice.model.ReconstructedRow;
import pt.finances.management.invoice.model.RowClassification;
import pt.finances.management.invoice.model.RowRole;
import pt.finances.management.invoice.model.TextToken;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

class LineItemFinancialReconstructor {

    private static final BigDecimal CENT_TOLERANCE = new BigDecimal("0.02");
    private static final BigDecimal ITEM_ARITHMETIC_TOLERANCE = new BigDecimal("0.05");
    private static final Set<String> FUEL_TERMS = Set.of("gasolina", "gasoleo", "diesel", "combustivel");
    private static final Pattern NUMERIC_TOKEN_PATTERN = Pattern.compile("[+\\-]?[0-9OIl|SGBg)]+(?:[,.][0-9OIl|SGBg)]+)?");

    private final PortugueseNumberParser numberParser = new PortugueseNumberParser();

    LineItemFinancialReconstructionResult reconstruct(List<LineItem> lineItems,
                                                      List<Adjustment> adjustments,
                                                      Amounts amounts,
                                                      List<FieldExtractionSource> sources) {
        List<LineItem> safeItems = lineItems == null ? List.of() : lineItems;
        List<Adjustment> safeAdjustments = adjustments == null ? List.of() : adjustments;
        if (safeItems.isEmpty()) {
            return new LineItemFinancialReconstructionResult(safeItems, safeAdjustments, List.of());
        }

        List<CandidateValue> debugCandidates = new ArrayList<>();
        List<LineItem> reconstructedItems = new ArrayList<>();
        Map<String, SelectedDiscount> selectedDiscounts = new LinkedHashMap<>();
        boolean singleItemDiscountDocument = safeItems.size() == 1
                && safeAdjustments.size() == 1
                && amounts != null
                && amounts.grossTotal() != null;

        for (int itemIndex = 0; itemIndex < safeItems.size(); itemIndex++) {
            LineItem item = safeItems.get(itemIndex);
            List<ItemRowContext> itemRows = itemRowsForIndex(sources, itemIndex);
            if (!isFuelLike(item, itemRows)) {
                reconstructedItems.add(item);
                continue;
            }
            List<ItemNumericCandidate> numericCandidates = itemRows.stream()
                    .flatMap(context -> itemNumericCandidates(context, item).stream())
                    .toList();
            numericCandidates.forEach(candidate -> debugCandidates.add(toCandidateValue(item, candidate)));

            SelectedItemValues selected = selectItemValues(item, numericCandidates);
            debugCandidates.addAll(selectedLineCandidates(item, selected));
            String rawDescription = rawDescription(item, itemRows);
            String displayName = displayName(rawDescription, item);
            String semanticProductType = semanticProductType(rawDescription, item);

            Optional<DiscountLink> link = discountLink(item, safeItems, safeAdjustments, sources);
            SelectedDiscount selectedDiscount = null;
            if (link.isPresent()) {
                Adjustment adjustment = safeAdjustments.getFirst();
                List<DiscountAmountCandidate> discountCandidates = discountCandidates(sources, 0, selected.preDiscountAmount());
                discountCandidates.forEach(candidate -> debugCandidates.add(toCandidateValue(adjustment, candidate)));
                selectedDiscount = selectDiscount(
                        adjustment,
                        discountCandidates,
                        selected.preDiscountAmount(),
                        amounts == null ? null : amounts.grossTotal(),
                        singleItemDiscountDocument
                ).orElse(null);
                if (selectedDiscount != null) {
                    selectedDiscounts.put(adjustment.id(), selectedDiscount);
                    debugCandidates.add(selectedAdjustmentCandidate(adjustment, selectedDiscount));
                }
            }

            if (singleItemDiscountDocument
                    && selected.preDiscountAmount() != null
                    && selectedDiscount == null
                    && link.isPresent()) {
                BigDecimal derivedDiscount = selected.preDiscountAmount()
                        .subtract(amounts.grossTotal())
                        .setScale(2, RoundingMode.HALF_UP);
                if (derivedDiscount.signum() >= 0) {
                    Adjustment adjustment = safeAdjustments.getFirst();
                    selectedDiscount = new SelectedDiscount(
                            derivedDiscount,
                            EvidenceSource.DERIVED,
                            0.66,
                            List.of(
                                    "DERIVED_FROM_PRE_DISCOUNT_AMOUNT_AND_TOTAL",
                                    "SINGLE_ITEM_DOCUMENT",
                                    "DISCOUNT_IMMEDIATELY_FOLLOWS_ITEM"
                            ),
                            adjustment.evidenceIds()
                    );
                    selectedDiscounts.put(adjustment.id(), selectedDiscount);
                    debugCandidates.add(derivedAdjustmentCandidate(adjustment, selectedDiscount));
                }
            }

            if (singleItemDiscountDocument
                    && selected.preDiscountAmount() == null
                    && selectedDiscount != null
                    && amounts.grossTotal() != null
                    && selectedDiscount.source() != EvidenceSource.DERIVED) {
                BigDecimal derivedPreDiscount = amounts.grossTotal()
                        .add(selectedDiscount.amount())
                        .setScale(2, RoundingMode.HALF_UP);
                selected = selected.withPreDiscountAmount(
                        derivedPreDiscount,
                        0.62,
                        List.of("DERIVED_FROM_DISCOUNT_AMOUNT_AND_TOTAL", "SINGLE_ITEM_DOCUMENT")
                );
                debugCandidates.add(derivedLineCandidate(
                        item,
                        "/lineItems/%s/preDiscountAmount".formatted(item.id()),
                        derivedPreDiscount,
                        0.62,
                        selected.preDiscountEvidenceIds(),
                        List.of("DERIVED_FROM_DISCOUNT_AMOUNT_AND_TOTAL", "SINGLE_ITEM_DOCUMENT")
                ));
            }

            BigDecimal finalAmount = selected.finalAmount();
            double finalConfidence = selected.finalAmountConfidence();
            List<String> finalReasons = new ArrayList<>(selected.finalAmountReasons());
            List<String> finalEvidenceIds = new ArrayList<>(selected.finalAmountEvidenceIds());
            BigDecimal discountAmount = selectedDiscount == null ? null : selectedDiscount.amount();
            if (selected.preDiscountAmount() != null && discountAmount != null) {
                BigDecimal calculated = selected.preDiscountAmount().subtract(discountAmount).setScale(2, RoundingMode.HALF_UP);
                finalAmount = calculated;
                finalConfidence = Math.max(finalConfidence, Math.min(0.93, average(selected.preDiscountConfidence(), selectedDiscount.confidence()) + 0.12));
                finalReasons = new ArrayList<>(List.of("PRE_DISCOUNT_MINUS_DISCOUNT", "LINE_TOTAL_MINUS_DISCOUNT_RECONCILES"));
                finalEvidenceIds = merged(selected.preDiscountEvidenceIds(), selectedDiscount.evidenceIds());
                if (amounts != null && amounts.grossTotal() != null && close(calculated, amounts.grossTotal(), CENT_TOLERANCE)) {
                    finalReasons.add("FINAL_AMOUNT_RECONCILES_TO_DOCUMENT_TOTAL");
                }
                debugCandidates.add(derivedLineCandidate(
                        item,
                        "/lineItems/%s/finalAmount".formatted(item.id()),
                        finalAmount,
                        finalConfidence,
                        finalEvidenceIds,
                        finalReasons
                ));
            }

            reconstructedItems.add(reconstructItem(
                    item,
                    rawDescription,
                    displayName,
                    semanticProductType,
                    selected,
                    selectedDiscount,
                    finalAmount,
                    finalConfidence,
                    finalReasons,
                    finalEvidenceIds
            ));
        }

        List<Adjustment> reconstructedAdjustments = new ArrayList<>();
        for (Adjustment adjustment : safeAdjustments) {
            SelectedDiscount selected = selectedDiscounts.get(adjustment.id());
            if (selected == null) {
                reconstructedAdjustments.add(adjustment);
                continue;
            }
            reconstructedAdjustments.add(new Adjustment(
                    adjustment.id(),
                    adjustment.type(),
                    adjustment.description(),
                    selected.amount(),
                    Math.max(adjustment.confidence(), selected.confidence()),
                    merged(adjustment.evidenceIds(), selected.evidenceIds()),
                    singleLinkedItemId(safeItems, selected),
                    selected.source(),
                    selected.confidence(),
                    selected.reasons()
            ));
        }

        return new LineItemFinancialReconstructionResult(reconstructedItems, reconstructedAdjustments, debugCandidates);
    }

    private List<ItemRowContext> itemRowsForIndex(List<FieldExtractionSource> sources, int itemIndex) {
        List<ItemRowContext> contexts = new ArrayList<>();
        for (FieldExtractionSource source : sources == null ? List.<FieldExtractionSource>of() : sources) {
            List<ReconstructedRow> itemRows = source.rows().stream()
                    .filter(row -> {
                        RowClassification classification = source.classifications().get(row.id());
                        return classification != null && classification.role() == RowRole.ITEM;
                    })
                    .toList();
            if (itemIndex >= itemRows.size()) {
                continue;
            }
            ReconstructedRow row = itemRows.get(itemIndex);
            contexts.add(new ItemRowContext(source, row, previousRow(source, row), tokensForRow(source, row)));
        }
        return contexts;
    }

    private Optional<ReconstructedRow> previousRow(FieldExtractionSource source, ReconstructedRow row) {
        return source.rows().stream()
                .filter(candidate -> candidate.page() == row.page())
                .filter(candidate -> candidate.index() < row.index())
                .max(Comparator.comparingInt(ReconstructedRow::index));
    }

    private List<TextToken> tokensForRow(FieldExtractionSource source, ReconstructedRow row) {
        if (row.tokenIds().isEmpty()) {
            return approximateTokens(row);
        }
        Map<String, TextToken> byId = new LinkedHashMap<>();
        for (TextToken token : source.tokens()) {
            byId.put(token.id(), token);
        }
        List<TextToken> tokens = row.tokenIds().stream()
                .map(byId::get)
                .filter(Objects::nonNull)
                .toList();
        return tokens.isEmpty() ? approximateTokens(row) : tokens;
    }

    private List<TextToken> approximateTokens(ReconstructedRow row) {
        String[] parts = row.rawText().split("\\s+");
        if (parts.length == 0) {
            return List.of();
        }
        List<TextToken> tokens = new ArrayList<>();
        for (int index = 0; index < parts.length; index++) {
            double x = parts.length == 1 ? row.x() : row.x() + (row.width() * index / parts.length);
            tokens.add(new TextToken("%s:tok-%02d".formatted(row.id(), index + 1), row.page(), parts[index], x, row.y(), row.width() / parts.length, row.height(), row.sourceConfidence(), EvidenceSource.OCR));
        }
        return tokens;
    }

    private List<ItemNumericCandidate> itemNumericCandidates(ItemRowContext context, LineItem item) {
        ColumnAnchors anchors = ColumnAnchors.from(context.header().orElse(null), context.source());
        List<ItemNumericCandidate> candidates = new ArrayList<>();
        for (TextToken token : context.tokens()) {
            List<NumericInterpretation> interpretations = numericInterpretations(token.text());
            if (interpretations.isEmpty()) {
                continue;
            }
            boolean literUnitNearby = hasLiterUnitNear(context.tokens(), token.x());
            for (NumericInterpretation interpretation : interpretations) {
                candidates.addAll(roleCandidates(context, token, interpretation, anchors, literUnitNearby));
            }
        }
        if (item.quantity() != null) {
            candidates.add(existingCandidate(context, ItemValueRole.QUANTITY, item.quantity(), "EXISTING_LINE_ITEM_VALUE"));
        }
        if (item.unitPrice() != null) {
            candidates.add(existingCandidate(context, ItemValueRole.UNIT_PRICE, item.unitPrice(), "EXISTING_LINE_ITEM_VALUE"));
        }
        if (item.printedLineTotal() != null) {
            candidates.add(existingCandidate(context, ItemValueRole.PRE_DISCOUNT_AMOUNT, item.printedLineTotal(), "EXISTING_LINE_ITEM_VALUE"));
        }
        return candidates;
    }

    private ItemNumericCandidate existingCandidate(ItemRowContext context, ItemValueRole role, BigDecimal value, String reason) {
        return new ItemNumericCandidate(
                role,
                value,
                0.66,
                context.source().source(),
                context.source().sourceAttemptId(),
                List.of(context.row().id()),
                List.of(reason),
                context.source().evidenceFamilyKey(context.row()),
                context.source().sourceFamilyKey()
        );
    }

    private List<ItemNumericCandidate> roleCandidates(ItemRowContext context,
                                                     TextToken token,
                                                     NumericInterpretation interpretation,
                                                     ColumnAnchors anchors,
                                                     boolean literUnitNearby) {
        List<ItemNumericCandidate> candidates = new ArrayList<>();
        addRoleCandidate(candidates, context, token, interpretation, ItemValueRole.QUANTITY, quantityScore(token, interpretation, anchors, literUnitNearby), quantityReasons(token, interpretation, anchors, literUnitNearby));
        addRoleCandidate(candidates, context, token, interpretation, ItemValueRole.UNIT_PRICE, unitPriceScore(token, interpretation, anchors), unitPriceReasons(token, interpretation, anchors));
        addRoleCandidate(candidates, context, token, interpretation, ItemValueRole.PRE_DISCOUNT_AMOUNT, amountScore(token, interpretation, anchors), amountReasons(token, interpretation, anchors));
        return candidates;
    }

    private void addRoleCandidate(List<ItemNumericCandidate> candidates,
                                  ItemRowContext context,
                                  TextToken token,
                                  NumericInterpretation interpretation,
                                  ItemValueRole role,
                                  double confidence,
                                  List<String> roleReasons) {
        if (confidence < 0.42) {
            return;
        }
        List<String> reasons = new ArrayList<>(List.of("OCR_NUMERIC_VALUE", "ITEM_ROW_NUMERIC_TOKEN"));
        reasons.addAll(interpretation.reasons());
        reasons.addAll(roleReasons);
        candidates.add(new ItemNumericCandidate(
                role,
                interpretation.value(),
                clamp(confidence),
                context.source().source(),
                context.source().sourceAttemptId(),
                List.of(context.row().id(), token.id()),
                reasons,
                context.source().evidenceFamilyKey(context.row()),
                context.source().sourceFamilyKey()
        ));
    }

    private double quantityScore(TextToken token, NumericInterpretation interpretation, ColumnAnchors anchors, boolean literUnitNearby) {
        double score = baseNumericScore(token);
        if (scaleBetween(interpretation.value(), 1, 3)) {
            score += 0.12;
        }
        if (literUnitNearby) {
            score += 0.16;
        }
        if (anchors.quantityX().isPresent()) {
            score += proximityBonus(token.x(), anchors.quantityX().getAsDouble(), 0.20);
        }
        if (anchors.amountX().isPresent() && distance(token.x(), anchors.amountX().getAsDouble()) < 0.08) {
            score -= 0.10;
        }
        return score;
    }

    private List<String> quantityReasons(TextToken token, NumericInterpretation interpretation, ColumnAnchors anchors, boolean literUnitNearby) {
        List<String> reasons = new ArrayList<>();
        if (scaleBetween(interpretation.value(), 1, 3)) {
            reasons.add("QUANTITY_DECIMAL_SHAPE");
        }
        if (literUnitNearby) {
            reasons.add("LITER_UNIT_NEARBY");
        }
        if (anchors.quantityX().isPresent() && distance(token.x(), anchors.quantityX().getAsDouble()) < 0.09) {
            reasons.add("QUANTITY_COLUMN");
        }
        return reasons;
    }

    private double unitPriceScore(TextToken token, NumericInterpretation interpretation, ColumnAnchors anchors) {
        double score = baseNumericScore(token);
        if (scaleBetween(interpretation.value(), 3, 4)) {
            score += 0.22;
        } else if (scaleBetween(interpretation.value(), 2, 4)) {
            score += 0.08;
        }
        if (anchors.unitPriceX().isPresent()) {
            score += proximityBonus(token.x(), anchors.unitPriceX().getAsDouble(), 0.22);
        }
        return score;
    }

    private List<String> unitPriceReasons(TextToken token, NumericInterpretation interpretation, ColumnAnchors anchors) {
        List<String> reasons = new ArrayList<>();
        if (scaleBetween(interpretation.value(), 3, 4)) {
            reasons.add("UNIT_PRICE_DECIMAL_SHAPE");
        }
        if (anchors.unitPriceX().isPresent() && distance(token.x(), anchors.unitPriceX().getAsDouble()) < 0.09) {
            reasons.add("UNIT_PRICE_COLUMN");
        }
        return reasons;
    }

    private double amountScore(TextToken token, NumericInterpretation interpretation, ColumnAnchors anchors) {
        double score = baseNumericScore(token);
        if (scaleBetween(interpretation.value(), 2, 2)) {
            score += 0.18;
        }
        if (anchors.amountX().isPresent()) {
            score += proximityBonus(token.x(), anchors.amountX().getAsDouble(), 0.24);
        }
        return score;
    }

    private List<String> amountReasons(TextToken token, NumericInterpretation interpretation, ColumnAnchors anchors) {
        List<String> reasons = new ArrayList<>();
        if (scaleBetween(interpretation.value(), 2, 2)) {
            reasons.add("MONEY_AMOUNT_SHAPE");
        }
        if (anchors.amountX().isPresent() && distance(token.x(), anchors.amountX().getAsDouble()) < 0.09) {
            reasons.add("ITEM_AMOUNT_COLUMN");
        }
        return reasons;
    }

    private double baseNumericScore(TextToken token) {
        return 0.28 + Math.max(0.0, token.sourceConfidence()) * 0.22;
    }

    private SelectedItemValues selectItemValues(LineItem item, List<ItemNumericCandidate> candidates) {
        List<ItemNumericCandidate> quantities = bestByValue(candidates, ItemValueRole.QUANTITY);
        List<ItemNumericCandidate> unitPrices = bestByValue(candidates, ItemValueRole.UNIT_PRICE);
        List<ItemNumericCandidate> amounts = bestByValue(candidates, ItemValueRole.PRE_DISCOUNT_AMOUNT);

        ItemCombination best = null;
        for (ItemNumericCandidate quantity : quantities) {
            for (ItemNumericCandidate unitPrice : unitPrices) {
                for (ItemNumericCandidate amount : amounts) {
                    BigDecimal expected = quantity.value().multiply(unitPrice.value()).setScale(2, RoundingMode.HALF_UP);
                    if (!close(expected, amount.value(), ITEM_ARITHMETIC_TOLERANCE)) {
                        continue;
                    }
                    double score = average(quantity.confidence(), unitPrice.confidence(), amount.confidence()) + 0.20;
                    ItemCombination combination = new ItemCombination(quantity, unitPrice, amount, Math.min(0.96, score));
                    if (best == null || combination.score() > best.score()) {
                        best = combination;
                    }
                }
            }
        }

        ItemNumericCandidate selectedQuantity = best == null ? bestCandidate(quantities, 0.80).orElse(null) : best.quantity();
        ItemNumericCandidate selectedUnitPrice = best == null ? bestCandidate(unitPrices, 0.80).orElse(null) : best.unitPrice();
        ItemNumericCandidate selectedAmount = best == null ? bestCandidate(amounts, 0.80).orElse(null) : best.amount();

        List<String> amountReasons = selectedAmount == null ? List.of() : selectedAmount.reasons();
        double amountConfidence = selectedAmount == null ? 0.0 : selectedAmount.confidence();
        if (best != null && selectedAmount != null) {
            amountReasons = mergedStrings(amountReasons, List.of("QUANTITY_UNIT_PRICE_RECONCILES"));
            amountConfidence = Math.max(amountConfidence, best.score());
        }

        return new SelectedItemValues(
                selectedQuantity == null ? item.quantity() : selectedQuantity.value(),
                selectedUnitPrice == null ? item.unitPrice() : selectedUnitPrice.value(),
                selectedAmount == null ? item.printedLineTotal() : selectedAmount.value().setScale(2, RoundingMode.HALF_UP),
                selectedQuantity == null ? 0.0 : selectedQuantity.confidence(),
                selectedUnitPrice == null ? 0.0 : selectedUnitPrice.confidence(),
                amountConfidence,
                selectedQuantity == null ? List.of() : selectedQuantity.evidenceIds(),
                selectedUnitPrice == null ? List.of() : selectedUnitPrice.evidenceIds(),
                selectedAmount == null ? List.of() : selectedAmount.evidenceIds(),
                selectedQuantity == null ? List.of() : selectedQuantity.reasons(),
                selectedUnitPrice == null ? List.of() : selectedUnitPrice.reasons(),
                amountReasons,
                null,
                0.0,
                List.of(),
                List.of()
        );
    }

    private List<ItemNumericCandidate> bestByValue(List<ItemNumericCandidate> candidates, ItemValueRole role) {
        Map<BigDecimal, ItemNumericCandidate> byValue = new LinkedHashMap<>();
        for (ItemNumericCandidate candidate : candidates) {
            if (candidate.role() != role) {
                continue;
            }
            BigDecimal normalized = normalizeScale(candidate.value(), role);
            ItemNumericCandidate normalizedCandidate = candidate.withValue(normalized);
            ItemNumericCandidate existing = byValue.get(normalized);
            if (existing == null || normalizedCandidate.confidence() > existing.confidence()) {
                byValue.put(normalized, normalizedCandidate);
            }
        }
        return byValue.values().stream()
                .sorted(Comparator.comparingDouble(ItemNumericCandidate::confidence).reversed())
                .toList();
    }

    private Optional<ItemNumericCandidate> bestCandidate(List<ItemNumericCandidate> candidates, double minimumConfidence) {
        return candidates.stream()
                .filter(candidate -> candidate.confidence() >= minimumConfidence)
                .max(Comparator.comparingDouble(ItemNumericCandidate::confidence));
    }

    private BigDecimal normalizeScale(BigDecimal value, ItemValueRole role) {
        if (role == ItemValueRole.PRE_DISCOUNT_AMOUNT || role == ItemValueRole.FINAL_LINE_AMOUNT) {
            return value.setScale(2, RoundingMode.HALF_UP);
        }
        return value.stripTrailingZeros();
    }

    private Optional<DiscountLink> discountLink(LineItem item,
                                                List<LineItem> items,
                                                List<Adjustment> adjustments,
                                                List<FieldExtractionSource> sources) {
        if (items.size() != 1 || adjustments.size() != 1) {
            return Optional.empty();
        }
        FieldExtractionSource primary = sources.stream().filter(FieldExtractionSource::primary).findFirst().orElse(null);
        if (primary == null) {
            return Optional.empty();
        }
        ReconstructedRow itemRow = item.evidenceIds().stream()
                .map(id -> primary.rows().stream().filter(row -> id.equals(row.id())).findFirst().orElse(null))
                .filter(Objects::nonNull)
                .findFirst()
                .orElse(null);
        ReconstructedRow discountRow = adjustments.getFirst().evidenceIds().stream()
                .map(id -> primary.rows().stream().filter(row -> id.equals(row.id())).findFirst().orElse(null))
                .filter(Objects::nonNull)
                .findFirst()
                .orElse(null);
        if (itemRow == null || discountRow == null) {
            return Optional.empty();
        }
        if (discountRow.index() <= itemRow.index()) {
            return Optional.empty();
        }
        List<String> reasons = new ArrayList<>(List.of("SINGLE_ITEM_DOCUMENT"));
        if (discountRow.index() == itemRow.index() + 1) {
            reasons.add("DISCOUNT_IMMEDIATELY_FOLLOWS_ITEM");
        }
        reasons.add("BEFORE_TAX_AND_TOTAL");
        return Optional.of(new DiscountLink(item.id(), adjustments.getFirst().id(), reasons));
    }

    private List<DiscountAmountCandidate> discountCandidates(List<FieldExtractionSource> sources,
                                                            int adjustmentIndex,
                                                            BigDecimal itemAmountColumnValue) {
        List<DiscountAmountCandidate> candidates = new ArrayList<>();
        for (FieldExtractionSource source : sources == null ? List.<FieldExtractionSource>of() : sources) {
            List<ReconstructedRow> discountRows = source.rows().stream()
                    .filter(row -> {
                        RowClassification classification = source.classifications().get(row.id());
                        return classification != null && classification.role() == RowRole.DISCOUNT;
                    })
                    .toList();
            if (adjustmentIndex >= discountRows.size()) {
                continue;
            }
            ReconstructedRow row = discountRows.get(adjustmentIndex);
            List<TextToken> tokens = tokensForRow(source, row);
            double amountX = tokens.stream()
                    .filter(token -> !numericInterpretations(token.text()).isEmpty())
                    .mapToDouble(TextToken::x)
                    .max()
                    .orElse(0.78);
            for (TextToken token : tokens) {
                for (NumericInterpretation interpretation : numericInterpretations(token.text())) {
                    double score = baseNumericScore(token);
                    List<String> reasons = new ArrayList<>(List.of("OCR_NUMERIC_VALUE", "DISCOUNT_ROW_NUMERIC_TOKEN"));
                    reasons.addAll(interpretation.reasons());
                    if (scaleBetween(interpretation.value(), 2, 2)) {
                        score += 0.18;
                        reasons.add("MONEY_AMOUNT_SHAPE");
                    }
                    if (distance(token.x(), amountX) < 0.08) {
                        score += 0.18;
                        reasons.add("DISCOUNT_AMOUNT_COLUMN");
                    }
                    if (itemAmountColumnValue != null && interpretation.value().compareTo(itemAmountColumnValue) < 0) {
                        score += 0.04;
                        reasons.add("DISCOUNT_LESS_THAN_ITEM_AMOUNT");
                    }
                    if (score >= 0.50) {
                        candidates.add(new DiscountAmountCandidate(
                                interpretation.value().setScale(2, RoundingMode.HALF_UP),
                                clamp(score),
                                source.source(),
                                source.sourceAttemptId(),
                                List.of(row.id(), token.id()),
                                reasons,
                                source.evidenceFamilyKey(row),
                                source.sourceFamilyKey()
                        ));
                    }
                }
            }
        }
        return candidates;
    }

    private Optional<SelectedDiscount> selectDiscount(Adjustment adjustment,
                                                      List<DiscountAmountCandidate> candidates,
                                                      BigDecimal preDiscountAmount,
                                                      BigDecimal grossTotal,
                                                      boolean singleItemDiscountDocument) {
        DiscountAmountCandidate selected = candidates.stream()
                .max(Comparator.comparingDouble(candidate -> discountScore(candidate, preDiscountAmount, grossTotal, singleItemDiscountDocument)))
                .orElse(null);
        if (selected == null) {
            return Optional.empty();
        }
        double confidence = selected.confidence();
        List<String> reasons = new ArrayList<>(selected.reasons());
        boolean reconcilesWithSupportedPreDiscount = singleItemDiscountDocument
                && preDiscountAmount != null
                && grossTotal != null
                && close(preDiscountAmount.subtract(selected.amount()).setScale(2, RoundingMode.HALF_UP), grossTotal, CENT_TOLERANCE);
        if (reconcilesWithSupportedPreDiscount) {
            confidence += 0.20;
            reasons.add("LINE_TOTAL_MINUS_DISCOUNT_RECONCILES");
        }
        boolean directMoneyShape = selected.reasons().contains("MONEY_AMOUNT_SHAPE");
        if (!directMoneyShape && !reconcilesWithSupportedPreDiscount) {
            return Optional.empty();
        }
        if (confidence < 0.64) {
            return Optional.empty();
        }
        return Optional.of(new SelectedDiscount(
                selected.amount(),
                selected.source(),
                Math.min(0.95, confidence),
                reasons,
                merged(adjustment.evidenceIds(), selected.evidenceIds())
        ));
    }

    private double discountScore(DiscountAmountCandidate candidate,
                                 BigDecimal preDiscountAmount,
                                 BigDecimal grossTotal,
                                 boolean singleItemDiscountDocument) {
        double score = candidate.confidence();
        if (singleItemDiscountDocument
                && preDiscountAmount != null
                && grossTotal != null
                && close(preDiscountAmount.subtract(candidate.amount()).setScale(2, RoundingMode.HALF_UP), grossTotal, CENT_TOLERANCE)) {
            score += 0.24;
        }
        return score;
    }

    private LineItem reconstructItem(LineItem item,
                                     String rawDescription,
                                     String displayName,
                                     String semanticProductType,
                                     SelectedItemValues selected,
                                     SelectedDiscount selectedDiscount,
                                     BigDecimal finalAmount,
                                     double finalConfidence,
                                     List<String> finalReasons,
                                     List<String> finalEvidenceIds) {
        Map<String, Double> fieldConfidences = new LinkedHashMap<>(item.fieldConfidences());
        putIfKnown(fieldConfidences, "description", rawDescription == null ? 0.0 : 0.74);
        putIfKnown(fieldConfidences, "quantity", selected.quantityConfidence());
        putIfKnown(fieldConfidences, "unitPrice", selected.unitPriceConfidence());
        putIfKnown(fieldConfidences, "preDiscountAmount", selected.preDiscountConfidence());
        if (selectedDiscount != null) {
            putIfKnown(fieldConfidences, "discountAmount", selectedDiscount.confidence());
        }
        putIfKnown(fieldConfidences, "finalAmount", finalConfidence);

        List<String> reasons = new ArrayList<>(item.reconstructionReasons());
        reasons.addAll(selected.allReasons());
        if (selectedDiscount != null) {
            reasons.addAll(selectedDiscount.reasons());
        }
        reasons.addAll(finalReasons);

        BigDecimal discountAmount = selectedDiscount == null ? item.discountAmount() : selectedDiscount.amount();
        List<String> evidenceIds = merged(item.evidenceIds(), finalEvidenceIds);
        if (selectedDiscount != null) {
            evidenceIds = merged(evidenceIds, selectedDiscount.evidenceIds());
        }

        return new LineItem(
                item.id(),
                item.type(),
                item.name(),
                selected.quantity() == null ? item.quantity() : selected.quantity(),
                selected.quantity() == null ? item.unit() : "L",
                selected.unitPrice() == null ? item.unitPrice() : selected.unitPrice(),
                item.netAmount(),
                item.taxAmount(),
                finalAmount == null ? item.grossAmount() : finalAmount,
                selected.preDiscountAmount() == null ? item.printedLineTotal() : selected.preDiscountAmount(),
                item.taxRate(),
                item.category(),
                Math.max(item.confidence(), averageKnown(item.confidence(), selected.preDiscountConfidence(), finalConfidence)),
                evidenceIds,
                item.transactionDate(),
                item.transactionTime(),
                rawDescription == null ? item.rawDescription() : rawDescription,
                displayName,
                semanticProductType,
                selected.preDiscountAmount() == null ? item.preDiscountAmount() : selected.preDiscountAmount(),
                discountAmount,
                finalAmount == null ? item.finalAmount() : finalAmount,
                fieldConfidences,
                dedupe(reasons)
        );
    }

    private String rawDescription(LineItem item, List<ItemRowContext> itemRows) {
        for (ItemRowContext context : itemRows) {
            String value = context.tokens().stream()
                    .filter(token -> numericInterpretations(token.text()).isEmpty())
                    .filter(token -> !isUnitToken(token.text()))
                    .map(TextToken::text)
                    .findFirst()
                    .orElse(null);
            if (value != null && value.chars().filter(Character::isLetter).count() >= 3) {
                return value;
            }
        }
        return item.rawDescription() == null ? item.name() : item.rawDescription();
    }

    private boolean isFuelLike(LineItem item, List<ItemRowContext> itemRows) {
        if ("FUEL".equalsIgnoreCase(item.type()) || "fuel".equalsIgnoreCase(item.category())) {
            return true;
        }
        String joinedRows = itemRows.stream()
                .map(context -> context.row().rawText())
                .reduce("", (left, right) -> left + " " + right);
        String normalized = TextNormalizer.normalize("%s %s".formatted(item.name(), joinedRows));
        return SemanticTextMatcher.bestTokenMatch(normalized, FUEL_TERMS, 0.74).isPresent();
    }

    private String displayName(String rawDescription, LineItem item) {
        String normalized = TextNormalizer.normalize(rawDescription == null ? item.name() : rawDescription);
        if (SemanticTextMatcher.bestTokenMatch(normalized, FUEL_TERMS, 0.74).isPresent()) {
            if (normalized.contains("gasoleo") || normalized.contains("diesel")) {
                return "Gasoleo";
            }
            return "Gasolina";
        }
        return null;
    }

    private String semanticProductType(String rawDescription, LineItem item) {
        String normalized = TextNormalizer.normalize(rawDescription == null ? item.name() : rawDescription);
        if (normalized.contains("gasoleo") || normalized.contains("diesel")) {
            return "DIESEL";
        }
        if (SemanticTextMatcher.bestTokenMatch(normalized, FUEL_TERMS, 0.74).isPresent()) {
            return "GASOLINE";
        }
        return null;
    }

    private CandidateValue toCandidateValue(LineItem item, ItemNumericCandidate candidate) {
        String path = switch (candidate.role()) {
            case QUANTITY -> "/lineItems/%s/quantity".formatted(item.id());
            case UNIT_PRICE -> "/lineItems/%s/unitPrice".formatted(item.id());
            case PRE_DISCOUNT_AMOUNT -> "/lineItems/%s/preDiscountAmount".formatted(item.id());
            case FINAL_LINE_AMOUNT -> "/lineItems/%s/finalAmount".formatted(item.id());
        };
        return new CandidateValue(
                path,
                candidate.value().toPlainString(),
                candidate.value().toPlainString(),
                candidate.source(),
                candidate.evidenceIds(),
                round(candidate.confidence()),
                candidate.reasons(),
                candidate.sourceAttemptId(),
                candidate.evidenceFamilyKey(),
                candidate.sourceFamilyKey(),
                1,
                1,
                1,
                0,
                0
        );
    }

    private CandidateValue toCandidateValue(Adjustment adjustment, DiscountAmountCandidate candidate) {
        return new CandidateValue(
                "/adjustments/%s/amount".formatted(adjustment.id()),
                candidate.amount().toPlainString(),
                candidate.amount().toPlainString(),
                candidate.source(),
                candidate.evidenceIds(),
                round(candidate.confidence()),
                candidate.reasons(),
                candidate.sourceAttemptId(),
                candidate.evidenceFamilyKey(),
                candidate.sourceFamilyKey(),
                1,
                1,
                1,
                0,
                0
        );
    }

    private CandidateValue derivedAdjustmentCandidate(Adjustment adjustment, SelectedDiscount selected) {
        return selectedAdjustmentCandidate(adjustment, selected);
    }

    private CandidateValue selectedAdjustmentCandidate(Adjustment adjustment, SelectedDiscount selected) {
        return new CandidateValue(
                "/adjustments/%s/amount".formatted(adjustment.id()),
                selected.amount().toPlainString(),
                selected.amount().toPlainString(),
                selected.source(),
                selected.evidenceIds(),
                round(selected.confidence()),
                selected.reasons(),
                null,
                "SELECTED:%s:amount".formatted(adjustment.id()),
                selected.source().name(),
                1,
                1,
                1,
                0,
                0
        );
    }

    private List<CandidateValue> selectedLineCandidates(LineItem item, SelectedItemValues selected) {
        List<CandidateValue> values = new ArrayList<>();
        if (selected.quantity() != null && selected.quantityConfidence() > 0.0) {
            values.add(selectedLineCandidate(
                    item,
                    "/lineItems/%s/quantity".formatted(item.id()),
                    selected.quantity(),
                    selected.quantityConfidence(),
                    selected.quantityEvidenceIds(),
                    selected.quantityReasons()
            ));
        }
        if (selected.unitPrice() != null && selected.unitPriceConfidence() > 0.0) {
            values.add(selectedLineCandidate(
                    item,
                    "/lineItems/%s/unitPrice".formatted(item.id()),
                    selected.unitPrice(),
                    selected.unitPriceConfidence(),
                    selected.unitPriceEvidenceIds(),
                    selected.unitPriceReasons()
            ));
        }
        if (selected.preDiscountAmount() != null && selected.preDiscountConfidence() > 0.0) {
            values.add(selectedLineCandidate(
                    item,
                    "/lineItems/%s/preDiscountAmount".formatted(item.id()),
                    selected.preDiscountAmount(),
                    selected.preDiscountConfidence(),
                    selected.preDiscountEvidenceIds(),
                    selected.preDiscountReasons()
            ));
        }
        return values;
    }

    private CandidateValue selectedLineCandidate(LineItem item,
                                                 String path,
                                                 BigDecimal value,
                                                 double confidence,
                                                 List<String> evidenceIds,
                                                 List<String> reasons) {
        EvidenceSource source = reasons.stream().anyMatch(reason -> reason.startsWith("DERIVED_"))
                ? EvidenceSource.DERIVED
                : EvidenceSource.OCR;
        return new CandidateValue(
                path,
                value.toPlainString(),
                value.toPlainString(),
                source,
                evidenceIds,
                round(confidence),
                reasons,
                null,
                "SELECTED:%s:%s".formatted(item.id(), path.substring(path.lastIndexOf('/') + 1)),
                source.name(),
                1,
                1,
                1,
                0,
                0
        );
    }

    private CandidateValue derivedLineCandidate(LineItem item,
                                                String path,
                                                BigDecimal value,
                                                double confidence,
                                                List<String> evidenceIds,
                                                List<String> reasons) {
        return new CandidateValue(
                path,
                value.toPlainString(),
                value.toPlainString(),
                EvidenceSource.DERIVED,
                evidenceIds,
                round(confidence),
                reasons,
                null,
                "DERIVED:%s".formatted(item.id()),
                EvidenceSource.DERIVED.name(),
                1,
                1,
                1,
                0,
                0
        );
    }

    private List<NumericInterpretation> numericInterpretations(String token) {
        if (token == null || token.isBlank()) {
            return List.of();
        }
        String stripped = token.strip();
        Matcher matcher = NUMERIC_TOKEN_PATTERN.matcher(stripped);
        if (!matcher.matches()) {
            return List.of();
        }
        Map<BigDecimal, NumericInterpretation> interpretations = new LinkedHashMap<>();
        addInterpretation(interpretations, stripped, List.of("RAW_NUMERIC_TEXT"));
        String confused = normalizeOcrConfusions(stripped);
        if (!confused.equals(stripped)) {
            addInterpretation(interpretations, confused, List.of("OCR_CONFUSION_NORMALIZED"));
        }
        String digits = confused.replaceAll("[^0-9]", "");
        if (!digits.isBlank() && !confused.contains(",") && !confused.contains(".")) {
            if (digits.length() == 4) {
                addInterpretation(interpretations, digits.charAt(0) + "," + digits.substring(1), List.of("IMPLIED_UNIT_PRICE_DECIMAL"));
                addInterpretation(interpretations, digits.substring(0, 2) + "." + digits.substring(2), List.of("IMPLIED_MONEY_DECIMAL"));
            } else if (digits.length() > 2 && digits.length() <= 6) {
                addInterpretation(interpretations, digits.substring(0, digits.length() - 2) + "." + digits.substring(digits.length() - 2), List.of("IMPLIED_MONEY_DECIMAL"));
            }
        }
        return List.copyOf(interpretations.values());
    }

    private void addInterpretation(Map<BigDecimal, NumericInterpretation> interpretations, String value, List<String> reasons) {
        numberParser.parseDecimal(value)
                .filter(parsed -> parsed.signum() >= 0)
                .ifPresent(parsed -> interpretations.putIfAbsent(parsed.stripTrailingZeros(), new NumericInterpretation(parsed, reasons)));
    }

    private String normalizeOcrConfusions(String value) {
        return value
                .replace('O', '0')
                .replace('o', '0')
                .replace('I', '1')
                .replace('l', '1')
                .replace('|', '1')
                .replace(')', '1')
                .replace('S', '5')
                .replace('G', '6')
                .replace('B', '8')
                .replace('g', '9');
    }

    private boolean hasLiterUnitNear(List<TextToken> tokens, double x) {
        return tokens.stream()
                .filter(token -> distance(token.x(), x) < 0.12)
                .anyMatch(token -> isUnitToken(token.text()));
    }

    private boolean isUnitToken(String text) {
        String normalized = TextNormalizer.normalize(text);
        return normalized.equals("l")
                || normalized.equals("lt")
                || normalized.equals("litro")
                || normalized.equals("litros");
    }

    private boolean scaleBetween(BigDecimal value, int min, int max) {
        int scale = Math.max(0, value.stripTrailingZeros().scale());
        return scale >= min && scale <= max;
    }

    private double proximityBonus(double x, double anchorX, double max) {
        double distance = distance(x, anchorX);
        if (distance > 0.18) {
            return 0.0;
        }
        return Math.max(0.0, max * (1.0 - (distance / 0.18)));
    }

    private double distance(double left, double right) {
        return Math.abs(left - right);
    }

    private boolean close(BigDecimal left, BigDecimal right, BigDecimal tolerance) {
        if (left == null || right == null) {
            return false;
        }
        return left.subtract(right).abs().compareTo(tolerance) <= 0;
    }

    private double average(double... values) {
        if (values.length == 0) {
            return 0.0;
        }
        double total = 0.0;
        for (double value : values) {
            total += value;
        }
        return total / values.length;
    }

    private double averageKnown(double fallback, double... values) {
        double total = fallback;
        int count = 1;
        for (double value : values) {
            if (value > 0.0) {
                total += value;
                count++;
            }
        }
        return total / count;
    }

    private void putIfKnown(Map<String, Double> confidences, String key, double value) {
        if (value > 0.0) {
            confidences.put(key, round(value));
        }
    }

    private List<String> merged(List<String> left, List<String> right) {
        List<String> values = new ArrayList<>();
        if (left != null) {
            values.addAll(left);
        }
        if (right != null) {
            values.addAll(right);
        }
        return dedupe(values);
    }

    private List<String> mergedStrings(List<String> left, List<String> right) {
        return merged(left, right);
    }

    private List<String> dedupe(List<String> values) {
        return List.copyOf(new LinkedHashSet<>(values == null ? List.of() : values));
    }

    private String singleLinkedItemId(List<LineItem> items, SelectedDiscount selected) {
        return items.size() == 1 && selected != null ? items.getFirst().id() : null;
    }

    private double clamp(double value) {
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            return 0.0;
        }
        return Math.max(0.0, Math.min(1.0, value));
    }

    private double round(double value) {
        return BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).doubleValue();
    }

    private enum ItemValueRole {
        QUANTITY,
        UNIT_PRICE,
        PRE_DISCOUNT_AMOUNT,
        FINAL_LINE_AMOUNT
    }

    private record ItemRowContext(
            FieldExtractionSource source,
            ReconstructedRow row,
            Optional<ReconstructedRow> header,
            List<TextToken> tokens
    ) {
        private ItemRowContext {
            tokens = tokens == null ? List.of() : List.copyOf(tokens);
        }
    }

    private record ColumnAnchors(
            OptionalDouble quantityX,
            OptionalDouble unitPriceX,
            OptionalDouble amountX
    ) {
        private static ColumnAnchors from(ReconstructedRow header, FieldExtractionSource source) {
            if (header == null) {
                return new ColumnAnchors(OptionalDouble.empty(), OptionalDouble.empty(), OptionalDouble.empty());
            }
            Map<String, TextToken> byId = new LinkedHashMap<>();
            for (TextToken token : source.tokens()) {
                byId.put(token.id(), token);
            }
            List<TextToken> tokens = header.tokenIds().stream()
                    .map(byId::get)
                    .filter(Objects::nonNull)
                    .toList();
            if (tokens.isEmpty()) {
                return new ColumnAnchors(OptionalDouble.empty(), OptionalDouble.empty(), OptionalDouble.empty());
            }
            OptionalDouble quantity = tokenX(tokens, "qtd", "qt", "quant", "quantidade");
            OptionalDouble unitPrice = tokenX(tokens, "p.unit", "punit", "unit", "preco", "preco/unit", "val/ex");
            OptionalDouble amount = tokenX(tokens, "valor", "total", "val");
            return new ColumnAnchors(quantity, unitPrice, amount);
        }

        private static OptionalDouble tokenX(List<TextToken> tokens, String... needles) {
            for (TextToken token : tokens) {
                String normalized = TextNormalizer.normalize(token.text())
                        .replace(" ", "")
                        .toLowerCase(Locale.ROOT);
                for (String needle : needles) {
                    if (normalized.contains(needle.replace(" ", ""))) {
                        return OptionalDouble.of(token.x());
                    }
                }
            }
            return OptionalDouble.empty();
        }
    }

    private record OptionalDouble(boolean present, double value) {
        static OptionalDouble empty() {
            return new OptionalDouble(false, 0.0);
        }

        static OptionalDouble of(double value) {
            return new OptionalDouble(true, value);
        }

        boolean isPresent() {
            return present;
        }

        double getAsDouble() {
            return value;
        }
    }

    private record NumericInterpretation(BigDecimal value, List<String> reasons) {
        private NumericInterpretation {
            reasons = reasons == null ? List.of() : List.copyOf(reasons);
        }
    }

    private record ItemNumericCandidate(
            ItemValueRole role,
            BigDecimal value,
            double confidence,
            EvidenceSource source,
            String sourceAttemptId,
            List<String> evidenceIds,
            List<String> reasons,
            String evidenceFamilyKey,
            String sourceFamilyKey
    ) {
        private ItemNumericCandidate {
            evidenceIds = evidenceIds == null ? List.of() : List.copyOf(evidenceIds);
            reasons = reasons == null ? List.of() : List.copyOf(reasons);
        }

        ItemNumericCandidate withValue(BigDecimal value) {
            return new ItemNumericCandidate(role, value, confidence, source, sourceAttemptId, evidenceIds, reasons, evidenceFamilyKey, sourceFamilyKey);
        }
    }

    private record DiscountAmountCandidate(
            BigDecimal amount,
            double confidence,
            EvidenceSource source,
            String sourceAttemptId,
            List<String> evidenceIds,
            List<String> reasons,
            String evidenceFamilyKey,
            String sourceFamilyKey
    ) {
        private DiscountAmountCandidate {
            evidenceIds = evidenceIds == null ? List.of() : List.copyOf(evidenceIds);
            reasons = reasons == null ? List.of() : List.copyOf(reasons);
        }
    }

    private record ItemCombination(
            ItemNumericCandidate quantity,
            ItemNumericCandidate unitPrice,
            ItemNumericCandidate amount,
            double score
    ) {
    }

    private record SelectedItemValues(
            BigDecimal quantity,
            BigDecimal unitPrice,
            BigDecimal preDiscountAmount,
            double quantityConfidence,
            double unitPriceConfidence,
            double preDiscountConfidence,
            List<String> quantityEvidenceIds,
            List<String> unitPriceEvidenceIds,
            List<String> preDiscountEvidenceIds,
            List<String> quantityReasons,
            List<String> unitPriceReasons,
            List<String> preDiscountReasons,
            BigDecimal finalAmount,
            double finalAmountConfidence,
            List<String> finalAmountEvidenceIds,
            List<String> finalAmountReasons
    ) {
        private SelectedItemValues {
            quantityEvidenceIds = quantityEvidenceIds == null ? List.of() : List.copyOf(quantityEvidenceIds);
            unitPriceEvidenceIds = unitPriceEvidenceIds == null ? List.of() : List.copyOf(unitPriceEvidenceIds);
            preDiscountEvidenceIds = preDiscountEvidenceIds == null ? List.of() : List.copyOf(preDiscountEvidenceIds);
            quantityReasons = quantityReasons == null ? List.of() : List.copyOf(quantityReasons);
            unitPriceReasons = unitPriceReasons == null ? List.of() : List.copyOf(unitPriceReasons);
            preDiscountReasons = preDiscountReasons == null ? List.of() : List.copyOf(preDiscountReasons);
            finalAmountEvidenceIds = finalAmountEvidenceIds == null ? List.of() : List.copyOf(finalAmountEvidenceIds);
            finalAmountReasons = finalAmountReasons == null ? List.of() : List.copyOf(finalAmountReasons);
        }

        SelectedItemValues withPreDiscountAmount(BigDecimal amount, double confidence, List<String> reasons) {
            return new SelectedItemValues(
                    quantity,
                    unitPrice,
                    amount,
                    quantityConfidence,
                    unitPriceConfidence,
                    confidence,
                    quantityEvidenceIds,
                    unitPriceEvidenceIds,
                    preDiscountEvidenceIds,
                    quantityReasons,
                    unitPriceReasons,
                    reasons,
                    finalAmount,
                    finalAmountConfidence,
                    finalAmountEvidenceIds,
                    finalAmountReasons
            );
        }

        List<String> allReasons() {
            List<String> reasons = new ArrayList<>();
            reasons.addAll(quantityReasons);
            reasons.addAll(unitPriceReasons);
            reasons.addAll(preDiscountReasons);
            reasons.addAll(finalAmountReasons);
            return List.copyOf(new LinkedHashSet<>(reasons));
        }
    }

    private record SelectedDiscount(
            BigDecimal amount,
            EvidenceSource source,
            double confidence,
            List<String> reasons,
            List<String> evidenceIds
    ) {
        private SelectedDiscount {
            reasons = reasons == null ? List.of() : List.copyOf(reasons);
            evidenceIds = evidenceIds == null ? List.of() : List.copyOf(evidenceIds);
        }
    }

    private record DiscountLink(String itemId, String adjustmentId, List<String> reasons) {
        private DiscountLink {
            reasons = reasons == null ? List.of() : List.copyOf(reasons);
        }
    }
}
