package pt.finances.management.invoice.processing;

import java.util.List;

public record InvoiceValidationSummary(
        AutomationDecision decision,
        List<InvoiceValidationIssue> issues,
        List<String> passedChecks,
        List<String> decisionReasons
) {
    public InvoiceValidationSummary {
        issues = issues == null ? List.of() : List.copyOf(issues);
        passedChecks = passedChecks == null ? List.of() : List.copyOf(passedChecks);
        decisionReasons = decisionReasons == null ? List.of() : List.copyOf(decisionReasons);
    }

    public boolean hasCriticalIssues() {
        return issues.stream().anyMatch(issue -> issue.severity() == ValidationSeverity.CRITICAL);
    }
}
