package pt.finances.management.invoice.processing;

import org.springframework.stereotype.Service;
import pt.finances.management.invoice.model.ArithmeticStatus;
import pt.finances.management.invoice.model.InvoiceExtractionResult;
import pt.finances.management.invoice.model.ReconciliationCheckStatus;
import pt.finances.management.invoice.model.WarningSeverity;
import pt.finances.management.invoice.parser.PortugueseNifValidator;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

@Service
public class InvoiceValidationService {

    private static final BigDecimal CENT_TOLERANCE = new BigDecimal("0.02");
    private final PortugueseNifValidator nifValidator = new PortugueseNifValidator();

    public InvoiceValidationSummary validate(InvoiceDraft draft,
                                             InvoiceExtractionResult extraction,
                                             FiscalExtractionResult fiscal,
                                             MerchantIdentity merchant) {
        List<InvoiceValidationIssue> issues = new ArrayList<>();
        List<String> passed = new ArrayList<>();
        List<String> reasons = new ArrayList<>();

        requirePresent(draft.total(), "total", issues);
        requirePresent(draft.invoiceDate(), "invoiceDate", issues);
        requirePresent(draft.invoiceNumber(), "invoiceNumber", issues);

        if (merchant == null || merchant.confidence() == FieldConfidence.UNKNOWN) {
            issues.add(new InvoiceValidationIssue(ValidationSeverity.CRITICAL, "MERCHANT_UNCERTAIN", "merchant", "Merchant could not be identified reliably."));
        } else {
            passed.add("Merchant identity has evidence.");
        }

        validateNif(draft.merchantNif(), "merchantNif", issues, passed);
        validateSourceConflicts(draft, fiscal, issues, passed);
        validateFinancialReconciliation(draft, extraction, issues, passed);
        validateWarnings(extraction, issues);

        AutomationDecision decision = decide(draft, issues, passed, reasons);
        return new InvoiceValidationSummary(decision, issues, passed, reasons);
    }

    private void requirePresent(FieldValue<?> field, String name, List<InvoiceValidationIssue> issues) {
        if (field == null || field.value() == null) {
            issues.add(new InvoiceValidationIssue(ValidationSeverity.CRITICAL, "REQUIRED_FIELD_MISSING", name,
                    "Required field is missing: " + name));
        } else if (field.confidence() == FieldConfidence.LOW || field.confidence() == FieldConfidence.UNKNOWN) {
            issues.add(new InvoiceValidationIssue(ValidationSeverity.CRITICAL, "CRITICAL_FIELD_LOW_CONFIDENCE", name,
                    "Required field has low confidence: " + name));
        }
    }

    private void validateNif(FieldValue<String> nif, String field, List<InvoiceValidationIssue> issues, List<String> passed) {
        if (nif == null || nif.value() == null || nif.value().isBlank()) {
            return;
        }
        if (nifValidator.isValid(nif.value())) {
            passed.add(field + " has a valid Portuguese NIF checksum.");
        } else {
            issues.add(new InvoiceValidationIssue(ValidationSeverity.WARNING, "NIF_CHECKSUM_INVALID", field,
                    "NIF/NIPC format or checksum is suspicious."));
        }
    }

    private void validateSourceConflicts(InvoiceDraft draft,
                                         FiscalExtractionResult fiscal,
                                         List<InvoiceValidationIssue> issues,
                                         List<String> passed) {
        if (fiscal.total() != null && draft.total().value() != null) {
            BigDecimal diff = draft.total().value().subtract(fiscal.total()).abs();
            if (diff.compareTo(CENT_TOLERANCE) > 0) {
                issues.add(new InvoiceValidationIssue(ValidationSeverity.CRITICAL, "QR_TEXT_TOTAL_CONFLICT", "total",
                        "QR total and extracted total differ."));
            } else {
                passed.add("QR total agrees with extracted total.");
            }
        }
        for (FieldValue<?> field : List.of(draft.total(), draft.invoiceNumber(), draft.invoiceDate(), draft.atcud())) {
            if (!field.warnings().isEmpty()) {
                issues.add(new InvoiceValidationIssue(ValidationSeverity.CRITICAL, "STRONG_SOURCE_CONFLICT", null,
                        String.join("; ", field.warnings())));
            }
        }
    }

    private void validateFinancialReconciliation(InvoiceDraft draft,
                                                 InvoiceExtractionResult extraction,
                                                 List<InvoiceValidationIssue> issues,
                                                 List<String> passed) {
        if (draft.subtotal().value() != null && draft.vatTotal().value() != null && draft.total().value() != null) {
            BigDecimal expected = draft.subtotal().value().add(draft.vatTotal().value());
            BigDecimal diff = expected.subtract(draft.total().value()).abs();
            if (diff.compareTo(CENT_TOLERANCE) > 0) {
                issues.add(new InvoiceValidationIssue(ValidationSeverity.CRITICAL, "SUBTOTAL_VAT_TOTAL_MISMATCH", "total",
                        "Subtotal plus VAT does not reconcile with total."));
            } else {
                passed.add("Subtotal + VAT reconciles with total.");
            }
        }

        if (draft.paidAmount().value() != null && draft.total().value() != null) {
            BigDecimal diff = draft.paidAmount().value().subtract(draft.total().value()).abs();
            if (diff.compareTo(CENT_TOLERANCE) > 0) {
                issues.add(new InvoiceValidationIssue(ValidationSeverity.ERROR, "PAID_TOTAL_MISMATCH", "paidAmount",
                        "Paid amount does not reconcile with total."));
            } else {
                passed.add("Paid amount reconciles with total.");
            }
        }

        if (extraction.validation() != null) {
            if (extraction.validation().arithmeticStatus() == ArithmeticStatus.FAILED) {
                issues.add(new InvoiceValidationIssue(ValidationSeverity.CRITICAL, "PARSER_RECONCILIATION_FAILED", "amounts",
                        "Existing parser reconciliation failed."));
            }
            extraction.validation().checks().stream()
                    .filter(check -> check.status() == ReconciliationCheckStatus.FAILED)
                    .findAny()
                    .ifPresent(check -> issues.add(new InvoiceValidationIssue(ValidationSeverity.ERROR, check.code(), "amounts",
                            "Financial reconciliation check failed: " + check.code())));
        }
    }

    private void validateWarnings(InvoiceExtractionResult extraction, List<InvoiceValidationIssue> issues) {
        extraction.warnings().stream()
                .filter(warning -> warning.severity() == WarningSeverity.SEVERE)
                .forEach(warning -> issues.add(new InvoiceValidationIssue(ValidationSeverity.ERROR,
                        warning.code().name(), warning.path(), warning.message())));
    }

    private AutomationDecision decide(InvoiceDraft draft,
                                      List<InvoiceValidationIssue> issues,
                                      List<String> passed,
                                      List<String> reasons) {
        boolean critical = issues.stream().anyMatch(issue -> issue.severity() == ValidationSeverity.CRITICAL);
        boolean error = issues.stream().anyMatch(issue -> issue.severity() == ValidationSeverity.ERROR);
        if (critical) {
            reasons.add("At least one critical validation issue requires manual review.");
            return AutomationDecision.MANUAL_REVIEW;
        }
        if (error) {
            reasons.add("Financial or structural errors prevent automatic import.");
            return AutomationDecision.MANUAL_REVIEW;
        }
        if (criticalFieldsHigh(draft) && passed.stream().anyMatch(value -> value.toLowerCase().contains("reconcile"))) {
            reasons.add("Critical fields are high confidence and financial checks reconcile.");
            return AutomationDecision.AUTO_IMPORT;
        }
        reasons.add("Usable draft, but one or more fields need confirmation.");
        return AutomationDecision.IMPORT_DRAFT;
    }

    private boolean criticalFieldsHigh(InvoiceDraft draft) {
        return draft.total().confidence() == FieldConfidence.HIGH
                && highOrMedium(draft.invoiceDate())
                && highOrMedium(draft.invoiceNumber())
                && highOrMedium(draft.merchantName(), draft.merchantNif());
    }

    private boolean highOrMedium(FieldValue<?> field) {
        return field != null && (field.confidence() == FieldConfidence.HIGH || field.confidence() == FieldConfidence.MEDIUM);
    }

    private boolean highOrMedium(FieldValue<?> left, FieldValue<?> right) {
        return highOrMedium(left) || highOrMedium(right);
    }
}
