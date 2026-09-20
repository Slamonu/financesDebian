package pt.finances.management.invoice.parser;

import pt.finances.management.invoice.model.EvidenceSource;
import pt.finances.management.invoice.model.ReconstructedRow;
import pt.finances.management.invoice.model.RowClassification;
import pt.finances.management.invoice.model.TextToken;
import pt.finances.management.invoice.ocr.OcrAttemptEvidence;
import pt.finances.management.invoice.ocr.RegionPurpose;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

record FieldExtractionSource(
        String id,
        EvidenceSource source,
        String sourceAttemptId,
        boolean primary,
        String rawText,
        List<ReconstructedRow> rows,
        List<TextToken> tokens,
        Map<String, RowClassification> classifications,
        double meanConfidence,
        double qualityScore,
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
    FieldExtractionSource {
        rawText = rawText == null ? "" : rawText;
        rows = rows == null ? List.of() : List.copyOf(rows);
        tokens = tokens == null ? List.of() : List.copyOf(tokens);
        classifications = classifications == null ? Map.of() : Map.copyOf(classifications);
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

    static FieldExtractionSource primary(String rawText,
                                         EvidenceSource source,
                                         List<ReconstructedRow> rows,
                                         List<RowClassification> classifications) {
        return primary(rawText, source, rows, List.of(), classifications, null);
    }

    static FieldExtractionSource primary(String rawText,
                                         EvidenceSource source,
                                         List<ReconstructedRow> rows,
                                         List<TextToken> tokens,
                                         List<RowClassification> classifications,
                                         OcrAttemptEvidence selectedAttempt) {
        double mean = rows == null || rows.isEmpty()
                ? 1.0
                : rows.stream().mapToDouble(ReconstructedRow::sourceConfidence).average().orElse(1.0);
        double sourceMean = selectedAttempt == null ? mean : selectedAttempt.meanConfidence();
        double sourceQuality = selectedAttempt == null ? mean : selectedAttempt.qualityScore();
        return new FieldExtractionSource(
                "primary",
                source,
                selectedAttempt == null ? null : selectedAttempt.id(),
                true,
                rawText,
                rows,
                tokens,
                byRowId(classifications),
                sourceMean,
                sourceQuality,
                selectedAttempt == null ? null : selectedAttempt.pageSegmentationMode(),
                selectedAttempt == null ? List.of() : selectedAttempt.languages(),
                selectedAttempt == null ? null : selectedAttempt.preprocessing(),
                selectedAttempt != null && selectedAttempt.cropped(),
                selectedAttempt == null ? null : selectedAttempt.cropLeft(),
                selectedAttempt == null ? null : selectedAttempt.cropTop(),
                selectedAttempt == null ? null : selectedAttempt.cropWidth(),
                selectedAttempt == null ? null : selectedAttempt.cropHeight(),
                selectedAttempt == null ? null : selectedAttempt.regionId(),
                selectedAttempt == null ? null : selectedAttempt.regionPurpose(),
                selectedAttempt == null ? null : selectedAttempt.semanticColumn(),
                selectedAttempt == null ? List.of() : selectedAttempt.regionEvidenceIds(),
                selectedAttempt != null && selectedAttempt.numericOnly()
        );
    }

    static FieldExtractionSource fromAttempt(OcrAttemptEvidence attempt,
                                             List<ReconstructedRow> rows,
                                             List<RowClassification> classifications) {
        return new FieldExtractionSource(
                attempt.id(),
                EvidenceSource.OCR,
                attempt.id(),
                false,
                attempt.rawText(),
                rows,
                attempt.tokens(),
                byRowId(classifications),
                attempt.meanConfidence(),
                attempt.qualityScore(),
                attempt.pageSegmentationMode(),
                attempt.languages(),
                attempt.preprocessing(),
                attempt.cropped(),
                attempt.cropLeft(),
                attempt.cropTop(),
                attempt.cropWidth(),
                attempt.cropHeight(),
                attempt.regionId(),
                attempt.regionPurpose(),
                attempt.semanticColumn(),
                attempt.regionEvidenceIds(),
                attempt.numericOnly()
        );
    }

    static Map<String, RowClassification> byRowId(List<RowClassification> classifications) {
        if (classifications == null || classifications.isEmpty()) {
            return Map.of();
        }
        return classifications.stream()
                .collect(Collectors.toMap(RowClassification::rowId, Function.identity(), (left, right) -> left));
    }

    String sourceFamilyKey() {
        EvidenceSource safeSource = source == null ? EvidenceSource.DERIVED : source;
        return safeSource.name();
    }

    String evidenceFamilyKey(ReconstructedRow row) {
        EvidenceSource safeSource = source == null ? EvidenceSource.DERIVED : source;
        if (safeSource != EvidenceSource.OCR) {
            return safeSource.name();
        }
        int familyPage = row == null || row.page() <= 0 ? sourcePage() : row.page();
        return "OCR|page=%d|crop=%s|region=%s|psm=%s|lang=%s".formatted(
                familyPage,
                cropId(),
                regionId == null || regionId.isBlank() ? "full" : regionId,
                pageSegmentationMode == null ? "unknown" : pageSegmentationMode.toString(),
                languageKey()
        );
    }

    boolean targetedRegion() {
        return regionPurpose != null || regionId != null;
    }

    boolean supportsEvidenceId(String evidenceId) {
        return evidenceId != null && regionEvidenceIds.contains(evidenceId);
    }

    String normalizedTextFingerprint() {
        String normalized = TextNormalizer.normalize(rawText);
        normalized = normalized.replaceAll("\\s+", " ").strip();
        return "%d:%s".formatted(normalized.length(), Integer.toHexString(normalized.hashCode()));
    }

    private String cropId() {
        if (!cropped) {
            return "full";
        }
        return "%s,%s,%s,%s".formatted(
                cropLeft == null ? "?" : cropLeft,
                cropTop == null ? "?" : cropTop,
                cropWidth == null ? "?" : cropWidth,
                cropHeight == null ? "?" : cropHeight
        );
    }

    private String languageKey() {
        if (languages == null || languages.isEmpty()) {
            return "unknown";
        }
        return languages.stream()
                .map(language -> language == null ? "" : language.strip().toLowerCase(Locale.ROOT))
                .filter(language -> !language.isBlank())
                .sorted()
                .collect(Collectors.joining("+"));
    }

    private int sourcePage() {
        return rows == null || rows.isEmpty()
                ? 1
                : rows.stream()
                .mapToInt(ReconstructedRow::page)
                .filter(page -> page > 0)
                .findFirst()
                .orElse(1);
    }
}
