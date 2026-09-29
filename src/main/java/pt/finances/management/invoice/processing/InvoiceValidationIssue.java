package pt.finances.management.invoice.processing;

public record InvoiceValidationIssue(
        ValidationSeverity severity,
        String code,
        String field,
        String message
) {
}
