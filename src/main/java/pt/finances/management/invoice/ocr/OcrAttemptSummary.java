package pt.finances.management.invoice.ocr;

import java.util.List;

public record OcrAttemptSummary(
        String id,
        int page,
        String preprocessing,
        boolean cropped,
        Integer cropLeft,
        Integer cropTop,
        Integer cropWidth,
        Integer cropHeight,
        int pageSegmentationMode,
        List<String> languages,
        boolean succeeded,
        int tokenCount,
        double meanConfidence,
        double medianConfidence,
        double usefulTokenRatio,
        double qualityScore,
        long durationMillis,
        List<String> sampleLines,
        String errorMessage,
        String regionId,
        RegionPurpose regionPurpose,
        String semanticColumn,
        List<String> regionEvidenceIds,
        boolean numericOnly
) {
    public OcrAttemptSummary {
        languages = languages == null ? List.of() : List.copyOf(languages);
        sampleLines = sampleLines == null ? List.of() : List.copyOf(sampleLines);
        regionEvidenceIds = regionEvidenceIds == null ? List.of() : List.copyOf(regionEvidenceIds);
    }

    public OcrAttemptSummary(String id,
                             int page,
                             String preprocessing,
                             boolean cropped,
                             Integer cropLeft,
                             Integer cropTop,
                             Integer cropWidth,
                             Integer cropHeight,
                             int pageSegmentationMode,
                             List<String> languages,
                             boolean succeeded,
                             int tokenCount,
                             double meanConfidence,
                             double medianConfidence,
                             double usefulTokenRatio,
                             double qualityScore,
                             long durationMillis,
                             List<String> sampleLines,
                             String errorMessage) {
        this(
                id,
                page,
                preprocessing,
                cropped,
                cropLeft,
                cropTop,
                cropWidth,
                cropHeight,
                pageSegmentationMode,
                languages,
                succeeded,
                tokenCount,
                meanConfidence,
                medianConfidence,
                usefulTokenRatio,
                qualityScore,
                durationMillis,
                sampleLines,
                errorMessage,
                null,
                null,
                null,
                List.of(),
                false
        );
    }
}
