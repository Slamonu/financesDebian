package pt.finances.management.invoice.model;

import java.util.List;

public record CandidateValue(
        String fieldPath,
        String value,
        String normalizedValue,
        EvidenceSource source,
        List<String> evidenceIds,
        double confidence,
        List<String> reasons,
        String sourceAttemptId,
        String evidenceFamilyKey,
        String sourceFamilyKey,
        int rawCandidateCount,
        int evidenceFamilyCount,
        int sourceFamilyCount,
        int conflictingEvidenceFamilyCount,
        int conflictingSourceFamilyCount
) {
    public CandidateValue {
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

    public CandidateValue(String fieldPath,
                          String value,
                          String normalizedValue,
                          EvidenceSource source,
                          List<String> evidenceIds,
                          double confidence,
                          List<String> reasons,
                          String sourceAttemptId) {
        this(
                fieldPath,
                value,
                normalizedValue,
                source,
                evidenceIds,
                confidence,
                reasons,
                sourceAttemptId,
                defaultEvidenceFamilyKey(source, sourceAttemptId),
                defaultSourceFamilyKey(source),
                1,
                1,
                1,
                0,
                0
        );
    }

    public CandidateValue(String fieldPath,
                          String value,
                          String normalizedValue,
                          EvidenceSource source,
                          List<String> evidenceIds,
                          double confidence,
                          List<String> reasons) {
        this(fieldPath, value, normalizedValue, source, evidenceIds, confidence, reasons, null);
    }

    private static String defaultEvidenceFamilyKey(EvidenceSource source, String sourceAttemptId) {
        String sourceName = source == null ? "UNKNOWN" : source.name();
        return sourceAttemptId == null || sourceAttemptId.isBlank() ? sourceName : sourceName + ":" + sourceAttemptId;
    }

    private static String defaultSourceFamilyKey(EvidenceSource source) {
        return source == null ? "UNKNOWN" : source.name();
    }
}
