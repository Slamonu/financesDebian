package pt.finances.management.invoice.parser;

import pt.finances.management.invoice.model.EvidenceSource;
import pt.finances.management.invoice.model.ExtractionMetadata;
import pt.finances.management.invoice.model.ExtractionWarning;
import pt.finances.management.invoice.model.PageEvidence;
import pt.finances.management.invoice.model.TextToken;
import pt.finances.management.invoice.model.VisualLine;
import pt.finances.management.invoice.ocr.OcrAttemptEvidence;

import java.util.List;

public record ExtractionInput(
        String rawText,
        EvidenceSource primarySource,
        List<PageEvidence> pages,
        List<TextToken> tokens,
        List<VisualLine> visualLines,
        String documentLanguage,
        ExtractionMetadata extraction,
        List<OcrAttemptEvidence> ocrAttempts,
        List<ExtractionWarning> warnings
) {
    public ExtractionInput {
        pages = pages == null ? List.of() : List.copyOf(pages);
        tokens = tokens == null ? List.of() : List.copyOf(tokens);
        visualLines = visualLines == null ? List.of() : List.copyOf(visualLines);
        documentLanguage = documentLanguage == null || documentLanguage.isBlank() ? "pt-PT" : documentLanguage;
        ocrAttempts = ocrAttempts == null ? List.of() : List.copyOf(ocrAttempts);
        warnings = warnings == null ? List.of() : List.copyOf(warnings);
    }

    public ExtractionInput(String rawText,
                           EvidenceSource primarySource,
                           List<PageEvidence> pages,
                           List<TextToken> tokens,
                           List<VisualLine> visualLines,
                           String documentLanguage,
                           ExtractionMetadata extraction,
                           List<ExtractionWarning> warnings) {
        this(rawText, primarySource, pages, tokens, visualLines, documentLanguage, extraction, List.of(), warnings);
    }

    public ExtractionInput(String rawText,
                           EvidenceSource primarySource,
                           List<PageEvidence> pages,
                           List<TextToken> tokens,
                           List<VisualLine> visualLines,
                           ExtractionMetadata extraction,
                           List<ExtractionWarning> warnings) {
        this(rawText, primarySource, pages, tokens, visualLines, "pt-PT", extraction, List.of(), warnings);
    }
}
