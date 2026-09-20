package pt.finances.management.invoice.parser;

import pt.finances.management.invoice.model.Adjustment;
import pt.finances.management.invoice.model.Amounts;
import pt.finances.management.invoice.model.CandidateValue;
import pt.finances.management.invoice.model.EvidenceSource;
import pt.finances.management.invoice.model.FieldSuggestion;
import pt.finances.management.invoice.model.LineItem;
import pt.finances.management.invoice.model.ReconciliationCheckStatus;
import pt.finances.management.invoice.model.ReviewField;
import pt.finances.management.invoice.model.ReviewFieldState;
import pt.finances.management.invoice.model.SuggestionSource;
import pt.finances.management.invoice.model.ValidationResult;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

class ReviewSuggestionService {

    private static final BigDecimal CENT_TOLERANCE = new BigDecimal("0.02");
    private static final BigDecimal DISCOUNT_OCR_SUPPORT_TOLERANCE = new BigDecimal("0.10");
    private static final int MAX_SUGGESTIONS_PER_FIELD = 3;
    private static final double LINE_ITEM_SUGGESTION_THRESHOLD = 0.55;
    private static final double ADJUSTMENT_SUGGESTION_THRESHOLD = 0.52;
    private static final double TARGETED_ROI_SUGGESTION_THRESHOLD = 0.42;

    ReviewSuggestionResult suggest(List<LineItem> lineItems,
                                   List<Adjustment> adjustments,
                                   Amounts amounts,
                                   List<CandidateValue> candidates,
                                   ValidationResult validation) {
        List<LineItem> safeItems = lineItems == null ? List.of() : lineItems;
        List<Adjustment> safeAdjustments = adjustments == null ? List.of() : adjustments;
        List<CandidateValue> safeCandidates = candidates == null ? List.of() : candidates;

        Set<String> reviewPaths = reviewPaths(safeItems, safeAdjustments);
        Map<String, String> canonicalValues = canonicalValues(safeItems, safeAdjustments);
        Map<String, Double> acceptedConfidences = acceptedConfidences(safeItems, safeAdjustments, safeCandidates);
        Map<String, CandidateValue> selectedCandidates = selectedCandidates(safeCandidates);
        Map<String, List<FieldSuggestion>> byPath = new LinkedHashMap<>();

        for (String path : reviewPaths) {
            if (canonicalValues.get(path) != null) {
                continue;
            }
            List<FieldSuggestion> suggestions = candidateSuggestionsForPath(
                    path,
                    safeCandidates,
                    safeItems,
                    safeAdjustments,
                    amounts
            );
            if (!suggestions.isEmpty()) {
                byPath.put(path, suggestions);
            }
        }

        mirrorSingleItemDiscountSuggestions(safeItems, safeAdjustments, byPath);
        addUnitSuggestions(safeItems, byPath, canonicalValues);
        jointlyRankSingleItemFinancialSuggestions(safeItems, safeAdjustments, amounts, validation, selectedCandidates, byPath, canonicalValues);
        byPath.replaceAll((path, suggestions) -> trim(suggestions));

        List<FieldSuggestion> suggestions = byPath.values().stream()
                .flatMap(List::stream)
                .toList();
        List<ReviewField> fields = reviewPaths.stream()
                .map(path -> reviewField(path, canonicalValues.get(path), acceptedConfidences.get(path), byPath.get(path)))
                .toList();
        return new ReviewSuggestionResult(fields, suggestions);
    }

    private Set<String> reviewPaths(List<LineItem> items, List<Adjustment> adjustments) {
        Set<String> paths = new LinkedHashSet<>();
        for (LineItem item : items) {
            paths.add(itemPath(item, "quantity"));
            paths.add(itemPath(item, "unit"));
            paths.add(itemPath(item, "unitPrice"));
            paths.add(itemPath(item, "preDiscountAmount"));
            paths.add(itemPath(item, "discountAmount"));
            paths.add(itemPath(item, "finalAmount"));
        }
        for (Adjustment adjustment : adjustments) {
            paths.add(adjustmentPath(adjustment));
        }
        return paths;
    }

    private Map<String, String> canonicalValues(List<LineItem> items, List<Adjustment> adjustments) {
        Map<String, String> values = new LinkedHashMap<>();
        for (LineItem item : items) {
            values.put(itemPath(item, "quantity"), decimalValue(item.quantity()));
            values.put(itemPath(item, "unit"), textValue(item.unit()));
            values.put(itemPath(item, "unitPrice"), decimalValue(item.unitPrice()));
            values.put(itemPath(item, "preDiscountAmount"), decimalValue(item.preDiscountAmount()));
            values.put(itemPath(item, "discountAmount"), decimalValue(item.discountAmount()));
            values.put(itemPath(item, "finalAmount"), decimalValue(item.finalAmount()));
        }
        for (Adjustment adjustment : adjustments) {
            values.put(adjustmentPath(adjustment), decimalValue(adjustment.amount()));
        }
        return values;
    }

    private Map<String, Double> acceptedConfidences(List<LineItem> items,
                                                   List<Adjustment> adjustments,
                                                   List<CandidateValue> candidates) {
        Map<String, Double> confidences = new LinkedHashMap<>();
        for (CandidateValue candidate : candidates) {
            if (selectedCandidate(candidate)) {
                confidences.merge(candidate.fieldPath(), candidate.confidence(), Math::max);
            }
        }
        for (LineItem item : items) {
            putIfKnown(confidences, itemPath(item, "quantity"), item.fieldConfidences().get("quantity"));
            putIfKnown(confidences, itemPath(item, "unitPrice"), item.fieldConfidences().get("unitPrice"));
            putIfKnown(confidences, itemPath(item, "preDiscountAmount"), item.fieldConfidences().get("preDiscountAmount"));
            putIfKnown(confidences, itemPath(item, "discountAmount"), item.fieldConfidences().get("discountAmount"));
            putIfKnown(confidences, itemPath(item, "finalAmount"), item.fieldConfidences().get("finalAmount"));
        }
        for (Adjustment adjustment : adjustments) {
            putIfKnown(confidences, adjustmentPath(adjustment), adjustment.amountConfidence());
        }
        return confidences;
    }

    private Map<String, CandidateValue> selectedCandidates(List<CandidateValue> candidates) {
        return candidates.stream()
                .filter(this::selectedCandidate)
                .collect(Collectors.toMap(
                        CandidateValue::fieldPath,
                        Function.identity(),
                        (left, right) -> left.confidence() >= right.confidence() ? left : right,
                        LinkedHashMap::new
                ));
    }

    private List<FieldSuggestion> candidateSuggestionsForPath(String path,
                                                              List<CandidateValue> candidates,
                                                              List<LineItem> items,
                                                              List<Adjustment> adjustments,
                                                              Amounts amounts) {
        Map<String, CandidateValue> bestByValue = new LinkedHashMap<>();
        for (CandidateValue candidate : candidates) {
            if (!path.equals(candidate.fieldPath()) || selectedCandidate(candidate)) {
                continue;
            }
            if (!usefulCandidate(candidate, path, items, adjustments, amounts)) {
                continue;
            }
            String valueKey = normalizedValue(candidate);
            CandidateValue existing = bestByValue.get(valueKey);
            if (existing == null || candidate.confidence() > existing.confidence()) {
                bestByValue.put(valueKey, candidate);
            }
        }
        return bestByValue.values().stream()
                .map(candidate -> toSuggestion(candidate, path))
                .sorted(Comparator.comparingDouble(FieldSuggestion::confidence).reversed())
                .toList();
    }

    private boolean usefulCandidate(CandidateValue candidate,
                                    String path,
                                    List<LineItem> items,
                                    List<Adjustment> adjustments,
                                    Amounts amounts) {
        if (candidate.confidence() < suggestionThreshold(candidate, path)) {
            return false;
        }
        if (candidate.reasons().stream().anyMatch(reason -> reason.startsWith("INVALID_"))) {
            return false;
        }
        if (singleItemDiscountDocument(items, adjustments, amounts)
                && path.endsWith("/preDiscountAmount")
                && lessThanGross(candidate, amounts.grossTotal())) {
            return false;
        }
        return hasMeaningfulReviewSupport(candidate, path);
    }

    private boolean targetedRoiCandidate(CandidateValue candidate) {
        return candidate != null
                && (candidate.reasons().contains("TARGETED_OCR_REGION")
                || candidate.reasons().contains("NUMERIC_CELL_OCR")
                || (candidate.sourceAttemptId() != null && candidate.sourceAttemptId().startsWith("roi-")));
    }

    private boolean hasMeaningfulReviewSupport(CandidateValue candidate, String path) {
        List<String> reasons = candidate.reasons();
        if (path.endsWith("/quantity")) {
            return reasons.contains("SEMANTIC_COLUMN_QUANTITY")
                    || reasons.contains("QUANTITY_COLUMN")
                    || (reasons.contains("QUANTITY_DECIMAL_SHAPE") && reasons.contains("LITER_UNIT_NEARBY"));
        }
        if (path.endsWith("/unitPrice")) {
            return reasons.contains("SEMANTIC_COLUMN_UNIT_PRICE")
                    || reasons.contains("UNIT_PRICE_COLUMN")
                    || reasons.contains("UNIT_PRICE_DECIMAL_SHAPE");
        }
        if (path.endsWith("/preDiscountAmount") || path.endsWith("/finalAmount")) {
            return reasons.contains("SEMANTIC_COLUMN_AMOUNT")
                    || reasons.contains("ITEM_AMOUNT_COLUMN");
        }
        if (path.startsWith("/adjustments/") && path.endsWith("/amount")) {
            return reasons.contains("SEMANTIC_COLUMN_DISCOUNT_AMOUNT")
                    || reasons.contains("DISCOUNT_AMOUNT_COLUMN")
                    || (reasons.contains("MONEY_AMOUNT_SHAPE") && reasons.contains("DISCOUNT_ROW_NUMERIC_TOKEN"));
        }
        return reasons.stream().anyMatch(reason ->
                reason.startsWith("VALID_")
                        || reason.startsWith("EXACT_")
                        || reason.endsWith("_ROW")
                        || reason.endsWith("_LABEL")
                        || reason.endsWith("_PATTERN"));
    }

    private FieldSuggestion toSuggestion(CandidateValue candidate, String path) {
        List<String> reasons = new ArrayList<>(candidate.reasons());
        reasons.add("CANONICAL_FIELD_REMAINS_UNKNOWN");
        reasons.add("BELOW_OR_FAILED_CANONICAL_ACCEPTANCE");
        reasons.add("HAS_SEMANTIC_OR_LAYOUT_SUPPORT");
        reasons.add("REVIEW_ONLY_DOES_NOT_MUTATE_CANONICAL");
        if (candidate.evidenceFamilyCount() > 1) {
            reasons.add("EVIDENCE_FAMILY_COUNT=%d".formatted(candidate.evidenceFamilyCount()));
        }
        return new FieldSuggestion(
                path,
                displayValue(candidate),
                normalizedValue(candidate),
                round(candidate.confidence()),
                suggestionSource(candidate),
                candidate.evidenceIds(),
                dedupe(reasons)
        );
    }

    private SuggestionSource suggestionSource(CandidateValue candidate) {
        if (candidate.source() == EvidenceSource.DERIVED) {
            return SuggestionSource.DERIVED;
        }
        if (candidate.sourceFamilyCount() > 1) {
            return SuggestionSource.CROSS_SOURCE;
        }
        if (candidate.reasons().contains("TARGETED_OCR_REGION")
                || candidate.reasons().contains("NUMERIC_CELL_OCR")
                || (candidate.sourceAttemptId() != null && candidate.sourceAttemptId().startsWith("roi-"))) {
            return SuggestionSource.TARGETED_OCR;
        }
        return SuggestionSource.OCR;
    }

    private void mirrorSingleItemDiscountSuggestions(List<LineItem> items,
                                                     List<Adjustment> adjustments,
                                                     Map<String, List<FieldSuggestion>> byPath) {
        if (items.size() != 1 || adjustments.size() != 1 || !"DISCOUNT".equalsIgnoreCase(adjustments.getFirst().type())) {
            return;
        }
        String adjustmentPath = adjustmentPath(adjustments.getFirst());
        List<FieldSuggestion> adjustmentSuggestions = byPath.getOrDefault(adjustmentPath, List.of());
        if (adjustmentSuggestions.isEmpty()) {
            return;
        }
        String itemDiscountPath = itemPath(items.getFirst(), "discountAmount");
        List<FieldSuggestion> mirrored = adjustmentSuggestions.stream()
                .map(suggestion -> new FieldSuggestion(
                        itemDiscountPath,
                        suggestion.value(),
                        suggestion.normalizedValue(),
                        suggestion.confidence(),
                        suggestion.source(),
                        merged(suggestion.evidenceIds(), items.getFirst().evidenceIds()),
                        dedupe(append(suggestion.reasons(), "DISCOUNT_LINKED_TO_SINGLE_ITEM"))
                ))
                .toList();
        byPath.merge(itemDiscountPath, mirrored, this::mergeSuggestions);
    }

    private void addUnitSuggestions(List<LineItem> items,
                                    Map<String, List<FieldSuggestion>> byPath,
                                    Map<String, String> canonicalValues) {
        for (LineItem item : items) {
            String unitPath = itemPath(item, "unit");
            if (canonicalValues.get(unitPath) != null) {
                continue;
            }
            String quantityPath = itemPath(item, "quantity");
            List<FieldSuggestion> quantitySuggestions = byPath.getOrDefault(quantityPath, List.of());
            FieldSuggestion quantityWithLiter = quantitySuggestions.stream()
                    .filter(suggestion -> suggestion.reasons().contains("LITER_UNIT_NEARBY"))
                    .findFirst()
                    .orElse(null);
            if (quantityWithLiter == null) {
                continue;
            }
            FieldSuggestion unit = new FieldSuggestion(
                    unitPath,
                    "L",
                    "L",
                    round(Math.min(0.74, quantityWithLiter.confidence() * 0.92)),
                    quantityWithLiter.source(),
                    quantityWithLiter.evidenceIds(),
                    dedupe(List.of(
                            "SUGGESTED_FROM_LITER_UNIT_NEARBY",
                            "FUEL_QUANTITY_CONTEXT",
                            "CANONICAL_FIELD_REMAINS_UNKNOWN",
                            "REVIEW_ONLY_DOES_NOT_MUTATE_CANONICAL"
                    ))
            );
            byPath.merge(unitPath, List.of(unit), this::mergeSuggestions);
        }
    }

    private void jointlyRankSingleItemFinancialSuggestions(List<LineItem> items,
                                                           List<Adjustment> adjustments,
                                                           Amounts amounts,
                                                           ValidationResult validation,
                                                           Map<String, CandidateValue> selectedCandidates,
                                                           Map<String, List<FieldSuggestion>> byPath,
                                                           Map<String, String> canonicalValues) {
        if (!singleItemDiscountDocument(items, adjustments, amounts)) {
            return;
        }
        LineItem item = items.getFirst();
        Adjustment adjustment = adjustments.getFirst();
        BigDecimal grossTotal = amounts.grossTotal();
        double grossConfidence = selectedCandidates.containsKey("/amounts/grossTotal")
                ? selectedCandidates.get("/amounts/grossTotal").confidence()
                : 0.75;
        List<String> grossEvidence = selectedCandidates.containsKey("/amounts/grossTotal")
                ? selectedCandidates.get("/amounts/grossTotal").evidenceIds()
                : List.of();

        String finalPath = itemPath(item, "finalAmount");
        FieldSuggestion finalSuggestion = finalAmountSuggestion(item, grossTotal, grossConfidence, grossEvidence, validation, finalPath);
        if (canonicalValues.get(finalPath) == null) {
            byPath.merge(finalPath, List.of(finalSuggestion), this::mergeSuggestions);
        }

        String preDiscountPath = itemPath(item, "preDiscountAmount");
        String lineDiscountPath = itemPath(item, "discountAmount");
        String adjustmentDiscountPath = adjustmentPath(adjustment);
        List<FieldSuggestion> amountSuggestions = byPath.getOrDefault(preDiscountPath, List.of());
        List<FieldSuggestion> discountSuggestions = mergeSuggestions(
                byPath.getOrDefault(lineDiscountPath, List.of()),
                byPath.getOrDefault(adjustmentDiscountPath, List.of())
        );
        if (amountSuggestions.isEmpty()) {
            return;
        }

        List<FinancialSuggestionCombination> combinations = rankedFinancialCombinations(
                item,
                adjustment,
                amountSuggestions,
                discountSuggestions,
                finalSuggestion,
                grossTotal,
                grossEvidence
        );
        for (FinancialSuggestionCombination combination : combinations.stream().limit(MAX_SUGGESTIONS_PER_FIELD).toList()) {
            FieldSuggestion amount = rerankedFinancialSuggestion(
                    combination.amount(),
                    preDiscountPath,
                    combination.score(),
                    combination.reasons()
            );
            FieldSuggestion lineDiscount = rerankedFinancialSuggestion(
                    withPath(combination.discount(), lineDiscountPath),
                    lineDiscountPath,
                    combination.score(),
                    combination.reasons()
            );
            FieldSuggestion adjustmentDiscount = rerankedFinancialSuggestion(
                    withPath(combination.discount(), adjustmentDiscountPath),
                    adjustmentDiscountPath,
                    combination.score(),
                    combination.reasons()
            );
            FieldSuggestion finalAmount = rerankedFinancialSuggestion(
                    finalSuggestion,
                    finalPath,
                    combination.score(),
                    combination.reasons()
            );
            if (canonicalValues.get(preDiscountPath) == null) {
                byPath.merge(preDiscountPath, List.of(amount), this::mergeSuggestions);
            }
            if (canonicalValues.get(lineDiscountPath) == null) {
                byPath.merge(lineDiscountPath, List.of(lineDiscount), this::mergeSuggestions);
            }
            if (canonicalValues.get(adjustmentDiscountPath) == null) {
                byPath.merge(adjustmentDiscountPath, List.of(adjustmentDiscount), this::mergeSuggestions);
            }
            if (canonicalValues.get(finalPath) == null) {
                byPath.merge(finalPath, List.of(finalAmount), this::mergeSuggestions);
            }
        }
    }

    private FieldSuggestion finalAmountSuggestion(LineItem item,
                                                  BigDecimal grossTotal,
                                                  double grossConfidence,
                                                  List<String> grossEvidence,
                                                  ValidationResult validation,
                                                  String finalPath) {
        List<String> reasons = new ArrayList<>(List.of(
                "DERIVED_FROM_SINGLE_ITEM_DOCUMENT_TOTAL",
                "SINGLE_ITEM_DOCUMENT",
                "NO_OTHER_BILLABLE_ITEMS_OR_FEES",
                "REVIEW_ONLY_DOES_NOT_MUTATE_CANONICAL"
        ));
        if (paymentReconcilesToGross(validation)) {
            reasons.add("PAYMENT_RECONCILES_TO_GROSS");
        }
        return new FieldSuggestion(
                finalPath,
                scaleMoney(grossTotal).toPlainString(),
                scaleMoney(grossTotal).toPlainString(),
                round(Math.min(0.82, grossConfidence)),
                SuggestionSource.DERIVED,
                merged(item.evidenceIds(), grossEvidence),
                dedupe(reasons)
        );
    }

    private List<FinancialSuggestionCombination> rankedFinancialCombinations(LineItem item,
                                                                             Adjustment adjustment,
                                                                             List<FieldSuggestion> amountSuggestions,
                                                                             List<FieldSuggestion> discountSuggestions,
                                                                             FieldSuggestion finalSuggestion,
                                                                             BigDecimal grossTotal,
                                                                             List<String> grossEvidence) {
        List<FinancialSuggestionCombination> combinations = new ArrayList<>();
        for (FieldSuggestion amount : amountSuggestions) {
            BigDecimal amountValue = parseDecimal(amount.normalizedValue());
            if (amountValue == null) {
                continue;
            }
            for (FieldSuggestion discount : discountSuggestions) {
                BigDecimal discountValue = parseDecimal(discount.normalizedValue());
                if (discountValue == null || discountValue.signum() < 0) {
                    continue;
                }
                BigDecimal computedFinal = amountValue.subtract(discountValue).setScale(2, RoundingMode.HALF_UP);
                boolean reconciles = close(computedFinal, grossTotal);
                combinations.add(new FinancialSuggestionCombination(
                        amount,
                        discount,
                        jointFinancialScore(amount, discount, finalSuggestion, reconciles),
                        jointFinancialReasons(reconciles, false)
                ));
            }
            derivedDiscountSuggestion(item, adjustment, amount, amountValue, grossTotal, grossEvidence, discountSuggestions)
                    .ifPresent(discount -> combinations.add(new FinancialSuggestionCombination(
                            amount,
                            discount,
                            jointFinancialScore(amount, discount, finalSuggestion, true),
                            jointFinancialReasons(true, true)
                    )));
        }
        return combinations.stream()
                .sorted(Comparator.comparingDouble(FinancialSuggestionCombination::score).reversed())
                .toList();
    }

    private java.util.Optional<FieldSuggestion> derivedDiscountSuggestion(LineItem item,
                                                                          Adjustment adjustment,
                                                                          FieldSuggestion amount,
                                                                          BigDecimal amountValue,
                                                                          BigDecimal grossTotal,
                                                                          List<String> grossEvidence,
                                                                          List<FieldSuggestion> discountSuggestions) {
        BigDecimal derivedDiscount = amountValue.subtract(grossTotal).setScale(2, RoundingMode.HALF_UP);
        if (derivedDiscount.signum() < 0) {
            return java.util.Optional.empty();
        }
        boolean hasDiscountEvidence = !discountSuggestions.isEmpty();
        boolean supportedByDiscountEvidence = discountSuggestions.stream()
                .map(suggestion -> parseDecimal(suggestion.normalizedValue()))
                .anyMatch(value -> value != null && close(value, derivedDiscount, DISCOUNT_OCR_SUPPORT_TOLERANCE));
        if (hasDiscountEvidence && !supportedByDiscountEvidence) {
            return java.util.Optional.empty();
        }
        double confidence = round(Math.min(amount.confidence(), 0.74));
        List<String> reasons = dedupe(List.of(
                "DERIVED_FROM_PRE_DISCOUNT_AMOUNT_AND_GROSS_TOTAL",
                "SINGLE_ITEM_DOCUMENT",
                "DISCOUNT_IMMEDIATELY_FOLLOWS_ITEM",
                "NO_OTHER_BILLABLE_ITEMS_OR_FEES",
                "BOUNDED_BY_WEAKEST_INPUT",
                "REVIEW_ONLY_DOES_NOT_MUTATE_CANONICAL"
        ));
        List<String> evidence = merged(merged(amount.evidenceIds(), grossEvidence), adjustment.evidenceIds());
        if (supportedByDiscountEvidence) {
            evidence = merged(evidence, discountSuggestions.stream()
                    .filter(suggestion -> {
                        BigDecimal value = parseDecimal(suggestion.normalizedValue());
                        return value != null && close(value, derivedDiscount, DISCOUNT_OCR_SUPPORT_TOLERANCE);
                    })
                    .flatMap(suggestion -> suggestion.evidenceIds().stream())
                    .toList());
            reasons = dedupe(append(reasons, "DERIVED_DISCOUNT_SUPPORTED_BY_NEARBY_OCR_DISCOUNT_CANDIDATE"));
        }
        return java.util.Optional.of(new FieldSuggestion(
                itemPath(item, "discountAmount"),
                derivedDiscount.toPlainString(),
                derivedDiscount.toPlainString(),
                confidence,
                SuggestionSource.DERIVED,
                evidence,
                reasons
        ));
    }

    private double jointFinancialScore(FieldSuggestion amount,
                                       FieldSuggestion discount,
                                       FieldSuggestion finalSuggestion,
                                       boolean reconciles) {
        double score = (amount.confidence() + discount.confidence() + finalSuggestion.confidence()) / 3.0;
        if (reconciles) {
            score += 0.20;
        } else {
            score -= 0.28;
        }
        if (amount.source() == SuggestionSource.TARGETED_OCR) {
            score += 0.04;
        }
        if (discount.source() == SuggestionSource.TARGETED_OCR) {
            score += 0.04;
        }
        if (discount.source() == SuggestionSource.DERIVED) {
            score -= 0.03;
        }
        return round(score);
    }

    private List<String> jointFinancialReasons(boolean reconciles, boolean derivedDiscount) {
        List<String> reasons = new ArrayList<>(List.of(
                "JOINT_FINANCIAL_SUGGESTION_RANKING",
                "RANKED_WITH_ITEM_AMOUNT_DISCOUNT_AND_FINAL_AMOUNT"
        ));
        if (reconciles) {
            reasons.add("AMOUNT_DISCOUNT_FINAL_RECONCILES");
        } else {
            reasons.add("AMOUNT_DISCOUNT_FINAL_DOES_NOT_RECONCILE");
        }
        if (derivedDiscount) {
            reasons.add("JOINT_RANKED_DERIVED_DISCOUNT");
        }
        return dedupe(reasons);
    }

    private FieldSuggestion rerankedFinancialSuggestion(FieldSuggestion suggestion,
                                                        String path,
                                                        double score,
                                                        List<String> jointReasons) {
        double reviewOnlyCap = path.endsWith("/finalAmount") ? 0.82 : 0.79;
        double confidence = round(Math.max(suggestion.confidence(), Math.min(reviewOnlyCap, score)));
        return new FieldSuggestion(
                path,
                suggestion.value(),
                suggestion.normalizedValue(),
                confidence,
                suggestion.source(),
                suggestion.evidenceIds(),
                dedupe(merged(suggestion.reasons(), jointReasons))
        );
    }

    private FieldSuggestion withPath(FieldSuggestion suggestion, String path) {
        if (path.equals(suggestion.path())) {
            return suggestion;
        }
        return new FieldSuggestion(
                path,
                suggestion.value(),
                suggestion.normalizedValue(),
                suggestion.confidence(),
                suggestion.source(),
                suggestion.evidenceIds(),
                suggestion.reasons()
        );
    }

    private ReviewField reviewField(String path,
                                    String canonicalValue,
                                    Double acceptedConfidence,
                                    List<FieldSuggestion> suggestions) {
        if (canonicalValue != null) {
            return new ReviewField(
                    path,
                    ReviewFieldState.ACCEPTED,
                    canonicalValue,
                    acceptedConfidence == null ? 0.0 : round(acceptedConfidence),
                    null,
                    List.of(),
                    List.of("CANONICAL_VALUE_ACCEPTED")
            );
        }
        if (suggestions != null && !suggestions.isEmpty()) {
            FieldSuggestion best = suggestions.getFirst();
            return new ReviewField(
                    path,
                    ReviewFieldState.SUGGESTED,
                    best.value(),
                    best.confidence(),
                    best.source(),
                    best.evidenceIds(),
                    best.reasons()
            );
        }
        return new ReviewField(path, ReviewFieldState.UNKNOWN, null, 0.0, null, List.of(), List.of("NO_USEFUL_REVIEW_SUGGESTION"));
    }

    private List<FieldSuggestion> trim(List<FieldSuggestion> suggestions) {
        return mergeSuggestions(List.of(), suggestions).stream()
                .sorted(Comparator.comparingDouble(FieldSuggestion::confidence).reversed())
                .limit(MAX_SUGGESTIONS_PER_FIELD)
                .toList();
    }

    private List<FieldSuggestion> mergeSuggestions(List<FieldSuggestion> left, List<FieldSuggestion> right) {
        Map<String, FieldSuggestion> byValue = new LinkedHashMap<>();
        for (FieldSuggestion suggestion : mergedSuggestionLists(left, right)) {
            FieldSuggestion existing = byValue.get(suggestion.normalizedValue());
            if (existing == null || suggestion.confidence() > existing.confidence()) {
                byValue.put(suggestion.normalizedValue(), suggestion);
            }
        }
        return byValue.values().stream()
                .sorted(Comparator.comparingDouble(FieldSuggestion::confidence).reversed())
                .toList();
    }

    private List<FieldSuggestion> mergedSuggestionLists(List<FieldSuggestion> left, List<FieldSuggestion> right) {
        List<FieldSuggestion> result = new ArrayList<>();
        if (left != null) {
            result.addAll(left);
        }
        if (right != null) {
            result.addAll(right);
        }
        return result;
    }

    private boolean singleItemDiscountDocument(List<LineItem> items, List<Adjustment> adjustments, Amounts amounts) {
        return items.size() == 1
                && adjustments.size() == 1
                && "DISCOUNT".equalsIgnoreCase(adjustments.getFirst().type())
                && amounts != null
                && amounts.grossTotal() != null
                && noFees(adjustments, amounts);
    }

    private boolean noFees(List<Adjustment> adjustments, Amounts amounts) {
        boolean hasFeeAdjustment = adjustments.stream().anyMatch(adjustment -> "FEE".equalsIgnoreCase(adjustment.type()));
        return !hasFeeAdjustment && (amounts.feeTotal() == null || scaleMoney(amounts.feeTotal()).signum() == 0);
    }

    private boolean lessThanGross(CandidateValue candidate, BigDecimal grossTotal) {
        BigDecimal value = parseDecimal(normalizedValue(candidate));
        return value != null
                && grossTotal != null
                && value.compareTo(grossTotal) < 0
                && !close(value, grossTotal);
    }

    private boolean paymentReconcilesToGross(ValidationResult validation) {
        return validation != null
                && validation.checks().stream().anyMatch(check ->
                "PAYMENT_RECONCILES_TO_GROSS".equals(check.code())
                        && check.status() == ReconciliationCheckStatus.PASSED);
    }

    private boolean selectedCandidate(CandidateValue candidate) {
        return candidate.evidenceFamilyKey() != null && candidate.evidenceFamilyKey().startsWith("SELECTED:");
    }

    private double suggestionThreshold(CandidateValue candidate, String path) {
        if (targetedRoiCandidate(candidate) && hasMeaningfulReviewSupport(candidate, path)) {
            return Math.min(suggestionThreshold(path), TARGETED_ROI_SUGGESTION_THRESHOLD);
        }
        return suggestionThreshold(path);
    }

    private double suggestionThreshold(String path) {
        if (path.startsWith("/adjustments/")) {
            return ADJUSTMENT_SUGGESTION_THRESHOLD;
        }
        return LINE_ITEM_SUGGESTION_THRESHOLD;
    }

    private String itemPath(LineItem item, String field) {
        return "/lineItems/%s/%s".formatted(item.id(), field);
    }

    private String adjustmentPath(Adjustment adjustment) {
        return "/adjustments/%s/amount".formatted(adjustment.id());
    }

    private String decimalValue(BigDecimal value) {
        return value == null ? null : value.toPlainString();
    }

    private String textValue(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    private String displayValue(CandidateValue candidate) {
        return candidate.value() == null ? candidate.normalizedValue() : candidate.value();
    }

    private String normalizedValue(CandidateValue candidate) {
        return candidate.normalizedValue() == null ? candidate.value() : candidate.normalizedValue();
    }

    private BigDecimal parseDecimal(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return new BigDecimal(value.replace(",", "."));
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private BigDecimal scaleMoney(BigDecimal value) {
        return value == null ? null : value.setScale(2, RoundingMode.HALF_UP);
    }

    private boolean close(BigDecimal left, BigDecimal right) {
        return close(left, right, CENT_TOLERANCE);
    }

    private boolean close(BigDecimal left, BigDecimal right, BigDecimal tolerance) {
        if (left == null || right == null) {
            return false;
        }
        return left.subtract(right).abs().compareTo(tolerance) <= 0;
    }

    private void putIfKnown(Map<String, Double> confidences, String path, Double confidence) {
        if (confidence != null && confidence > 0.0) {
            confidences.merge(path, confidence, Math::max);
        }
    }

    private List<String> merged(List<String> left, List<String> right) {
        List<String> result = new ArrayList<>();
        if (left != null) {
            result.addAll(left);
        }
        if (right != null) {
            result.addAll(right);
        }
        return dedupe(result);
    }

    private List<String> append(List<String> values, String value) {
        List<String> result = new ArrayList<>(values == null ? List.of() : values);
        result.add(value);
        return result;
    }

    private List<String> dedupe(List<String> values) {
        return List.copyOf(new LinkedHashSet<>(values == null ? List.of() : values));
    }

    private double round(double value) {
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            return 0.0;
        }
        return BigDecimal.valueOf(Math.max(0.0, Math.min(1.0, value)))
                .setScale(2, RoundingMode.HALF_UP)
                .doubleValue();
    }

    private record FinancialSuggestionCombination(
            FieldSuggestion amount,
            FieldSuggestion discount,
            double score,
            List<String> reasons
    ) {
    }
}
