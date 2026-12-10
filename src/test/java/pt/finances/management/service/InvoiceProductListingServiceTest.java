package pt.finances.management.service;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.http.MediaType;
import pt.finances.management.invoice.model.ExtractionMetadata;
import pt.finances.management.invoice.model.InvoiceExtractionResult;
import pt.finances.management.invoice.model.LegacyProduct;
import pt.finances.management.invoice.model.LineItem;
import pt.finances.management.invoice.model.RowClassification;
import pt.finances.management.invoice.model.TextToken;
import pt.finances.management.invoice.model.WarningCode;
import pt.finances.management.invoice.ocr.OcrAttemptSummary;
import pt.finances.management.invoice.ocr.OcrDiagnostics;
import pt.finances.management.invoice.ocr.RegionPurpose;
import pt.finances.management.invoice.process.ExternalProcessResult;
import pt.finances.management.invoice.process.ExternalProcessRunner;
import tools.jackson.databind.ObjectMapper;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.as;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.from;
import static org.assertj.core.api.Assertions.tuple;
import static org.assertj.core.api.InstanceOfAssertFactories.list;

class InvoiceProductListingServiceTest {

    private static final String VIA_VERDE_STATEMENT = """
            PAGAMENTOS DE SERVICOS VIA VERDE 2
            VALORES DETALHADOS
            Data Hora Descritivo op IVA Valor Desc
            Debito a 2025-08-14 no cartao n 4050679 1,80 2025-08-13 18:05 Alfena E/O - IC24/IC25 O/E P32 (23% 0,55 0,00
            2025-08-08 21:06 IC24/IC25 E/O- MAIA P30 23% 0,90 9,00 Debito a 2025-08-31 no cartao n 4050679 3,35
            2025-08-24 16:54 IC24/IC25 E/0 - Freixieiro PI (23% 1,55 0,00
            Total Servico 6,60
            Total Pago 6,60
            """;
    private static final String PORTUGUESE_AND_ENGLISH_INSTALLED = """
            List of available languages (3):
            eng
            por
            osd
            """;
    private static final String ONLY_ENGLISH_INSTALLED = """
            List of available languages (2):
            eng
            osd
            """;

    private final InvoiceProductListingService service = new InvoiceProductListingService(
            "tesseract",
            "por",
            "pdftotext",
            "pdftoppm",
            3,
            300,
            "4,6",
            "ORIGINAL,GRAYSCALE,HIGH_CONTRAST",
            "",
            4,
            0.82,
            50,
            true,
            60,
            "pt-PT",
            new ExternalProcessRunner()
    );

    @Test
    void uploadThatOnlyClaimsToBeAPdfIsRejectedBeforeAnyProcessing() {
        MockMultipartFile htmlCalledAPdf = new MockMultipartFile("file", "receipt.pdf", MediaType.APPLICATION_PDF_VALUE,
                "<html><body>TOTAL 12,30</body></html>".getBytes());

        assertThatThrownBy(() -> service.extractProductListing(htmlCalledAPdf))
                .hasMessage("Only PDF, JPEG, PNG, and WebP invoice files are supported");
    }

    @Test
    void parsesDatedViaVerdeRowsWithoutUsingDiscountOrDebitTotalsAsProducts() {
        InvoiceExtractionResult result = service.parseProductListing(VIA_VERDE_STATEMENT);

        assertThat(result.products())
                .extracting(product -> product.lineTotal().toString())
                .containsExactly("0.55", "0.90", "1.55");
    }

    @Test
    void viaVerdeTollKeepsItsNameDateAndTime() {
        InvoiceExtractionResult result = service.parseProductListing(VIA_VERDE_STATEMENT);

        assertThat(result.products().get(0))
                .returns("Alfena E/O - IC24/IC25 O/E P32", from(LegacyProduct::name))
                .returns("2025-08-13", from(LegacyProduct::transactionDate))
                .returns("18:05", from(LegacyProduct::transactionTime));
    }

    @Test
    void viaVerdeTotalIsTheAmountPaidInEuros() {
        InvoiceExtractionResult result = service.parseProductListing(VIA_VERDE_STATEMENT);

        assertThat(result)
                .returns("6.60", from(extraction -> extraction.total().toString()))
                .returns("EUR", from(InvoiceExtractionResult::currency));
    }

    @Test
    void viaVerdeEvidenceKeepsTheReconstructedRows() {
        InvoiceExtractionResult result = service.parseProductListing(VIA_VERDE_STATEMENT);

        assertThat(result.evidence().rows()).isNotEmpty();
    }

    @Test
    void viaVerdeRowsAreClassifiedAsDatedTransactionRows() {
        InvoiceExtractionResult result = service.parseProductListing(VIA_VERDE_STATEMENT);

        assertThat(result.evidence().rowClassifications())
                .flatExtracting(RowClassification::positiveSignals)
                .contains("DATED_TRANSACTION_ROW");
    }

    @Test
    void viaVerdeResultSerialisesProductsLineItemsAndEvidenceWithoutNodeTypes() throws Exception {
        String json = new ObjectMapper().writeValueAsString(service.parseProductListing(VIA_VERDE_STATEMENT));

        assertThat(json)
                .contains("\"products\"", "\"lineItems\"", "\"evidence\"")
                .doesNotContain("\"nodeType\"");
    }

    @Test
    void usesOnlyPortugueseForOcrEvenWhenEnglishIsInstalled() {
        InvoiceExtractionResult result = extractFakeReceipt(new FakeProcessRunner(PORTUGUESE_AND_ENGLISH_INSTALLED));

        assertThat(result.extraction())
                .returns("por", from(ExtractionMetadata::requestedOcrLanguages))
                .returns("por", from(ExtractionMetadata::effectiveOcrLanguages));
    }

    @Test
    void ocrResultKeepsTheConfiguredDocumentLanguage() {
        InvoiceExtractionResult result = extractFakeReceipt(new FakeProcessRunner(PORTUGUESE_AND_ENGLISH_INSTALLED));

        assertThat(result.document().language()).isEqualTo("pt-PT");
    }

    @Test
    void installedPortugueseRaisesNoLanguageFallbackWarning() {
        InvoiceExtractionResult result = extractFakeReceipt(new FakeProcessRunner(PORTUGUESE_AND_ENGLISH_INSTALLED));

        assertThat(result.warnings()).noneMatch(warning -> warning.code() == WarningCode.OCR_LANGUAGE_FALLBACK);
    }

    @Test
    void tesseractIsOnlyAskedForPortugueseWhenEnglishIsInstalled() {
        FakeProcessRunner processRunner = new FakeProcessRunner(PORTUGUESE_AND_ENGLISH_INSTALLED);

        extractFakeReceipt(processRunner);

        assertThat(processRunner.tesseractOcrLanguages()).containsExactly("por");
    }

    @Test
    void doesNotFallbackToEnglishWhenPortugueseIsMissing() {
        InvoiceExtractionResult result = extractFakeReceipt(new FakeProcessRunner(ONLY_ENGLISH_INSTALLED));

        assertThat(result.extraction())
                .returns("por", from(ExtractionMetadata::requestedOcrLanguages))
                .returns("por", from(ExtractionMetadata::effectiveOcrLanguages));
    }

    @Test
    void missingPortugueseIsReportedAsALanguageFallbackWarning() {
        InvoiceExtractionResult result = extractFakeReceipt(new FakeProcessRunner(ONLY_ENGLISH_INSTALLED));

        assertThat(result.warnings()).anyMatch(warning -> warning.code() == WarningCode.OCR_LANGUAGE_FALLBACK);
    }

    @Test
    void tesseractIsStillOnlyAskedForPortugueseWhenItIsMissing() {
        FakeProcessRunner processRunner = new FakeProcessRunner(ONLY_ENGLISH_INSTALLED);

        extractFakeReceipt(processRunner);

        assertThat(processRunner.tesseractOcrLanguages()).containsExactly("por");
    }

    @Test
    void selectsBetterPreprocessedOcrAttemptAndKeepsDiagnostics() throws Exception {
        InvoiceExtractionResult result = extractReceiptWithTwoPreprocessingAttempts();

        assertThat(result.extraction().ocr())
                .isNotNull()
                .returns(List.of("ocr-p01-0002"), from(OcrDiagnostics::selectedAttempts))
                .extracting(OcrDiagnostics::attempts, as(list(OcrAttemptSummary.class)))
                .hasSize(2);
    }

    @Test
    void rawTextComesFromTheBetterPreprocessedOcrAttempt() throws Exception {
        InvoiceExtractionResult result = extractReceiptWithTwoPreprocessingAttempts();

        assertThat(result.rawText())
                .contains("TOTAL EUROS 39,01")
                .doesNotContain("TifAL EUROS 39,0)");
    }

    @Test
    void betterPreprocessedOcrAttemptHasTheHigherQualityScore() throws Exception {
        List<OcrAttemptSummary> attempts = extractReceiptWithTwoPreprocessingAttempts().extraction().ocr().attempts();

        assertThat(attempts.get(1).qualityScore()).isGreaterThan(attempts.get(0).qualityScore());
    }

    @Test
    void evidenceTokensComeOnlyFromTheSelectedOcrAttempt() throws Exception {
        InvoiceExtractionResult result = extractReceiptWithTwoPreprocessingAttempts();

        assertThat(result.evidence().tokens())
                .extracting(TextToken::id)
                .allMatch(id -> id.contains("ocr-p01-0002"), "id containing ocr-p01-0002");
    }

    @Test
    void semanticRegionOcrFeedsTargetedItemEvidenceIntoExistingReconstruction() throws Exception {
        InvoiceExtractionResult result = extractSemanticRegionReceipt(semanticRegionProcessRunner());

        assertThat(result.lineItems())
                .singleElement()
                .extracting(LineItem::quantity, LineItem::unit, LineItem::unitPrice, LineItem::preDiscountAmount,
                        LineItem::discountAmount, LineItem::finalAmount)
                .usingComparatorForType(BigDecimal::compareTo, BigDecimal.class)
                .containsExactly(new BigDecimal("19.81"), "L", new BigDecimal("2.019"), new BigDecimal("40.00"),
                        new BigDecimal("0.99"), new BigDecimal("39.01"));
    }

    @Test
    void semanticRegionOcrKeepsTheImmediateDiscountAsAnAdjustment() throws Exception {
        InvoiceExtractionResult result = extractSemanticRegionReceipt(semanticRegionProcessRunner());

        assertThat(result.adjustments().getFirst().amount()).isEqualByComparingTo("0.99");
    }

    @Test
    void itemBlockRegionIsReadAsTextAndLinkedToTheItemRow() throws Exception {
        InvoiceExtractionResult result = extractSemanticRegionReceipt(semanticRegionProcessRunner());

        assertThat(result.extraction().ocr().attempts())
                .filteredOn(attempt -> attempt.regionPurpose() == RegionPurpose.ITEM_BLOCK && !attempt.numericOnly())
                .flatExtracting(OcrAttemptSummary::regionEvidenceIds)
                .contains("row-0002");
    }

    @Test
    void itemQuantityRegionIsReadNumericOnlyAndItemDescriptionRegionAsText() throws Exception {
        InvoiceExtractionResult result = extractSemanticRegionReceipt(semanticRegionProcessRunner());

        assertThat(result.extraction().ocr().attempts())
                .extracting(OcrAttemptSummary::regionPurpose, OcrAttemptSummary::numericOnly)
                .contains(
                        tuple(RegionPurpose.ITEM_QUANTITY, true),
                        tuple(RegionPurpose.ITEM_DESCRIPTION, false));
    }

    @Test
    void characterWhitelistIsUsedOncePerNumericRegionAttempt() throws Exception {
        FakeProcessRunner processRunner = semanticRegionProcessRunner();

        InvoiceExtractionResult result = extractSemanticRegionReceipt(processRunner);

        assertThat(processRunner.commandsContaining("tessedit_char_whitelist"))
                .hasSize((int) result.extraction().ocr().attempts().stream()
                        .filter(attempt -> attempt.regionPurpose() != null && attempt.numericOnly())
                        .count());
    }

    @Test
    void tesseractReadsThePhotoOnceItIsPrepared() throws Exception {
        FakeProcessRunner processRunner = new FakeProcessRunner(PORTUGUESE_INSTALLED);

        extractPhoto(processRunner, receiptImageBytes());

        assertThat(processRunner.commandsContaining("photo-normalized.png")).isNotEmpty();
    }

    @Test
    void theDiagnosticsSayHowThePhotoWasPrepared() throws Exception {
        InvoiceExtractionResult result = extractPhoto(new FakeProcessRunner(PORTUGUESE_INSTALLED), receiptImageBytes());

        assertThat(result.extraction().diagnostics()).contains("photo: evened out light and shadows");
    }

    @Test
    void anImageThatCannotBeDecodedIsReadAsUploaded() {
        FakeProcessRunner processRunner = new FakeProcessRunner(PORTUGUESE_INSTALLED);

        extractPhoto(processRunner, fakeJpegBytes());

        assertThat(processRunner.commandsContaining("photo-normalized.png")).isEmpty();
    }

    private static final String PORTUGUESE_INSTALLED = """
            List of available languages (2):
            por
            osd
            """;

    /** Issue #113: an image upload goes through the photo preparation before Tesseract. */
    private static InvoiceExtractionResult extractPhoto(FakeProcessRunner processRunner, byte[] image) {
        InvoiceProductListingService ocrService = new InvoiceProductListingService(
                "tesseract",
                "por",
                "pdftotext",
                "pdftoppm",
                3,
                300,
                "4",
                "ORIGINAL",
                "",
                1,
                0.0,
                10,
                false,
                60,
                "pt-PT",
                processRunner
        );
        return ocrService.extractProductListing(new MockMultipartFile("image", "receipt.jpg", MediaType.IMAGE_JPEG_VALUE, image));
    }

    private static InvoiceExtractionResult extractFakeReceipt(FakeProcessRunner processRunner) {
        InvoiceProductListingService fallbackService = new InvoiceProductListingService(
                "tesseract",
                "por",
                "pdftotext",
                "pdftoppm",
                3,
                300,
                "4,6",
                "ORIGINAL,GRAYSCALE",
                "",
                2,
                0.0,
                50,
                true,
                60,
                "pt-PT",
                processRunner
        );
        MockMultipartFile file = new MockMultipartFile(
                "image",
                "receipt.jpg",
                MediaType.IMAGE_JPEG_VALUE,
                fakeJpegBytes()
        );
        return fallbackService.extractProductListing(file);
    }

    private InvoiceExtractionResult extractReceiptWithTwoPreprocessingAttempts() throws IOException {
        FakeProcessRunner processRunner = new FakeProcessRunner(PORTUGUESE_AND_ENGLISH_INSTALLED,
                new OcrPayload(
                        "TifAL EUROS 39,0)\n",
                        """
                                level\tpage_num\tblock_num\tpar_num\tline_num\tword_num\tleft\ttop\twidth\theight\tconf\ttext
                                1\t1\t0\t0\t0\t0\t0\t0\t400\t300\t-1\t
                                5\t1\t1\t1\t1\t1\t50\t50\t40\t12\t20\tTifAL
                                5\t1\t1\t1\t1\t2\t100\t50\t45\t12\t65\tEUROS
                                5\t1\t1\t1\t1\t3\t250\t50\t45\t12\t22\t39,0)
                                """
                ),
                new OcrPayload(
                        "TOTAL EUROS 39,01\nCARTAO BANCARIO 39,01\nATCUD: J6XXHUNC-8813\n",
                        """
                                level\tpage_num\tblock_num\tpar_num\tline_num\tword_num\tleft\ttop\twidth\theight\tconf\ttext
                                1\t1\t0\t0\t0\t0\t0\t0\t400\t300\t-1\t
                                5\t1\t1\t1\t1\t1\t50\t50\t42\t12\t94\tTOTAL
                                5\t1\t1\t1\t1\t2\t100\t50\t45\t12\t96\tEUROS
                                5\t1\t1\t1\t1\t3\t250\t50\t48\t12\t92\t39,01
                                5\t1\t1\t1\t2\t1\t50\t75\t55\t12\t91\tCARTAO
                                5\t1\t1\t1\t2\t2\t115\t75\t75\t12\t90\tBANCARIO
                                5\t1\t1\t1\t2\t3\t250\t75\t48\t12\t93\t39,01
                                5\t1\t1\t1\t3\t1\t50\t100\t50\t12\t89\tATCUD:
                                5\t1\t1\t1\t3\t2\t110\t100\t100\t12\t88\tJ6XXHUNC-8813
                                """
                )
        );
        InvoiceProductListingService ocrService = new InvoiceProductListingService(
                "tesseract",
                "por+eng",
                "pdftotext",
                "pdftoppm",
                3,
                300,
                "4",
                "ORIGINAL,GRAYSCALE",
                "",
                2,
                0.95,
                10,
                true,
                60,
                "pt-PT",
                processRunner
        );
        MockMultipartFile file = new MockMultipartFile(
                "image",
                "receipt.jpg",
                MediaType.IMAGE_JPEG_VALUE,
                receiptImageBytes()
        );
        return ocrService.extractProductListing(file);
    }

    private static FakeProcessRunner semanticRegionProcessRunner() {
        return new FakeProcessRunner("""
                List of available languages (2):
                por
                osd
                """,
                new OcrPayload(
                        """
                                ARTIRO U G. WA/EX. Foun. UAL OF
                                GASOLINRG - 3 14.41 4 2019 49,40 @
                                DESCONTO THEBIATO 4,9
                                TOTAL EUROS 39,01
                                CARTAO BANCARIO 39,01
                                """,
                        """
                                level\tpage_num\tblock_num\tpar_num\tline_num\tword_num\tleft\ttop\twidth\theight\tconf\ttext
                                1\t1\t0\t0\t0\t0\t0\t0\t500\t700\t-1\t
                                5\t1\t1\t1\t1\t1\t30\t100\t60\t12\t74\tARTIGO
                                5\t1\t1\t1\t1\t2\t150\t100\t25\t12\t70\tUN
                                5\t1\t1\t1\t1\t3\t220\t100\t35\t12\t72\tQTD
                                5\t1\t1\t1\t1\t4\t320\t100\t55\t12\t68\tP.UNIT
                                5\t1\t1\t1\t1\t5\t430\t100\t45\t12\t70\tVALOR
                                5\t1\t1\t1\t2\t1\t30\t130\t90\t12\t55\tGASOLINRG
                                5\t1\t1\t1\t2\t2\t190\t130\t12\t12\t35\t3
                                5\t1\t1\t1\t2\t3\t220\t130\t45\t12\t45\t14.41
                                5\t1\t1\t1\t2\t4\t290\t130\t12\t12\t36\t4
                                5\t1\t1\t1\t2\t5\t320\t130\t45\t12\t54\t2019
                                5\t1\t1\t1\t2\t6\t430\t130\t45\t12\t48\t49,40
                                5\t1\t1\t1\t3\t1\t30\t160\t80\t12\t75\tDESCONTO
                                5\t1\t1\t1\t3\t2\t150\t160\t80\t12\t58\tTHEBIATO
                                5\t1\t1\t1\t3\t3\t430\t160\t35\t12\t45\t4,9
                                5\t1\t1\t1\t4\t1\t30\t260\t50\t12\t94\tTOTAL
                                5\t1\t1\t1\t4\t2\t90\t260\t50\t12\t94\tEUROS
                                5\t1\t1\t1\t4\t3\t430\t260\t45\t12\t94\t39,01
                                5\t1\t1\t1\t5\t1\t30\t285\t70\t12\t94\tCARTAO
                                5\t1\t1\t1\t5\t2\t110\t285\t85\t12\t94\tBANCARIO
                                5\t1\t1\t1\t5\t3\t430\t285\t45\t12\t94\t39,01
                                """
                ),
                new OcrPayload(
                        """
                                ARTIGO UN QTD P.UNIT VALOR
                                GASOLINA 19,81 L 2,019 40,00
                                DESCONTO IMEDIATO 0,99
                                """,
                        """
                                level\tpage_num\tblock_num\tpar_num\tline_num\tword_num\tleft\ttop\twidth\theight\tconf\ttext
                                1\t1\t0\t0\t0\t0\t0\t0\t500\t220\t-1\t
                                5\t1\t1\t1\t1\t1\t30\t30\t60\t16\t96\tARTIGO
                                5\t1\t1\t1\t1\t2\t150\t30\t25\t16\t96\tUN
                                5\t1\t1\t1\t1\t3\t220\t30\t35\t16\t96\tQTD
                                5\t1\t1\t1\t1\t4\t320\t30\t55\t16\t96\tP.UNIT
                                5\t1\t1\t1\t1\t5\t430\t30\t45\t16\t96\tVALOR
                                5\t1\t1\t1\t2\t1\t30\t70\t85\t16\t96\tGASOLINA
                                5\t1\t1\t1\t2\t2\t220\t70\t55\t16\t96\t19,81
                                5\t1\t1\t1\t2\t3\t285\t70\t15\t16\t96\tL
                                5\t1\t1\t1\t2\t4\t320\t70\t55\t16\t96\t2,019
                                5\t1\t1\t1\t2\t5\t430\t70\t50\t16\t96\t40,00
                                5\t1\t1\t1\t3\t1\t30\t110\t80\t16\t96\tDESCONTO
                                5\t1\t1\t1\t3\t2\t130\t110\t80\t16\t96\tIMEDIATO
                                5\t1\t1\t1\t3\t3\t430\t110\t45\t16\t96\t0,99
                                """
                )
        );
    }

    private InvoiceExtractionResult extractSemanticRegionReceipt(FakeProcessRunner processRunner) throws IOException {
        InvoiceProductListingService ocrService = new InvoiceProductListingService(
                "tesseract",
                "por",
                "pdftotext",
                "pdftoppm",
                3,
                300,
                "4",
                "ORIGINAL",
                "",
                1,
                0.0,
                10,
                true,
                60,
                "pt-PT",
                processRunner
        );
        return ocrService.extractProductListing(new MockMultipartFile(
                "image",
                "receipt.jpg",
                MediaType.IMAGE_JPEG_VALUE,
                receiptImageBytes()
        ));
    }

    private static class FakeProcessRunner extends ExternalProcessRunner {

        private final String listLanguagesOutput;
        private final List<OcrPayload> ocrPayloads;
        private final List<List<String>> commands = new ArrayList<>();
        private int ocrInvocations;

        private FakeProcessRunner(String listLanguagesOutput) {
            this(listLanguagesOutput, new OcrPayload(
                    "ACME\nTotal Euros 1,00\n",
                    """
                            level\tpage_num\tblock_num\tpar_num\tline_num\tword_num\tleft\ttop\twidth\theight\tconf\ttext
                            1\t1\t0\t0\t0\t0\t0\t0\t100\t100\t-1\t
                            5\t1\t1\t1\t1\t1\t10\t10\t20\t10\t90\tACME
                            5\t1\t1\t1\t2\t1\t10\t30\t30\t10\t90\tTOTAL
                            5\t1\t1\t1\t2\t2\t70\t30\t20\t10\t90\t1,00
                            """
            ));
        }

        private FakeProcessRunner(String listLanguagesOutput, OcrPayload... ocrPayloads) {
            this.listLanguagesOutput = listLanguagesOutput;
            this.ocrPayloads = List.of(ocrPayloads);
        }

        @Override
        public ExternalProcessResult run(List<String> command, Duration timeout, Path workDirectory) {
            commands.add(List.copyOf(command));
            String joined = String.join(" ", command);
            if (joined.contains("--version")) {
                return result(command, 0, "tesseract 5.0.0\n", "");
            }
            if (joined.contains("pdftotext -v")) {
                return result(command, 1, "", "pdftotext version 4.04\n");
            }
            if (joined.contains("pdftoppm -v")) {
                return result(command, 1, "", "pdftoppm version 4.04\n");
            }
            if (joined.contains("--list-langs")) {
                return result(command, 0, listLanguagesOutput, "");
            }
            if (command.contains("-l") && command.contains("txt") && command.contains("tsv")) {
                OcrPayload payload = ocrPayloads.get(Math.min(ocrInvocations, ocrPayloads.size() - 1));
                ocrInvocations++;
                Path outputBase = Path.of(command.get(2));
                try {
                    Files.writeString(Path.of(outputBase + ".txt"), payload.text(), StandardCharsets.UTF_8);
                    Files.writeString(Path.of(outputBase + ".tsv"), payload.tsv(), StandardCharsets.UTF_8);
                } catch (IOException ex) {
                    return new ExternalProcessResult(command, null, false, "", "", 1, ex.getMessage());
                }
                return result(command, 0, "", "");
            }
            return result(command, 0, "ACME\nTotal Euros 1,00\n", "");
        }

        private ExternalProcessResult result(List<String> command, Integer exitCode, String stdout, String stderr) {
            return new ExternalProcessResult(command, exitCode, false, stdout, stderr, 1, null);
        }

        private List<String> tesseractOcrLanguages() {
            return commands.stream()
                    .filter(command -> command.contains("-l"))
                    .map(command -> command.get(command.indexOf("-l") + 1))
                    .toList();
        }

        private List<List<String>> commandsContaining(String value) {
            return commands.stream()
                    .filter(command -> command.stream().anyMatch(part -> part.contains(value)))
                    .toList();
        }
    }

    private record OcrPayload(String text, String tsv) {
    }

    /** A JPEG signature followed by junk: detected as JPEG from its content (#15); the fake OCR never decodes it. */
    private static byte[] fakeJpegBytes() {
        byte[] junk = "fake image bytes".getBytes();
        byte[] data = new byte[3 + junk.length];
        data[0] = (byte) 0xff;
        data[1] = (byte) 0xd8;
        data[2] = (byte) 0xff;
        System.arraycopy(junk, 0, data, 3, junk.length);
        return data;
    }

    private byte[] receiptImageBytes() throws IOException {
        BufferedImage image = new BufferedImage(420, 320, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        try {
            graphics.setColor(Color.WHITE);
            graphics.fillRect(0, 0, image.getWidth(), image.getHeight());
            graphics.setColor(Color.BLACK);
            graphics.drawString("TOTAL EUROS 39,01", 50, 60);
            graphics.drawString("CARTAO BANCARIO 39,01", 50, 85);
            graphics.drawString("ATCUD: J6XXHUNC-8813", 50, 110);
        } finally {
            graphics.dispose();
        }
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ImageIO.write(image, "jpg", output);
        return output.toByteArray();
    }
}
