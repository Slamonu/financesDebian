package pt.finances.management.service;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.http.MediaType;
import pt.finances.management.invoice.model.InvoiceExtractionResult;
import pt.finances.management.invoice.model.WarningCode;
import pt.finances.management.invoice.process.ExternalProcessResult;
import pt.finances.management.invoice.process.ExternalProcessRunner;
import tools.jackson.databind.ObjectMapper;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class InvoiceProductListingServiceTest {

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
    void parsesDatedViaVerdeRowsWithoutUsingDiscountOrDebitTotalsAsProducts() throws Exception {
        String text = """
                PAGAMENTOS DE SERVICOS VIA VERDE 2
                VALORES DETALHADOS
                Data Hora Descritivo op IVA Valor Desc
                Debito a 2025-08-14 no cartao n 4050679 1,80 2025-08-13 18:05 Alfena E/O - IC24/IC25 O/E P32 (23% 0,55 0,00
                2025-08-08 21:06 IC24/IC25 E/O- MAIA P30 23% 0,90 9,00 Debito a 2025-08-31 no cartao n 4050679 3,35
                2025-08-24 16:54 IC24/IC25 E/0 - Freixieiro PI (23% 1,55 0,00
                Total Servico 6,60
                Total Pago 6,60
                """;

        InvoiceExtractionResult result = service.parseProductListing(text);

        assertThat(result.products()).hasSize(3);
        assertThat(result.products().get(0).name()).isEqualTo("Alfena E/O - IC24/IC25 O/E P32");
        assertThat(result.products().get(0).transactionDate()).isEqualTo("2025-08-13");
        assertThat(result.products().get(0).transactionTime()).isEqualTo("18:05");
        assertThat(result.products().get(0).lineTotal().toString()).isEqualTo("0.55");
        assertThat(result.products().get(1).lineTotal().toString()).isEqualTo("0.90");
        assertThat(result.products().get(2).lineTotal().toString()).isEqualTo("1.55");
        assertThat(result.total().toString()).isEqualTo("6.60");
        assertThat(result.currency()).isEqualTo("EUR");
        assertThat(result.evidence().rows()).isNotEmpty();
        assertThat(result.evidence().rowClassifications())
                .anySatisfy(classification -> assertThat(classification.positiveSignals()).contains("DATED_TRANSACTION_ROW"));

        String json = new ObjectMapper().writeValueAsString(result);
        assertThat(json).contains("\"products\"");
        assertThat(json).contains("\"lineItems\"");
        assertThat(json).contains("\"evidence\"");
        assertThat(json).doesNotContain("\"nodeType\"");
    }

    @Test
    void usesOnlyPortugueseForOcrEvenWhenEnglishIsInstalled() {
        FakeProcessRunner processRunner = new FakeProcessRunner("""
                List of available languages (3):
                eng
                por
                osd
                """);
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
                "fake image bytes".getBytes()
        );

        InvoiceExtractionResult result = fallbackService.extractProductListing(file);

        assertThat(result.extraction().requestedOcrLanguages()).isEqualTo("por");
        assertThat(result.extraction().effectiveOcrLanguages()).isEqualTo("por");
        assertThat(result.document().language()).isEqualTo("pt-PT");
        assertThat(result.warnings()).noneMatch(warning -> warning.code() == WarningCode.OCR_LANGUAGE_FALLBACK);
        assertThat(processRunner.tesseractOcrLanguages()).containsExactly("por");
    }

    @Test
    void doesNotFallbackToEnglishWhenPortugueseIsMissing() {
        FakeProcessRunner processRunner = new FakeProcessRunner("""
                List of available languages (2):
                eng
                osd
                """);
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
                "fake image bytes".getBytes()
        );

        InvoiceExtractionResult result = fallbackService.extractProductListing(file);

        assertThat(result.extraction().requestedOcrLanguages()).isEqualTo("por");
        assertThat(result.extraction().effectiveOcrLanguages()).isEqualTo("por");
        assertThat(result.warnings()).anyMatch(warning -> warning.code() == WarningCode.OCR_LANGUAGE_FALLBACK);
        assertThat(processRunner.tesseractOcrLanguages()).containsExactly("por");
    }

    @Test
    void selectsBetterPreprocessedOcrAttemptAndKeepsDiagnostics() throws Exception {
        FakeProcessRunner processRunner = new FakeProcessRunner("""
                List of available languages (3):
                eng
                por
                osd
                """,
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

        InvoiceExtractionResult result = ocrService.extractProductListing(file);

        assertThat(result.rawText()).contains("TOTAL EUROS 39,01");
        assertThat(result.rawText()).doesNotContain("TifAL EUROS 39,0)");
        assertThat(result.extraction().ocr()).isNotNull();
        assertThat(result.extraction().ocr().attempts()).hasSize(2);
        assertThat(result.extraction().ocr().selectedAttempts()).containsExactly("ocr-p01-0002");
        assertThat(result.extraction().ocr().attempts().get(1).qualityScore())
                .isGreaterThan(result.extraction().ocr().attempts().get(0).qualityScore());
        assertThat(result.evidence().tokens())
                .allSatisfy(token -> assertThat(token.id()).contains("ocr-p01-0002"));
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
    }

    private record OcrPayload(String text, String tsv) {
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
