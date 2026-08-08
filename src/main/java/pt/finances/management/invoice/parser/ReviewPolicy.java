package pt.finances.management.invoice.parser;

import pt.finances.management.invoice.model.ArithmeticStatus;
import pt.finances.management.invoice.model.ConfidenceSummary;
import pt.finances.management.invoice.model.ExtractionWarning;
import pt.finances.management.invoice.model.ReviewInfo;
import pt.finances.management.invoice.model.ReviewState;
import pt.finances.management.invoice.model.WarningCode;
import pt.finances.management.invoice.model.WarningSeverity;
import pt.finances.management.invoice.model.ValidationResult;

import java.util.ArrayList;
import java.util.List;

public class ReviewPolicy {

    public ReviewInfo review(ConfidenceSummary confidence,
                             ValidationResult validation,
                             List<ExtractionWarning> warnings) {
        List<String> reasons = new ArrayList<>();
        List<String> actions = new ArrayList<>();

        if (confidence.criticalFields().confidence() < 0.75) {
            reasons.add("CRITICAL_FIELDS_UNCERTAIN");
            actions.add("Review merchant, document number, date, currency, and total");
        }
        if (validation.arithmeticStatus() == ArithmeticStatus.FAILED) {
            reasons.add("TOTALS_DO_NOT_RECONCILE");
            actions.add("Compare totals with the document");
        }
        if (warnings.stream().anyMatch(warning -> warning.code() == WarningCode.TOTALS_NOT_FULLY_RECONCILABLE)) {
            reasons.add("TOTALS_NOT_FULLY_RECONCILABLE");
            actions.add("Review missing monetary amounts before relying on line-level reconciliation");
        }
        if (warnings.stream().anyMatch(warning -> warning.severity() == WarningSeverity.SEVERE)) {
            reasons.add("SEVERE_WARNING_PRESENT");
            actions.add("Resolve severe extraction warnings");
        }
        if (warnings.stream().anyMatch(warning -> warning.code() == WarningCode.NO_RELIABLE_LINE_ITEMS)) {
            reasons.add("NO_RELIABLE_LINE_ITEMS");
            actions.add("Add missing product rows or import without line items after review");
        }
        if (warnings.stream().anyMatch(warning -> warning.code() == WarningCode.PAYMENT_REFERENCE_NOT_CONFIRMED_PAYMENT)) {
            reasons.add("PAYMENT_INSTRUCTION_IS_NOT_COMPLETED_PAYMENT");
            actions.add("Confirm whether the invoice has been paid");
        }

        boolean required = !reasons.isEmpty();
        ReviewState state = required ? ReviewState.NEEDS_REVIEW : ReviewState.READY_FOR_IMPORT;
        return new ReviewInfo(state, required, reasons, actions);
    }
}
