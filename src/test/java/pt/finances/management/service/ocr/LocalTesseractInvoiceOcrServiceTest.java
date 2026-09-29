package pt.finances.management.service.ocr;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import pt.finances.management.invoice.process.ExternalProcessResult;
import pt.finances.management.invoice.process.ExternalProcessRunner;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class LocalTesseractInvoiceOcrServiceTest {

    @TempDir
    Path tempDirectory;

    @Test
    void benchmarkCaptureUsesRawOcrConfigurationAndPreservesRenderedPages() throws Exception {
        Path pdf = tempDirectory.resolve("invoice.pdf");
        writePdfWithCenteredContent(pdf);
        FakeProcessRunner processRunner = new FakeProcessRunner();
        LocalTesseractInvoiceOcrService service = new LocalTesseractInvoiceOcrService(
                "tesseract",
                "por+eng",
                300,
                10,
                1024 * 1024,
                40_000_000,
                true,
                60,
                processRunner
        );

        LocalTesseractInvoiceOcrService.InvoiceOcrCaptureResult result =
                service.extractTextForBenchmark(pdf, tempDirectory.resolve("rendered"));

        assertThat(result.pages()).isEqualTo(1);
        assertThat(result.text()).contains("--- Page 1 ---").contains("TOTAL 12,50");
        assertThat(result.renderedPageImages()).hasSize(1);
        assertThat(result.renderedPageImages().getFirst()).exists();
        assertThat(processRunner.ocrCommands()).singleElement().satisfies(command -> {
            assertThat(command).contains("tesseract", "-l", "por+eng", "--psm", "6", "txt");
            assertThat(command).contains("preserve_interword_spaces=1");
        });
    }

    @Test
    void exposesBaselineConfigurationForReports() {
        LocalTesseractInvoiceOcrService service = new LocalTesseractInvoiceOcrService(
                "tesseract",
                "por",
                99,
                5,
                1000,
                2000,
                false,
                30,
                new FakeProcessRunner()
        );

        LocalTesseractInvoiceOcrService.InvoiceOcrConfiguration configuration = service.configuration();

        assertThat(configuration.languages()).isEqualTo("por");
        assertThat(configuration.dpi()).isEqualTo(150);
        assertThat(configuration.pageSegmentationMode()).isEqualTo(6);
        assertThat(configuration.preprocessingEnabled()).isFalse();
    }

    @Test
    void detectsContentCropBoxWithPadding() {
        LocalTesseractInvoiceOcrService service = new LocalTesseractInvoiceOcrService(
                "tesseract",
                "por+eng",
                300,
                10,
                1024 * 1024,
                40_000_000,
                true,
                60,
                new FakeProcessRunner()
        );
        BufferedImage image = new BufferedImage(1000, 1000, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        try {
            graphics.setColor(Color.WHITE);
            graphics.fillRect(0, 0, image.getWidth(), image.getHeight());
            graphics.setColor(Color.BLACK);
            graphics.fillRect(420, 120, 160, 720);
        } finally {
            graphics.dispose();
        }

        LocalTesseractInvoiceOcrService.CropBox crop = service.detectCropBox(image, 30);

        assertThat(crop.status()).isEqualTo(LocalTesseractInvoiceOcrService.CropStatus.CROPPED);
        assertThat(crop.x()).isLessThanOrEqualTo(390);
        assertThat(crop.y()).isLessThanOrEqualTo(90);
        assertThat(crop.width()).isLessThan(image.getWidth());
        assertThat(crop.height()).isLessThan(image.getHeight());
    }

    @Test
    void benchmarkAutoCropPreservesOriginalAndRunsTesseractOnSelectedImage() throws Exception {
        Path pdf = tempDirectory.resolve("receipt.pdf");
        writeBlankPdf(pdf);
        FakeProcessRunner processRunner = new FakeProcessRunner();
        LocalTesseractInvoiceOcrService service = new LocalTesseractInvoiceOcrService(
                "tesseract",
                "por+eng",
                300,
                10,
                1024 * 1024,
                40_000_000,
                true,
                60,
                processRunner
        );

        LocalTesseractInvoiceOcrService.InvoiceOcrCaptureResult result = service.extractTextForBenchmark(
                pdf,
                tempDirectory.resolve("cropped"),
                new LocalTesseractInvoiceOcrService.InvoiceOcrBenchmarkOptions(true, 30)
        );

        assertThat(result.pageCaptures()).hasSize(1);
        assertThat(result.pageCaptures().getFirst().originalImage().getFileName().toString()).isEqualTo("page-001-original.png");
        assertThat(result.pageCaptures().getFirst().ocrImage()).exists();
        assertThat(processRunner.ocrCommands()).singleElement().satisfies(command ->
                assertThat(command.get(1)).endsWith(result.pageCaptures().getFirst().ocrImage().getFileName().toString())
        );
    }

    private void writeBlankPdf(Path pdf) throws IOException {
        try (PDDocument document = new PDDocument()) {
            document.addPage(new PDPage());
            document.save(pdf.toFile());
        }
    }

    private void writePdfWithCenteredContent(Path pdf) throws IOException {
        try (PDDocument document = new PDDocument()) {
            PDPage page = new PDPage();
            document.addPage(page);
            try (PDPageContentStream stream = new PDPageContentStream(document, page)) {
                stream.setNonStrokingColor(Color.BLACK);
                stream.addRect(250, 350, 120, 220);
                stream.fill();
            }
            document.save(pdf.toFile());
        }
    }

    private static class FakeProcessRunner extends ExternalProcessRunner {

        private final List<List<String>> commands = new ArrayList<>();

        @Override
        public ExternalProcessResult run(List<String> command, Duration timeout, Path workDirectory) {
            commands.add(List.copyOf(command));
            if (command.contains("--list-langs")) {
                return new ExternalProcessResult(command, 0, false, "eng\npor\nosd\n", "", 1, null);
            }
            if (command.contains("--version")) {
                return new ExternalProcessResult(command, 0, false, "tesseract 5.5.3\n", "", 1, null);
            }
            if (command.contains("txt")) {
                Path outputBase = Path.of(command.get(2));
                try {
                    Files.writeString(Path.of(outputBase + ".txt"), "SUPERMERCADO\nTOTAL 12,50\n", StandardCharsets.UTF_8);
                } catch (IOException ex) {
                    return new ExternalProcessResult(command, null, false, "", "", 1, ex.getMessage());
                }
                return new ExternalProcessResult(command, 0, false, "", "", 1, null);
            }
            return new ExternalProcessResult(command, 0, false, "", "", 1, null);
        }

        private List<List<String>> ocrCommands() {
            return commands.stream().filter(command -> command.contains("txt")).toList();
        }
    }
}
