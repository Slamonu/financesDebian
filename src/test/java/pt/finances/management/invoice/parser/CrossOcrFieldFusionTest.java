package pt.finances.management.invoice.parser;

import org.junit.jupiter.api.Test;
import pt.finances.management.invoice.model.CandidateValue;
import pt.finances.management.invoice.model.EvidenceSource;
import pt.finances.management.invoice.model.ExtractionMetadata;
import pt.finances.management.invoice.model.InvoiceExtractionResult;
import pt.finances.management.invoice.ocr.OcrAttemptEvidence;
import pt.finances.management.invoice.ocr.RegionPurpose;

import java.util.Comparator;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.from;
import static org.assertj.core.api.Assertions.tuple;

class CrossOcrFieldFusionTest {

    private static final String RECEIPT_TEXT = """
            FATURA RECIBO
            Data de emissao 26/07/2026
            TOTAL EUROS 39,01
            CARTAO BANCARIO 39,01
            """;

    private final InvoiceExtractionParser parser = new InvoiceExtractionParser();

    @Test
    void validNifFromAlternativeOcrAttemptOutranksMalformedSelectedAttempt() {
        InvoiceExtractionResult result = parseMalformedSelectedNifWithValidAlternative();

        assertThat(result.fiscal().issuerNif()).isEqualTo("502464046");
    }

    @Test
    void malformedSelectedNifRemainsCandidateFlaggedWithInvalidLength() {
        InvoiceExtractionResult result = parseMalformedSelectedNifWithValidAlternative();

        assertThat(candidates(result, "/fiscal/issuerNif"))
                .filteredOn(candidate -> candidate.reasons().contains("INVALID_NIF_LENGTH"))
                .extracting(CandidateValue::value)
                .contains("50294034");
    }

    @Test
    void validAlternativeNifCandidateKeepsAttemptProvenanceAndValidationReasons() {
        InvoiceExtractionResult result = parseMalformedSelectedNifWithValidAlternative();

        assertThat(candidates(result, "/fiscal/issuerNif"))
                .filteredOn(candidate -> candidate.reasons().containsAll(List.of("VALID_NIF_FORMAT", "VALID_NIF_CHECKSUM")))
                .extracting(CandidateValue::value, CandidateValue::sourceAttemptId)
                .contains(tuple("502464046", "ocr-alt-nif"));
    }

    @Test
    void duplicateOcrAttemptsKeepAgreedGrossTotal() {
        InvoiceExtractionResult fused = parser.parse(input(RECEIPT_TEXT, attempt("ocr-agree-total", RECEIPT_TEXT, 0.83, 0.81)));

        assertThat(fused.amounts().grossTotal().toString()).isEqualTo("39.01");
    }

    @Test
    void duplicateOcrAttemptsDoNotReceiveIndependentCorroborationBonus() {
        InvoiceExtractionResult singleSource = parser.parse(input(RECEIPT_TEXT));
        InvoiceExtractionResult fused = parser.parse(input(RECEIPT_TEXT, attempt("ocr-agree-total", RECEIPT_TEXT, 0.83, 0.81)));

        CandidateValue singleCandidate = bestCandidate(singleSource, "/amounts/grossTotal", "39.01");
        CandidateValue fusedCandidate = bestCandidate(fused, "/amounts/grossTotal", "39.01");

        assertThat(fusedCandidate.confidence()).isLessThanOrEqualTo(singleCandidate.confidence() + 0.02);
    }

    @Test
    void duplicateOcrAttemptsAreReportedAsVariantAgreementNotIndependentAgreement() {
        InvoiceExtractionResult fused = parser.parse(input(RECEIPT_TEXT, attempt("ocr-agree-total", RECEIPT_TEXT, 0.83, 0.81)));

        assertThat(bestCandidate(fused, "/amounts/grossTotal", "39.01").reasons())
                .contains("OCR_VARIANTS_AGREE")
                .doesNotContain("INDEPENDENT_EVIDENCE_AGREEMENT", "INDEPENDENT_SOURCE_AGREEMENT");
    }

    @Test
    void nativeTextAndOcrAgreementCountsAsIndependentCorroboration() {
        InvoiceExtractionResult nativeOnly = parser.parse(input(EvidenceSource.NATIVE_PDF_TEXT, RECEIPT_TEXT));
        InvoiceExtractionResult corroborated = parseNativeTextCorroboratedByOcr();

        CandidateValue nativeCandidate = bestCandidate(nativeOnly, "/amounts/grossTotal", "39.01");
        CandidateValue corroboratedCandidate = bestCandidate(corroborated, "/amounts/grossTotal", "39.01");

        assertThat(corroboratedCandidate.confidence()).isGreaterThan(nativeCandidate.confidence());
    }

    @Test
    void nativeTextAndOcrAgreementIsReportedAsIndependentSourceAgreement() {
        InvoiceExtractionResult corroborated = parseNativeTextCorroboratedByOcr();

        assertThat(bestCandidate(corroborated, "/amounts/grossTotal", "39.01").reasons())
                .contains("INDEPENDENT_SOURCE_AGREEMENT");
    }

    @Test
    void grossTotalDisagreementKeepsSelectedGrossTotal() {
        InvoiceExtractionResult result = parseGrossTotalDisagreement();

        assertThat(result.amounts().grossTotal().toString()).isEqualTo("39.01");
    }

    @Test
    void grossTotalDisagreementPreservesBothCandidates() {
        InvoiceExtractionResult result = parseGrossTotalDisagreement();

        assertThat(candidates(result, "/amounts/grossTotal"))
                .extracting(CandidateValue::normalizedValue)
                .contains("39.01", "38.01");
    }

    @Test
    void grossTotalDisagreementIsRecordedAsOcrEvidenceConflictNotSourceConflict() {
        InvoiceExtractionResult result = parseGrossTotalDisagreement();

        assertThat(bestCandidate(result, "/amounts/grossTotal", "39.01").reasons())
                .contains("OCR_EVIDENCE_CONFLICT")
                .doesNotContain("SOURCE_CONFLICT");
    }

    @Test
    void targetedRegionConflictKeepsSelectedGrossTotal() {
        InvoiceExtractionResult result = parseTargetedRegionConflict();

        assertThat(result.amounts().grossTotal()).isEqualByComparingTo("39.01");
    }

    @Test
    void targetedRegionConflictIsRecordedOnSelectedCandidate() {
        CandidateValue selected = bestCandidate(parseTargetedRegionConflict(), "/amounts/grossTotal", "39.01");

        assertThat(selected.reasons()).contains("OCR_EVIDENCE_CONFLICT");
    }

    @Test
    void targetedRegionCandidateKeepsItsAttemptProvenance() {
        CandidateValue targeted = bestCandidate(parseTargetedRegionConflict(), "/amounts/grossTotal", "38.01");

        assertThat(targeted.sourceAttemptId()).isEqualTo("roi-p01-0001");
    }

    @Test
    void targetedRegionCandidateBelongsToItsRegionEvidenceFamily() {
        CandidateValue targeted = bestCandidate(parseTargetedRegionConflict(), "/amounts/grossTotal", "38.01");

        assertThat(targeted.evidenceFamilyKey()).contains("region=roi-row-0003-total");
    }

    @Test
    void targetedRegionCandidateCountsSelectedEvidenceAsOneConflictingFamily() {
        CandidateValue targeted = bestCandidate(parseTargetedRegionConflict(), "/amounts/grossTotal", "38.01");

        assertThat(targeted.conflictingEvidenceFamilyCount()).isEqualTo(1);
    }

    @Test
    void identicalPreprocessingVariantsShareOneOcrEvidenceFamily() {
        CandidateValue candidate = bestCandidate(parseIdenticalPreprocessingVariants(), "/amounts/grossTotal", "39.01");

        assertThat(candidate)
                .returns(3, from(CandidateValue::rawCandidateCount))
                .returns(1, from(CandidateValue::evidenceFamilyCount))
                .returns(1, from(CandidateValue::sourceFamilyCount));
    }

    @Test
    void identicalPreprocessingVariantsAreReportedAsVariantAgreementNotIndependentAgreement() {
        CandidateValue candidate = bestCandidate(parseIdenticalPreprocessingVariants(), "/amounts/grossTotal", "39.01");

        assertThat(candidate.reasons())
                .contains("OCR_VARIANTS_AGREE")
                .doesNotContain("INDEPENDENT_EVIDENCE_AGREEMENT", "INDEPENDENT_SOURCE_AGREEMENT");
    }

    @Test
    void differentPsmsAgreeAsSeparateOcrStrategyFamilies() {
        CandidateValue candidate = bestCandidate(parseDifferentPsms(), "/amounts/grossTotal", "39.01");

        assertThat(candidate)
                .returns(2, from(CandidateValue::rawCandidateCount))
                .returns(2, from(CandidateValue::evidenceFamilyCount))
                .returns(1, from(CandidateValue::sourceFamilyCount));
    }

    @Test
    void differentPsmsAreReportedAsIndependentEvidenceButNotIndependentSourceAgreement() {
        CandidateValue candidate = bestCandidate(parseDifferentPsms(), "/amounts/grossTotal", "39.01");

        assertThat(candidate.reasons())
                .contains("INDEPENDENT_EVIDENCE_AGREEMENT")
                .doesNotContain("INDEPENDENT_SOURCE_AGREEMENT");
    }

    @Test
    void selectedPrimaryAttemptIsNotParsedTwice() {
        InvoiceExtractionResult result = parseSelectedPrimaryAttemptOnly();

        assertThat(candidates(result, "/amounts/grossTotal")).hasSize(1);
    }

    @Test
    void selectedPrimaryAttemptKeepsItsProvenance() {
        CandidateValue candidate = bestCandidate(parseSelectedPrimaryAttemptOnly(), "/amounts/grossTotal", "39.01");

        assertThat(candidate.sourceAttemptId()).isEqualTo("ocr-p01-0001");
    }

    @Test
    void selectedPrimaryAttemptCountsAsOneRawCandidateInOneEvidenceFamily() {
        CandidateValue candidate = bestCandidate(parseSelectedPrimaryAttemptOnly(), "/amounts/grossTotal", "39.01");

        assertThat(candidate)
                .returns(1, from(CandidateValue::rawCandidateCount))
                .returns(1, from(CandidateValue::evidenceFamilyCount));
    }

    @Test
    void selectedPrimaryAttemptDoesNotCorroborateItself() {
        CandidateValue candidate = bestCandidate(parseSelectedPrimaryAttemptOnly(), "/amounts/grossTotal", "39.01");

        assertThat(candidate.reasons()).doesNotContain("OCR_VARIANTS_AGREE", "INDEPENDENT_EVIDENCE_AGREEMENT");
    }

    @Test
    void correlatedOcrMajorityKeepsSelectedIssueDate() {
        InvoiceExtractionResult result = parseCorrelatedMajorityAgainstIndependentConflict();

        assertThat(result.document().issueDate()).isEqualTo("2026-07-26");
    }

    @Test
    void correlatedOcrMajorityDoesNotOutvoteIndependentOcrConflictByCount() {
        CandidateValue selected = bestCandidate(parseCorrelatedMajorityAgainstIndependentConflict(), "/document/issueDate", "2026-07-26");

        assertThat(selected)
                .returns(3, from(CandidateValue::rawCandidateCount))
                .returns(1, from(CandidateValue::evidenceFamilyCount))
                .returns(1, from(CandidateValue::conflictingEvidenceFamilyCount));
    }

    @Test
    void correlatedOcrMajorityRecordsOcrEvidenceConflictNotSourceConflict() {
        CandidateValue selected = bestCandidate(parseCorrelatedMajorityAgainstIndependentConflict(), "/document/issueDate", "2026-07-26");

        assertThat(selected.reasons())
                .contains("OCR_EVIDENCE_CONFLICT")
                .doesNotContain("SOURCE_CONFLICT");
    }

    @Test
    void independentOcrConflictFormsOneEvidenceFamily() {
        CandidateValue conflict = bestCandidate(parseCorrelatedMajorityAgainstIndependentConflict(), "/document/issueDate", "2007-06-20");

        assertThat(conflict.evidenceFamilyCount()).isEqualTo(1);
    }

    @Test
    void repeatedInvalidNifDoesNotBecomeTrustworthy() {
        InvoiceExtractionResult result = parseRepeatedInvalidNif();

        assertThat(result.fiscal().issuerNif()).isNull();
    }

    @Test
    void repeatedInvalidNifVariantsShareOneEvidenceFamily() {
        CandidateValue candidate = bestCandidate(parseRepeatedInvalidNif(), "/fiscal/issuerNif", "50294034");

        assertThat(candidate)
                .returns(3, from(CandidateValue::rawCandidateCount))
                .returns(1, from(CandidateValue::evidenceFamilyCount));
    }

    @Test
    void repeatedInvalidNifStaysFlaggedWithoutIndependentAgreement() {
        CandidateValue candidate = bestCandidate(parseRepeatedInvalidNif(), "/fiscal/issuerNif", "50294034");

        assertThat(candidate.reasons())
                .contains("INVALID_NIF_LENGTH")
                .doesNotContain("INDEPENDENT_EVIDENCE_AGREEMENT");
    }

    private InvoiceExtractionResult parseMalformedSelectedNifWithValidAlternative() {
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

        return parser.parse(input(selectedText, attempt("ocr-alt-nif", alternateText, 0.82, 0.78)));
    }

    private InvoiceExtractionResult parseNativeTextCorroboratedByOcr() {
        return parser.parse(input(
                EvidenceSource.NATIVE_PDF_TEXT,
                RECEIPT_TEXT,
                attempt("ocr-agree-total", RECEIPT_TEXT, 0.83, 0.81)
        ));
    }

    private InvoiceExtractionResult parseGrossTotalDisagreement() {
        String alternateText = """
                FATURA RECIBO
                Data de emissao 26/07/2026
                TOTAL EUROS 38,01
                CARTAO BANCARIO 39,01
                """;

        return parser.parse(input(RECEIPT_TEXT, attempt("ocr-disagree-total", alternateText, 6, "ORIGINAL")));
    }

    private InvoiceExtractionResult parseTargetedRegionConflict() {
        String targetedText = "TOTAL EUROS 38,01";

        return parser.parse(input(
                RECEIPT_TEXT,
                selectedAttempt("ocr-p01-0001", RECEIPT_TEXT, 4, "ORIGINAL"),
                targetedAttempt("roi-p01-0001", targetedText, RegionPurpose.TOTAL_ROW, List.of("row-0003"))
        ));
    }

    private InvoiceExtractionResult parseIdenticalPreprocessingVariants() {
        return parser.parse(input(
                RECEIPT_TEXT,
                selectedAttempt("ocr-p01-0001", RECEIPT_TEXT, 4, "ORIGINAL"),
                attempt("ocr-p01-0002", RECEIPT_TEXT, 4, "GRAYSCALE"),
                attempt("ocr-p01-0003", RECEIPT_TEXT, 4, "HIGH_CONTRAST")
        ));
    }

    private InvoiceExtractionResult parseDifferentPsms() {
        return parser.parse(input(
                RECEIPT_TEXT,
                selectedAttempt("ocr-p01-0001", RECEIPT_TEXT, 4, "ORIGINAL"),
                attempt("ocr-p01-0002", RECEIPT_TEXT, 6, "ORIGINAL")
        ));
    }

    private InvoiceExtractionResult parseSelectedPrimaryAttemptOnly() {
        return parser.parse(input(
                RECEIPT_TEXT,
                selectedAttempt("ocr-p01-0001", RECEIPT_TEXT, 4, "ORIGINAL")
        ));
    }

    private InvoiceExtractionResult parseCorrelatedMajorityAgainstIndependentConflict() {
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

        return parser.parse(input(
                psm4Text,
                selectedAttempt("ocr-p01-0001", psm4Text, 4, "ORIGINAL"),
                attempt("ocr-p01-0002", psm4Text, 4, "GRAYSCALE"),
                attempt("ocr-p01-0003", psm4Text, 4, "HIGH_CONTRAST"),
                attempt("ocr-p01-0004", psm6Text, 6, "ORIGINAL")
        ));
    }

    private InvoiceExtractionResult parseRepeatedInvalidNif() {
        String text = """
                A.J. GENDEIRO S.A.
                NIF: 50294034
                FATURA RECIBO
                TOTAL EUROS 39,01
                """;

        return parser.parse(input(
                text,
                selectedAttempt("ocr-p01-0001", text, 4, "ORIGINAL"),
                attempt("ocr-p01-0002", text, 4, "GRAYSCALE"),
                attempt("ocr-p01-0003", text, 4, "HIGH_CONTRAST")
        ));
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
                .max(Comparator.comparingDouble(CandidateValue::confidence))
                .orElseThrow();
    }
}
