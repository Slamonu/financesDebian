package pt.finances.management.invoice.model;

import java.util.List;

public record DocumentEvidence(
        String rawText,
        String normalizedText,
        List<PageEvidence> pages,
        List<TextToken> tokens,
        List<VisualLine> visualLines,
        List<ReconstructedRow> rows,
        List<RowClassification> rowClassifications,
        List<FieldEvidence> fields,
        List<CandidateValue> candidates
) {
    public DocumentEvidence {
        pages = pages == null ? List.of() : List.copyOf(pages);
        tokens = tokens == null ? List.of() : List.copyOf(tokens);
        visualLines = visualLines == null ? List.of() : List.copyOf(visualLines);
        rows = rows == null ? List.of() : List.copyOf(rows);
        rowClassifications = rowClassifications == null ? List.of() : List.copyOf(rowClassifications);
        fields = fields == null ? List.of() : List.copyOf(fields);
        candidates = candidates == null ? List.of() : List.copyOf(candidates);
    }
}
