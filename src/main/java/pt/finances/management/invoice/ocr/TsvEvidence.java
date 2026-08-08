package pt.finances.management.invoice.ocr;

import pt.finances.management.invoice.model.PageEvidence;
import pt.finances.management.invoice.model.TextToken;
import pt.finances.management.invoice.model.VisualLine;

import java.util.List;

public record TsvEvidence(
        List<PageEvidence> pages,
        List<TextToken> tokens,
        List<VisualLine> visualLines
) {
    public TsvEvidence {
        pages = pages == null ? List.of() : List.copyOf(pages);
        tokens = tokens == null ? List.of() : List.copyOf(tokens);
        visualLines = visualLines == null ? List.of() : List.copyOf(visualLines);
    }
}
