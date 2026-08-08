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
        String errorMessage
) {
    public OcrAttemptSummary {
        languages = languages == null ? List.of() : List.copyOf(languages);
        sampleLines = sampleLines == null ? List.of() : List.copyOf(sampleLines);
    }
}
