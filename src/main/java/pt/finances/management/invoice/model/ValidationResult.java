package pt.finances.management.invoice.model;

import java.util.List;

public record ValidationResult(
        ArithmeticStatus arithmeticStatus,
        List<ReconciliationCheck> checks,
        List<ReconciliationDifference> differences,
        List<String> passedRules,
        List<String> failedRules,
        List<String> conflictingFields
) {
    public ValidationResult {
        checks = checks == null ? List.of() : List.copyOf(checks);
        differences = differences == null ? List.of() : List.copyOf(differences);
        passedRules = passedRules == null ? List.of() : List.copyOf(passedRules);
        failedRules = failedRules == null ? List.of() : List.copyOf(failedRules);
        conflictingFields = conflictingFields == null ? List.of() : List.copyOf(conflictingFields);
    }
}
