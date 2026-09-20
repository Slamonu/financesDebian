package pt.finances.management.invoice.ocr;

import pt.finances.management.invoice.model.PageEvidence;
import pt.finances.management.invoice.model.TextToken;
import pt.finances.management.invoice.model.VisualLine;

import java.util.List;

public record OcrAttemptEvidence(
        String id,
        int page,
        String rawText,
        List<PageEvidence> pages,
        List<TextToken> tokens,
        List<VisualLine> visualLines,
        double meanConfidence,
        double qualityScore,
        boolean selected,
        Integer pageSegmentationMode,
        List<String> languages,
        String preprocessing,
        boolean cropped,
        Integer cropLeft,
        Integer cropTop,
        Integer cropWidth,
        Integer cropHeight,
        String regionId,
        RegionPurpose regionPurpose,
        String semanticColumn,
        List<String> regionEvidenceIds,
        boolean numericOnly
) {
    public OcrAttemptEvidence {
        rawText = rawText == null ? "" : rawText;
        pages = pages == null ? List.of() : List.copyOf(pages);
        tokens = tokens == null ? List.of() : List.copyOf(tokens);
        visualLines = visualLines == null ? List.of() : List.copyOf(visualLines);
        pageSegmentationMode = pageSegmentationMode == null || pageSegmentationMode <= 0 ? null : pageSegmentationMode;
        languages = languages == null ? List.of() : List.copyOf(languages);
        preprocessing = preprocessing == null || preprocessing.isBlank() ? "UNKNOWN" : preprocessing;
        cropLeft = cropped ? cropLeft : null;
        cropTop = cropped ? cropTop : null;
        cropWidth = cropped ? cropWidth : null;
        cropHeight = cropped ? cropHeight : null;
        semanticColumn = semanticColumn == null || semanticColumn.isBlank() ? null : semanticColumn;
        regionEvidenceIds = regionEvidenceIds == null ? List.of() : List.copyOf(regionEvidenceIds);
    }

    public OcrAttemptEvidence(String id,
                              int page,
                              String rawText,
                              List<PageEvidence> pages,
                              List<TextToken> tokens,
                              List<VisualLine> visualLines,
                              double meanConfidence,
                              double qualityScore,
                              boolean selected,
                              Integer pageSegmentationMode,
                              List<String> languages,
                              String preprocessing,
                              boolean cropped,
                              Integer cropLeft,
                              Integer cropTop,
                              Integer cropWidth,
                              Integer cropHeight) {
        this(
                id,
                page,
                rawText,
                pages,
                tokens,
                visualLines,
                meanConfidence,
                qualityScore,
                selected,
                pageSegmentationMode,
                languages,
                preprocessing,
                cropped,
                cropLeft,
                cropTop,
                cropWidth,
                cropHeight,
                null,
                null,
                null,
                List.of(),
                false
        );
    }

    public OcrAttemptEvidence(String id,
                              int page,
                              String rawText,
                              List<PageEvidence> pages,
                              List<TextToken> tokens,
                              List<VisualLine> visualLines,
                              double meanConfidence,
                              double qualityScore,
                              boolean selected) {
        this(
                id,
                page,
                rawText,
                pages,
                tokens,
                visualLines,
                meanConfidence,
                qualityScore,
                selected,
                null,
                List.of(),
                "UNKNOWN",
                false,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                List.of(),
                false
        );
    }
}
