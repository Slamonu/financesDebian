package pt.finances.management.service.ocr;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.assertj.core.api.InstanceOfAssertFactories;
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
import static org.assertj.core.api.Assertions.from;

class LocalTesseractInvoiceOcrServiceTest {

    @TempDir
    Path tempDirectory;

    @Test
    void benchmarkCaptureCountsRenderedPages() throws Exception {
        LocalTesseractInvoiceOcrService.InvoiceOcrCaptureResult result = captureCenteredContentPdf(new FakeProcessRunner());

        assertThat(result.pages()).isEqualTo(1);
    }

    @Test
    void benchmarkCaptureLabelsOcrTextPerPage() throws Exception {
        LocalTesseractInvoiceOcrService.InvoiceOcrCaptureResult result = captureCenteredContentPdf(new FakeProcessRunner());

        assertThat(result.text()).contains("--- Page 1 ---").contains("TOTAL 12,50");
    }

    @Test
    void benchmarkCapturePreservesRenderedPages() throws Exception {
        LocalTesseractInvoiceOcrService.InvoiceOcrCaptureResult result = captureCenteredContentPdf(new FakeProcessRunner());

        assertThat(result.renderedPageImages()).singleElement(InstanceOfAssertFactories.PATH).exists();
    }

    @Test
    void benchmarkCaptureUsesRawOcrConfiguration() throws Exception {
        FakeProcessRunner processRunner = new FakeProcessRunner();

        captureCenteredContentPdf(processRunner);

        assertThat(processRunner.ocrCommands())
                .singleElement(InstanceOfAssertFactories.list(String.class))
                .contains("tesseract", "-l", "por+eng", "--psm", "6", "txt")
                .contains("preserve_interword_spaces=1");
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

        assertThat(configuration)
                .returns("por", from(LocalTesseractInvoiceOcrService.InvoiceOcrConfiguration::languages))
                .returns(150, from(LocalTesseractInvoiceOcrService.InvoiceOcrConfiguration::dpi))
                .returns(6, from(LocalTesseractInvoiceOcrService.InvoiceOcrConfiguration::pageSegmentationMode))
                .returns(false, from(LocalTesseractInvoiceOcrService.InvoiceOcrConfiguration::preprocessingEnabled));
    }

    @Test
    void detectsContentCropBoxWithPadding() {
        LocalTesseractInvoiceOcrService service = ocrService(new FakeProcessRunner());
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

        assertThat(crop)
                .returns(LocalTesseractInvoiceOcrService.CropStatus.CROPPED, from(LocalTesseractInvoiceOcrService.CropBox::status))
                .matches(box -> box.x() <= 390, "x <= 390 (content left edge minus padding)")
                .matches(box -> box.y() <= 90, "y <= 90 (content top edge minus padding)")
                .matches(box -> box.width() < image.getWidth(), "width < image width")
                .matches(box -> box.height() < image.getHeight(), "height < image height");
    }

    @Test
    void benchmarkAutoCropPreservesOriginalPageImage() throws Exception {
        LocalTesseractInvoiceOcrService.InvoiceOcrCaptureResult result = autoCropBlankPdf(new FakeProcessRunner());

        assertThat(result.pageCaptures())
                .singleElement()
                .returns("page-001-original.png", from(capture -> capture.originalImage().getFileName().toString()));
    }

    @Test
    void benchmarkAutoCropWritesSelectedOcrImage() throws Exception {
        LocalTesseractInvoiceOcrService.InvoiceOcrCaptureResult result = autoCropBlankPdf(new FakeProcessRunner());

        assertThat(result.pageCaptures())
                .singleElement()
                .extracting(LocalTesseractInvoiceOcrService.PageImageCapture::ocrImage, InstanceOfAssertFactories.PATH)
                .exists();
    }

    @Test
    void benchmarkAutoCropRunsTesseractOnSelectedImage() throws Exception {
        FakeProcessRunner processRunner = new FakeProcessRunner();

        LocalTesseractInvoiceOcrService.InvoiceOcrCaptureResult result = autoCropBlankPdf(processRunner);

        assertThat(processRunner.ocrCommands())
                .singleElement(InstanceOfAssertFactories.list(String.class))
                .element(1, InstanceOfAssertFactories.STRING)
                .endsWith(result.pageCaptures().getFirst().ocrImage().getFileName().toString());
    }

    private LocalTesseractInvoiceOcrService ocrService(FakeProcessRunner processRunner) {
        return new LocalTesseractInvoiceOcrService(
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
    }

    private LocalTesseractInvoiceOcrService.InvoiceOcrCaptureResult captureCenteredContentPdf(FakeProcessRunner processRunner)
            throws IOException {
        Path pdf = tempDirectory.resolve("invoice.pdf");
        writePdfWithCenteredContent(pdf);

        return ocrService(processRunner).extractTextForBenchmark(pdf, tempDirectory.resolve("rendered"));
    }

    private LocalTesseractInvoiceOcrService.InvoiceOcrCaptureResult autoCropBlankPdf(FakeProcessRunner processRunner)
            throws IOException {
        Path pdf = tempDirectory.resolve("receipt.pdf");
        writeBlankPdf(pdf);

        return ocrService(processRunner).extractTextForBenchmark(
                pdf,
                tempDirectory.resolve("cropped"),
                new LocalTesseractInvoiceOcrService.InvoiceOcrBenchmarkOptions(true, 30)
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
