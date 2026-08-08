package pt.finances.management.invoice.parser;

import pt.finances.management.invoice.model.Amounts;
import pt.finances.management.invoice.model.ArithmeticStatus;
import pt.finances.management.invoice.model.CandidateValue;
import pt.finances.management.invoice.model.ConfidenceScore;
import pt.finances.management.invoice.model.ConfidenceSummary;
import pt.finances.management.invoice.model.DocumentData;
import pt.finances.management.invoice.model.ExtractionWarning;
import pt.finances.management.invoice.model.FiscalData;
import pt.finances.management.invoice.model.LineItem;
import pt.finances.management.invoice.model.PartyData;
import pt.finances.management.invoice.model.Payment;
import pt.finances.management.invoice.model.RowClassification;
import pt.finances.management.invoice.model.ValidationResult;
import pt.finances.management.invoice.model.WarningSeverity;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class ConfidenceEngine {

    public ConfidenceSummary summarize(DocumentData document,
                                       PartyData merchant,
                                       FiscalData fiscal,
                                       Amounts amounts,
                                       List<LineItem> lineItems,
                                       List<Payment> payments,
                                       List<RowClassification> classifications,
                                       ValidationResult validation,
                                       List<ExtractionWarning> warnings,
                                       List<CandidateValue> candidates) {
        List<ExtractionWarning> safeWarnings = warnings == null ? List.of() : warnings;
        List<CandidateValue> safeCandidates = candidates == null ? List.of() : candidates;
        ConfidenceScore critical = criticalFields(document, merchant, fiscal, amounts, validation, safeCandidates);
        ConfidenceScore amountScore = amounts(amounts, validation, safeCandidates);
        ConfidenceScore lineItemScore = lineItems(lineItems, safeWarnings, validation);
        ConfidenceScore paymentScore = payment(payments);
        ConfidenceScore classificationScore = classification(classifications);
        ConfidenceScore overall = overall(critical, amountScore, lineItemScore, paymentScore, classificationScore, safeWarnings, validation);
        return new ConfidenceSummary(critical, amountScore, lineItemScore, paymentScore, classificationScore, overall);
    }

    private ConfidenceScore criticalFields(DocumentData document,
                                           PartyData merchant,
                                           FiscalData fiscal,
                                           Amounts amounts,
                                           ValidationResult validation,
                                           List<CandidateValue> candidates) {
        List<String> reasons = new ArrayList<>();
        double score = 0.0;
        Optional<CandidateValue> merchantOrIssuer = bestCandidate(
                selectedCandidate(candidates, "/merchant/name", merchant == null ? null : merchant.name()),
                selectedCandidate(candidates, "/fiscal/issuerNif", fiscal == null ? null : fiscal.issuerNif())
        );
        boolean merchantOrIssuerPresent = merchant != null && merchant.name() != null
                || fiscal != null && fiscal.issuerNif() != null;
        score += weightedCandidateQuality(reasons, "MERCHANT_OR_ISSUER", 0.20, merchantOrIssuer, merchantOrIssuerPresent, 0.42);
        score += weightedCandidateQuality(
                reasons,
                "DOCUMENT_NUMBER",
                0.15,
                selectedCandidate(candidates, "/document/number", document == null ? null : document.number()),
                document != null && document.number() != null,
                0.38
        );
        score += weightedCandidateQuality(
                reasons,
                "ISSUE_DATE",
                0.20,
                selectedCandidate(candidates, "/document/issueDate", document == null ? null : document.issueDate()),
                document != null && document.issueDate() != null,
                0.45
        );
        score += weightedCandidateQuality(
                reasons,
                "CURRENCY",
                0.15,
                selectedCandidate(candidates, "/document/currency", document == null ? null : document.currency()),
                document != null && document.currency() != null,
                0.45
        );
        score += weightedCandidateQuality(
                reasons,
                "GROSS_TOTAL",
                0.20,
                selectedCandidate(candidates, "/amounts/grossTotal", amounts == null ? null : amounts.grossTotal()),
                amounts != null && amounts.grossTotal() != null,
                0.45
        );
        if (validation != null && validation.arithmeticStatus() == ArithmeticStatus.FAILED) {
            score -= 0.15;
            reasons.add("ARITHMETIC_CONFLICT");
        }
        return new ConfidenceScore(clamp(score), reasons);
    }

    private ConfidenceScore amounts(Amounts amounts, ValidationResult validation, List<CandidateValue> candidates) {
        List<String> reasons = new ArrayList<>();
        double score = 0.1;
        reasons.add("SELECTED_AMOUNT_CANDIDATE_QUALITY");
        score += weightedCandidateQuality(
                reasons,
                "GROSS_TOTAL",
                0.45,
                selectedCandidate(candidates, "/amounts/grossTotal", amounts == null ? null : amounts.grossTotal()),
                amounts != null && amounts.grossTotal() != null,
                0.45
        );
        score += weightedCandidateQuality(
                reasons,
                "TAX_TOTAL",
                0.12,
                selectedCandidate(candidates, "/amounts/taxTotal", amounts == null ? null : amounts.taxTotal()),
                amounts != null && amounts.taxTotal() != null,
                0.40
        );
        score += weightedCandidateQuality(
                reasons,
                "NET_TOTAL",
                0.10,
                Optional.empty(),
                amounts != null && amounts.netTotal() != null,
                0.35
        );
        if (validation != null && validation.arithmeticStatus() == ArithmeticStatus.VALID) {
            score += 0.2;
            reasons.add("ARITHMETIC_RECONCILED");
        } else if (validation != null && validation.arithmeticStatus() == ArithmeticStatus.FAILED) {
            score -= 0.2;
            reasons.add("ARITHMETIC_CONFLICT");
        }
        return new ConfidenceScore(clamp(score), reasons);
    }

    private ConfidenceScore lineItems(List<LineItem> lineItems, List<ExtractionWarning> warnings, ValidationResult validation) {
        List<String> reasons = new ArrayList<>();
        if (lineItems == null || lineItems.isEmpty()) {
            reasons.add("NO_RELIABLE_LINE_ITEMS");
            return new ConfidenceScore(0.35, reasons);
        }
        double average = lineItems.stream().mapToDouble(LineItem::confidence).average().orElse(0.5);
        reasons.add("CLASSIFIED_ITEM_ROWS");
        if (validation != null && validation.passedRules().contains("LINE_TOTALS_RECONCILE_TO_GROSS")) {
            average += 0.08;
            reasons.add("LINE_TOTALS_RECONCILED");
        }
        if (warnings.stream().anyMatch(warning -> warning.code().name().contains("POSSIBLE_PAYMENT_AS_ITEM"))) {
            average -= 0.2;
            reasons.add("POSSIBLE_PAYMENT_AS_ITEM_WARNING");
        }
        return new ConfidenceScore(clamp(average), reasons);
    }

    private ConfidenceScore payment(List<Payment> payments) {
        if (payments == null || payments.isEmpty()) {
            return new ConfidenceScore(0.5, List.of("NO_COMPLETED_PAYMENT_EXTRACTED"));
        }
        double average = payments.stream().mapToDouble(Payment::confidence).average().orElse(0.6);
        return new ConfidenceScore(clamp(average), List.of("PAYMENT_ROWS_CLASSIFIED"));
    }

    private ConfidenceScore classification(List<RowClassification> classifications) {
        if (classifications == null || classifications.isEmpty()) {
            return new ConfidenceScore(0.2, List.of("NO_ROWS_RECONSTRUCTED"));
        }
        double average = classifications.stream().mapToDouble(RowClassification::confidence).average().orElse(0.5);
        return new ConfidenceScore(clamp(average), List.of("ROW_CLASSIFICATION_COMPLETED"));
    }

    private ConfidenceScore overall(ConfidenceScore critical,
                                    ConfidenceScore amounts,
                                    ConfidenceScore lineItems,
                                    ConfidenceScore payment,
                                    ConfidenceScore classification,
                                    List<ExtractionWarning> warnings,
                                    ValidationResult validation) {
        List<String> reasons = new ArrayList<>();
        reasons.add("WEIGHTED_CRITICAL_AMOUNT_CLASSIFICATION_SCORE");
        double score = critical.confidence() * 0.36
                + amounts.confidence() * 0.28
                + classification.confidence() * 0.2
                + lineItems.confidence() * 0.12
                + payment.confidence() * 0.04;
        long severeWarnings = warnings.stream().filter(warning -> warning.severity() == WarningSeverity.SEVERE).count();
        long warningCount = warnings.stream().filter(warning -> warning.severity() == WarningSeverity.WARNING).count();
        score -= severeWarnings * 0.18;
        score -= warningCount * 0.04;
        if (validation != null && validation.arithmeticStatus() == ArithmeticStatus.FAILED) {
            score -= 0.12;
            reasons.add("ARITHMETIC_CONFLICT_PENALTY");
        }
        if (severeWarnings > 0) {
            reasons.add("SEVERE_WARNING_PENALTY");
        }
        return new ConfidenceScore(round(clamp(score)), reasons);
    }

    @SafeVarargs
    private Optional<CandidateValue> bestCandidate(Optional<CandidateValue>... candidates) {
        CandidateValue selected = null;
        for (Optional<CandidateValue> candidate : candidates) {
            if (candidate.isEmpty()) {
                continue;
            }
            if (selected == null || candidate.get().confidence() > selected.confidence()) {
                selected = candidate.get();
            }
        }
        return Optional.ofNullable(selected);
    }

    private Optional<CandidateValue> selectedCandidate(List<CandidateValue> candidates, String fieldPath, Object selectedValue) {
        if (selectedValue == null || candidates == null || candidates.isEmpty()) {
            return Optional.empty();
        }
        return candidates.stream()
                .filter(candidate -> fieldPath.equals(candidate.fieldPath()))
                .filter(candidate -> matchesSelectedValue(candidate, selectedValue))
                .max(java.util.Comparator.comparingDouble(CandidateValue::confidence));
    }

    private boolean matchesSelectedValue(CandidateValue candidate, Object selectedValue) {
        if (candidate == null || selectedValue == null) {
            return false;
        }
        if (selectedValue instanceof BigDecimal selectedDecimal) {
            return parseDecimal(candidate.normalizedValue())
                    .or(() -> parseDecimal(candidate.value()))
                    .map(value -> value.compareTo(selectedDecimal) == 0)
                    .orElse(false);
        }
        String selected = String.valueOf(selectedValue);
        return equalsIgnoreCase(candidate.value(), selected)
                || equalsIgnoreCase(candidate.normalizedValue(), selected)
                || TextNormalizer.normalize(candidate.value()).equals(TextNormalizer.normalize(selected))
                || TextNormalizer.normalize(candidate.normalizedValue()).equals(TextNormalizer.normalize(selected));
    }

    private double weightedCandidateQuality(List<String> reasons,
                                            String label,
                                            double weight,
                                            Optional<CandidateValue> candidate,
                                            boolean present,
                                            double fallbackWhenPresent) {
        if (candidate.isPresent()) {
            CandidateValue value = candidate.get();
            reasons.add(label + "_CANDIDATE_QUALITY");
            if (value.reasons().contains("INDEPENDENT_SOURCE_AGREEMENT")) {
                reasons.add(label + "_INDEPENDENT_SOURCE_CORROBORATED");
            } else if (value.reasons().contains("INDEPENDENT_EVIDENCE_AGREEMENT")) {
                reasons.add(label + "_INDEPENDENT_EVIDENCE_CORROBORATED");
            }
            if (value.reasons().contains("SOURCE_CONFLICT")) {
                reasons.add(label + "_SOURCE_CONFLICT");
            }
            if (value.reasons().contains("OCR_EVIDENCE_CONFLICT")) {
                reasons.add(label + "_OCR_EVIDENCE_CONFLICT");
            }
            if (value.reasons().contains("OCR_VARIANT_CONFLICT")) {
                reasons.add(label + "_OCR_VARIANT_CONFLICT");
            }
            return weight * clamp(value.confidence());
        }
        if (present) {
            reasons.add(label + "_PRESENT_WITHOUT_CANDIDATE_QUALITY");
            return weight * fallbackWhenPresent;
        }
        reasons.add("MISSING_" + label);
        return 0.0;
    }

    private Optional<BigDecimal> parseDecimal(String value) {
        if (value == null || value.isBlank()) {
            return Optional.empty();
        }
        try {
            return Optional.of(new BigDecimal(value.trim().replace(",", ".")));
        } catch (NumberFormatException ignored) {
            return Optional.empty();
        }
    }

    private boolean equalsIgnoreCase(String left, String right) {
        if (left == null || right == null) {
            return false;
        }
        return left.equalsIgnoreCase(right);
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
}
