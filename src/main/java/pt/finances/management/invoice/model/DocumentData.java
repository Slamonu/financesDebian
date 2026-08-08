package pt.finances.management.invoice.model;

public record DocumentData(
        String type,
        String number,
        String status,
        String issueDate,
        String transactionDate,
        String dueDate,
        String currency,
        String language
) {
}
