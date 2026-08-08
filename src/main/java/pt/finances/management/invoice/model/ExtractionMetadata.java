package pt.finances.management.invoice.model;

import pt.finances.management.invoice.ocr.OcrDiagnostics;

import java.util.List;
import java.util.Map;

public record ExtractionMetadata(
        String parserVersion,
        String sourceType,
        String requestedOcrLanguages,
        String effectiveOcrLanguages,
        Map<String, String> toolVersions,
        List<String> sources,
        List<String> diagnostics,
        OcrDiagnostics ocr
) {
    public ExtractionMetadata {
        toolVersions = toolVersions == null ? Map.of() : Map.copyOf(toolVersions);
        sources = sources == null ? List.of() : List.copyOf(sources);
        diagnostics = diagnostics == null ? List.of() : List.copyOf(diagnostics);
    }

    public ExtractionMetadata(String parserVersion,
                              String sourceType,
                              String requestedOcrLanguages,
                              String effectiveOcrLanguages,
                              Map<String, String> toolVersions,
                              List<String> sources,
                              List<String> diagnostics) {
        this(parserVersion, sourceType, requestedOcrLanguages, effectiveOcrLanguages, toolVersions, sources, diagnostics, null);
    }
}
