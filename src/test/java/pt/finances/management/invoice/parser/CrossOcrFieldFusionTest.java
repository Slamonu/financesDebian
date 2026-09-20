package pt.finances.management.invoice.parser;

import org.junit.jupiter.api.Test;
import pt.finances.management.invoice.model.CandidateValue;
import pt.finances.management.invoice.model.EvidenceSource;
import pt.finances.management.invoice.model.ExtractionMetadata;
import pt.finances.management.invoice.model.InvoiceExtractionResult;
import pt.finances.management.invoice.ocr.OcrAttemptEvidence;
import pt.finances.management.invoice.ocr.RegionPurpose;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class CrossOcrFieldFusionTest {

    private final InvoiceExtractionParser parser = new InvoiceExtractionParser();

    @Test
    void validNifFromAlternativeOcrAttemptOutranksMalformedSelectedAttempt() {
        String selectedText = """
                A.J. GENDEIRO S.A.
                CAF. SUCIBL: 8. 000,00 FUKOS NIF: 50294034
                FRIURA RECIBO
                TOTAL EUROS 39,01
                Rete: 2026-07-26 Hora: 10:36:08
                """;
        String alternateText = """
                A.J. GENDEIRO S.A.
                CAF. SUCIBL: 8. 000,00 FUKOS NUP 502464046
                FATURA RECIBO
                TOTAL EUROS 39,01
                Rete: 2026-07-26 Hora: 10:36:08
                """;

        InvoiceExtractionResult result = parser.parse(input(selectedText, attempt("ocr-alt-nif", alternateText, 0.82, 0.78)));

        assertThat(result.fiscal().issuerNif()).isEqualTo("502464046");
        assertThat(candidates(result, "/fiscal/issuerNif"))
                .anySatisfy(candidate -> {
                    assertThat(candidate.value()).isEqualTo("50294034");
                    assertThat(candidate.reasons()).contains("INVALID_NIF_LENGTH");
                })
                .anySatisfy(candidate -> {
                    assertThat(candidate.value()).isEqualTo("502464046");
                    assertThat(candidate.sourceAttemptId()).isEqualTo("ocr-alt-nif");
                    assertThat(candidate.reasons()).contains("VALID_NIF_FORMAT", "VALID_NIF_CHECKSUM");
                });
    }

    @Test
    void duplicateOcrAttemptsDoNotReceiveIndependentCorroborationBonus() {
        String text = """
                FATURA RECIBO
                Data de emissao 26/07/2026
                TOTAL EUROS 39,01
                CARTAO BANCARIO 39,01
                """;

        InvoiceExtractionResult singleSource = parser.parse(input(text));
        InvoiceExtractionResult fused = parser.parse(input(text, attempt("ocr-agree-total", text, 0.83, 0.81)));

        CandidateValue singleCandidate = bestCandidate(singleSource, "/amounts/grossTotal", "39.01");
        CandidateValue fusedCandidate = bestCandidate(fused, "/amounts/grossTotal", "39.01");

        assertThat(fused.amounts().grossTotal().toString()).isEqualTo("39.01");
        assertThat(fusedCandidate.confidence()).isLessThanOrEqualTo(singleCandidate.confidence() + 0.02);
        assertThat(fusedCandidate.reasons()).contains("OCR_VARIANTS_AGREE");
        assertThat(fusedCandidate.reasons())
                .doesNotContain("INDEPENDENT_EVIDENCE_AGREEMENT", "INDEPENDENT_SOURCE_AGREEMENT");
    }

    @Test
    void nativeTextAndOcrAgreementCountsAsIndependentCorroboration() {
        String text = """
                FATURA RECIBO
                Data de emissao 26/07/2026
                TOTAL EUROS 39,01
                CARTAO BANCARIO 39,01
                """;

        InvoiceExtractionResult nativeOnly = parser.parse(input(EvidenceSource.NATIVE_PDF_TEXT, text));
        InvoiceExtractionResult corroborated = parser.parse(input(
                EvidenceSource.NATIVE_PDF_TEXT,
                text,
                attempt("ocr-agree-total", text, 0.83, 0.81)
        ));

        CandidateValue nativeCandidate = bestCandidate(nativeOnly, "/amounts/grossTotal", "39.01");
        CandidateValue corroboratedCandidate = bestCandidate(corroborated, "/amounts/grossTotal", "39.01");

        assertThat(corroboratedCandidate.confidence()).isGreaterThan(nativeCandidate.confidence());
        assertThat(corroboratedCandidate.reasons()).contains("INDEPENDENT_SOURCE_AGREEMENT");
    }

    @Test
    void grossTotalDisagreementPreservesCandidatesAndRecordsConflict() {
        String selectedText = """
                FATURA RECIBO
                Data de emissao 26/07/2026
                TOTAL EUROS 39,01
                CARTAO BANCARIO 39,01
                """;
        String alternateText = """
                FATURA RECIBO
                Data de emissao 26/07/2026
                TOTAL EUROS 38,01
                CARTAO BANCARIO 39,01
                """;

        InvoiceExtractionResult result = parser.parse(input(selectedText, attempt("ocr-disagree-total", alternateText, 6, "ORIGINAL")));

        assertThat(result.amounts().grossTotal().toString()).isEqualTo("39.01");
        assertThat(candidates(result, "/amounts/grossTotal"))
                .anySatisfy(candidate -> assertThat(candidate.normalizedValue()).isEqualTo("39.01"))
                .anySatisfy(candidate -> assertThat(candidate.normalizedValue()).isEqualTo("38.01"));
        assertThat(bestCandidate(result, "/amounts/grossTotal", "39.01").reasons())
                .contains("OCR_EVIDENCE_CONFLICT")
                .doesNotContain("SOURCE_CONFLICT");
    }

    @Test
    void targetedRegionConflictPreservesBothCandidatesAndProvenance() {
        String selectedText = """
                FATURA RECIBO
                Data de emissao 26/07/2026
                TOTAL EUROS 39,01
                CARTAO BANCARIO 39,01
                """;
        String targetedText = "TOTAL EUROS 38,01";

        InvoiceExtractionResult result = parser.parse(input(
                selectedText,
                selectedAttempt("ocr-p01-0001", selectedText, 4, "ORIGINAL"),
                targetedAttempt("roi-p01-0001", targetedText, RegionPurpose.TOTAL_ROW, List.of("row-0003"))
        ));

        CandidateValue selected = bestCandidate(result, "/amounts/grossTotal", "39.01");
        CandidateValue targeted = bestCandidate(result, "/amounts/grossTotal", "38.01");

        assertThat(result.amounts().grossTotal()).isEqualByComparingTo("39.01");
        assertThat(selected.reasons()).contains("OCR_EVIDENCE_CONFLICT");
        assertThat(targeted.sourceAttemptId()).isEqualTo("roi-p01-0001");
        assertThat(targeted.evidenceFamilyKey()).contains("region=roi-row-0003-total");
        assertThat(targeted.conflictingEvidenceFamilyCount()).isEqualTo(1);
    }

    @Test
    void identicalPreprocessingVariantsShareOneOcrEvidenceFamily() {
        String text = """
                FATURA RECIBO
                Data de emissao 26/07/2026
                TOTAL EUROS 39,01
                CARTAO BANCARIO 39,01
                """;

        InvoiceExtractionResult result = parser.parse(input(
                text,
                selectedAttempt("ocr-p01-0001", text, 4, "ORIGINAL"),
                attempt("ocr-p01-0002", text, 4, "GRAYSCALE"),
                attempt("ocr-p01-0003", text, 4, "HIGH_CONTRAST")
        ));

        CandidateValue candidate = bestCandidate(result, "/amounts/grossTotal", "39.01");

        assertThat(candidate.rawCandidateCount()).isEqualTo(3);
        assertThat(candidate.evidenceFamilyCount()).isEqualTo(1);
        assertThat(candidate.sourceFamilyCount()).isEqualTo(1);
        assertThat(candidate.reasons()).contains("OCR_VARIANTS_AGREE");
        assertThat(candidate.reasons())
                .doesNotContain("INDEPENDENT_EVIDENCE_AGREEMENT", "INDEPENDENT_SOURCE_AGREEMENT");
    }

    @Test
    void differentPsmsAgreeAsSeparateOcrStrategyFamilies() {
        String text = """
                FATURA RECIBO
                Data de emissao 26/07/2026
                TOTAL EUROS 39,01
                CARTAO BANCARIO 39,01
                """;

        InvoiceExtractionResult result = parser.parse(input(
                text,
                selectedAttempt("ocr-p01-0001", text, 4, "ORIGINAL"),
                attempt("ocr-p01-0002", text, 6, "ORIGINAL")
        ));

        CandidateValue candidate = bestCandidate(result, "/amounts/grossTotal", "39.01");

        assertThat(candidate.rawCandidateCount()).isEqualTo(2);
        assertThat(candidate.evidenceFamilyCount()).isEqualTo(2);
        assertThat(candidate.sourceFamilyCount()).isEqualTo(1);
        assertThat(candidate.reasons()).contains("INDEPENDENT_EVIDENCE_AGREEMENT");
        assertThat(candidate.reasons()).doesNotContain("INDEPENDENT_SOURCE_AGREEMENT");
    }

    @Test
    void selectedPrimaryAttemptKeepsItsProvenanceWithoutBeingParsedTwice() {
        String text = """
                FATURA RECIBO
                Data de emissao 26/07/2026
                TOTAL EUROS 39,01
                CARTAO BANCARIO 39,01
                """;

        InvoiceExtractionResult result = parser.parse(input(
                text,
                selectedAttempt("ocr-p01-0001", text, 4, "ORIGINAL")
        ));

        CandidateValue candidate = bestCandidate(result, "/amounts/grossTotal", "39.01");

        assertThat(candidates(result, "/amounts/grossTotal")).hasSize(1);
        assertThat(candidate.sourceAttemptId()).isEqualTo("ocr-p01-0001");
        assertThat(candidate.rawCandidateCount()).isEqualTo(1);
        assertThat(candidate.evidenceFamilyCount()).isEqualTo(1);
        assertThat(candidate.reasons()).doesNotContain("OCR_VARIANTS_AGREE", "INDEPENDENT_EVIDENCE_AGREEMENT");
    }

    @Test
    void correlatedOcrMajorityDoesNotOutvoteIndependentOcrConflictByCount() {
        String psm4Text = """
                FATURA RECIBO
                Data de emissao 26/07/2026
                TOTAL EUROS 39,01
                """;
        String psm6Text = """
                FATURA RECIBO
                Rete: 20/06/2007
                TOTAL EUROS 39,01
                """;

        InvoiceExtractionResult result = parser.parse(input(
                psm4Text,
                selectedAttempt("ocr-p01-0001", psm4Text, 4, "ORIGINAL"),
                attempt("ocr-p01-0002", psm4Text, 4, "GRAYSCALE"),
                attempt("ocr-p01-0003", psm4Text, 4, "HIGH_CONTRAST"),
                attempt("ocr-p01-0004", psm6Text, 6, "ORIGINAL")
        ));

        CandidateValue selected = bestCandidate(result, "/document/issueDate", "2026-07-26");
        CandidateValue conflict = bestCandidate(result, "/document/issueDate", "2007-06-20");

        assertThat(result.document().issueDate()).isEqualTo("2026-07-26");
        assertThat(selected.rawCandidateCount()).isEqualTo(3);
        assertThat(selected.evidenceFamilyCount()).isEqualTo(1);
        assertThat(selected.conflictingEvidenceFamilyCount()).isEqualTo(1);
        assertThat(selected.reasons()).contains("OCR_EVIDENCE_CONFLICT");
        assertThat(selected.reasons()).doesNotContain("SOURCE_CONFLICT");
        assertThat(conflict.evidenceFamilyCount()).isEqualTo(1);
    }

    @Test
    void repeatedInvalidNifDoesNotBecomeTrustworthy() {
        String text = """
                A.J. GENDEIRO S.A.
                NIF: 50294034
                FATURA RECIBO
                TOTAL EUROS 39,01
                """;

        InvoiceExtractionResult result = parser.parse(input(
                text,
                selectedAttempt("ocr-p01-0001", text, 4, "ORIGINAL"),
                attempt("ocr-p01-0002", text, 4, "GRAYSCALE"),
                attempt("ocr-p01-0003", text, 4, "HIGH_CONTRAST")
        ));

        CandidateValue candidate = bestCandidate(result, "/fiscal/issuerNif", "50294034");

        assertThat(result.fiscal().issuerNif()).isNull();
        assertThat(candidate.rawCandidateCount()).isEqualTo(3);
        assertThat(candidate.evidenceFamilyCount()).isEqualTo(1);
        assertThat(candidate.reasons()).contains("INVALID_NIF_LENGTH");
        assertThat(candidate.reasons()).doesNotContain("INDEPENDENT_EVIDENCE_AGREEMENT");
    }

    private ExtractionInput input(String selectedText, OcrAttemptEvidence... attempts) {
        return input(EvidenceSource.OCR, selectedText, attempts);
    }

    private ExtractionInput input(EvidenceSource primarySource, String selectedText, OcrAttemptEvidence... attempts) {
        return new ExtractionInput(
                selectedText,
                primarySource,
                List.of(),
                List.of(),
                List.of(),
                "pt-PT",
                new ExtractionMetadata("test", "text/plain", "por+eng", "por+eng", Map.of(), List.of("TEST_TEXT"), List.of()),
                List.of(attempts),
                List.of()
        );
    }

    private OcrAttemptEvidence attempt(String id, String text, double meanConfidence, double qualityScore) {
        return new OcrAttemptEvidence(id, 1, text, List.of(), List.of(), List.of(), meanConfidence, qualityScore, false);
    }

    private OcrAttemptEvidence attempt(String id, String text, int psm, String preprocessing) {
        return attempt(id, text, psm, preprocessing, false);
    }

    private OcrAttemptEvidence selectedAttempt(String id, String text, int psm, String preprocessing) {
        return attempt(id, text, psm, preprocessing, true);
    }

    private OcrAttemptEvidence targetedAttempt(String id,
                                               String text,
                                               RegionPurpose purpose,
                                               List<String> regionEvidenceIds) {
        return new OcrAttemptEvidence(
                id,
                1,
                text,
                List.of(),
                List.of(),
                List.of(),
                0.88,
                0.84,
                false,
                7,
                List.of("por"),
                "HIGH_CONTRAST",
                true,
                10,
                20,
                120,
                30,
                "roi-%s-total".formatted(regionEvidenceIds.getFirst()),
                purpose,
                "total",
                regionEvidenceIds,
                false
        );
    }

    private OcrAttemptEvidence attempt(String id, String text, int psm, String preprocessing, boolean selected) {
        return new OcrAttemptEvidence(
                id,
                1,
                text,
                List.of(),
                List.of(),
                List.of(),
                0.83,
                0.81,
                selected,
                psm,
                List.of("por", "eng"),
                preprocessing,
                false,
                null,
                null,
                null,
                null
        );
    }

    private List<CandidateValue> candidates(InvoiceExtractionResult result, String fieldPath) {
        return result.evidence().candidates()
                .stream()
                .filter(candidate -> fieldPath.equals(candidate.fieldPath()))
                .toList();
    }

    private CandidateValue bestCandidate(InvoiceExtractionResult result, String fieldPath, String normalizedValue) {
        return candidates(result, fieldPath)
                .stream()
                .filter(candidate -> normalizedValue.equals(candidate.normalizedValue()))
                .max(java.util.Comparator.comparingDouble(CandidateValue::confidence))
                .orElseThrow();
    }
}
