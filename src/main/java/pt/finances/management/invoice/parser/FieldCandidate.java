package pt.finances.management.invoice.parser;

import pt.finances.management.invoice.model.EvidenceSource;

import java.util.List;
import java.util.Objects;

record FieldCandidate<T>(
        String fieldPath,
        T value,
        String normalizedValue,
        EvidenceSource source,
        String sourceAttemptId,
        List<String> evidenceIds,
        double confidence,
        List<String> reasons,
        String evidenceFamilyKey,
        String sourceFamilyKey,
        int rawCandidateCount,
        int evidenceFamilyCount,
        int sourceFamilyCount,
        int conflictingEvidenceFamilyCount,
        int conflictingSourceFamilyCount
) {
    FieldCandidate {
        normalizedValue = normalizedValue == null ? Objects.toString(value, "") : normalizedValue;
        evidenceIds = evidenceIds == null ? List.of() : List.copyOf(evidenceIds);
        reasons = reasons == null ? List.of() : List.copyOf(reasons);
        evidenceFamilyKey = evidenceFamilyKey == null || evidenceFamilyKey.isBlank()
                ? defaultEvidenceFamilyKey(source, sourceAttemptId)
                : evidenceFamilyKey;
        sourceFamilyKey = sourceFamilyKey == null || sourceFamilyKey.isBlank()
                ? defaultSourceFamilyKey(source)
                : sourceFamilyKey;
        rawCandidateCount = Math.max(1, rawCandidateCount);
        evidenceFamilyCount = Math.max(1, evidenceFamilyCount);
        sourceFamilyCount = Math.max(1, sourceFamilyCount);
        conflictingEvidenceFamilyCount = Math.max(0, conflictingEvidenceFamilyCount);
        conflictingSourceFamilyCount = Math.max(0, conflictingSourceFamilyCount);
    }

    FieldCandidate(String fieldPath,
                   T value,
                   String normalizedValue,
                   EvidenceSource source,
                   String sourceAttemptId,
                   List<String> evidenceIds,
                   double confidence,
                   List<String> reasons) {
        this(
                fieldPath,
                value,
                normalizedValue,
                source,
                sourceAttemptId,
                evidenceIds,
                confidence,
                reasons,
                defaultEvidenceFamilyKey(source, sourceAttemptId),
                defaultSourceFamilyKey(source)
        );
    }

    FieldCandidate(String fieldPath,
                   T value,
                   String normalizedValue,
                   EvidenceSource source,
                   String sourceAttemptId,
                   List<String> evidenceIds,
                   double confidence,
                   List<String> reasons,
                   String evidenceFamilyKey,
                   String sourceFamilyKey) {
        this(
                fieldPath,
                value,
                normalizedValue,
                source,
                sourceAttemptId,
                evidenceIds,
                confidence,
                reasons,
                evidenceFamilyKey,
                sourceFamilyKey,
                1,
                1,
                1,
                0,
                0
        );
    }

    FieldCandidate<T> withConfidence(double confidence, List<String> reasons) {
        return new FieldCandidate<>(
                fieldPath,
                value,
                normalizedValue,
                source,
                sourceAttemptId,
                evidenceIds,
                confidence,
                reasons,
                evidenceFamilyKey,
                sourceFamilyKey,
                rawCandidateCount,
                evidenceFamilyCount,
                sourceFamilyCount,
                conflictingEvidenceFamilyCount,
                conflictingSourceFamilyCount
        );
    }

    FieldCandidate<T> withDiagnostics(int rawCandidateCount,
                                      int evidenceFamilyCount,
                                      int sourceFamilyCount,
                                      int conflictingEvidenceFamilyCount,
                                      int conflictingSourceFamilyCount) {
        return new FieldCandidate<>(
                fieldPath,
                value,
                normalizedValue,
                source,
                sourceAttemptId,
                evidenceIds,
                confidence,
                reasons,
                evidenceFamilyKey,
                sourceFamilyKey,
                rawCandidateCount,
                evidenceFamilyCount,
                sourceFamilyCount,
                conflictingEvidenceFamilyCount,
                conflictingSourceFamilyCount
        );
    }

    private static String defaultEvidenceFamilyKey(EvidenceSource source, String sourceAttemptId) {
        String sourceName = source == null ? "UNKNOWN" : source.name();
        return sourceAttemptId == null || sourceAttemptId.isBlank() ? sourceName : sourceName + ":" + sourceAttemptId;
    }

    private static String defaultSourceFamilyKey(EvidenceSource source) {
        return source == null ? "UNKNOWN" : source.name();
    }
}
