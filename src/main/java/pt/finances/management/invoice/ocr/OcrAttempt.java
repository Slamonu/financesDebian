package pt.finances.management.invoice.ocr;

import pt.finances.management.invoice.model.PageEvidence;
import pt.finances.management.invoice.model.TextToken;
import pt.finances.management.invoice.model.VisualLine;

import java.util.Arrays;
import java.util.List;

public record OcrAttempt(
        String id,
        int page,
        PreprocessedImage image,
        int pageSegmentationMode,
        List<String> languages,
        String rawText,
        List<PageEvidence> pages,
        List<TextToken> tokens,
        List<VisualLine> visualLines,
        boolean succeeded,
        String errorMessage,
        double meanConfidence,
        double medianConfidence,
        double usefulTokenRatio,
        double qualityScore,
        long durationMillis
) {
    public OcrAttempt {
        languages = languages == null ? List.of() : List.copyOf(languages);
        rawText = rawText == null ? "" : rawText;
        pages = pages == null ? List.of() : List.copyOf(pages);
        tokens = tokens == null ? List.of() : List.copyOf(tokens);
        visualLines = visualLines == null ? List.of() : List.copyOf(visualLines);
    }

    public OcrAttemptSummary toSummary() {
        boolean cropped = image != null && image.cropped();
        return new OcrAttemptSummary(
                id,
                page,
                image == null ? OcrPreprocessingStrategy.ORIGINAL.name() : image.strategy().name(),
                cropped,
                cropped ? image.cropLeft() : null,
                cropped ? image.cropTop() : null,
                cropped ? image.cropWidth() : null,
                cropped ? image.cropHeight() : null,
                pageSegmentationMode,
                languages,
                succeeded,
                tokens.size(),
                meanConfidence,
                medianConfidence,
                usefulTokenRatio,
                qualityScore,
                durationMillis,
                sampleLines(rawText),
                errorMessage
        );
    }

    private List<String> sampleLines(String text) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        return Arrays.stream(text.split("\\R"))
                .map(String::strip)
                .filter(line -> !line.isBlank())
                .limit(8)
                .toList();
    }
}
