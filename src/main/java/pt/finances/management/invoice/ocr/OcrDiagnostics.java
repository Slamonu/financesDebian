package pt.finances.management.invoice.ocr;

import java.util.List;
import java.util.Set;

public record OcrDiagnostics(
        List<String> selectedAttempts,
        List<OcrAttemptSummary> attempts,
        Integer pdfDpi,
        List<String> requestedLanguageCandidates,
        List<String> effectiveLanguageCandidates,
        Set<String> installedLanguages
) {
    public OcrDiagnostics {
        selectedAttempts = selectedAttempts == null ? List.of() : List.copyOf(selectedAttempts);
        attempts = attempts == null ? List.of() : List.copyOf(attempts);
        requestedLanguageCandidates = requestedLanguageCandidates == null ? List.of() : List.copyOf(requestedLanguageCandidates);
        effectiveLanguageCandidates = effectiveLanguageCandidates == null ? List.of() : List.copyOf(effectiveLanguageCandidates);
        installedLanguages = installedLanguages == null ? Set.of() : Set.copyOf(installedLanguages);
    }
}
