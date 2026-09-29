package pt.finances.management.benchmark;

import org.apache.pdfbox.Loader;
import pt.finances.management.exception.InvoiceReaderException;
import pt.finances.management.invoice.process.ExternalProcessResult;
import pt.finances.management.invoice.process.ExternalProcessRunner;
import pt.finances.management.service.ocr.LocalTesseractInvoiceOcrService;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;

class OcrBenchmarkTool {

    private static final String DEFAULT_INPUT_DIRECTORY = "invoices";
    private static final String DEFAULT_OUTPUT_DIRECTORY = "benchmark-results";

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final ExternalProcessRunner processRunner;

    OcrBenchmarkTool() {
        this(new ExternalProcessRunner());
    }

    OcrBenchmarkTool(ExternalProcessRunner processRunner) {
        this.processRunner = processRunner;
    }

    Path runFromSystemProperties() throws IOException {
        Path inputDirectory = Path.of(property("ocr.benchmark.input-dir", DEFAULT_INPUT_DIRECTORY));
        Path outputRoot = Path.of(property("ocr.benchmark.output-dir", DEFAULT_OUTPUT_DIRECTORY));
        int limit = intProperty("ocr.benchmark.limit", 0);
        return run(inputDirectory, outputRoot, limit, benchmarkOptions());
    }

    Path regenerateReports(Path runDirectory) throws IOException {
        if (!Files.isDirectory(runDirectory)) {
            throw new IOException("Benchmark run directory does not exist: " + runDirectory.toAbsolutePath().normalize());
        }
        LocalTesseractInvoiceOcrService service = service();
        new OcrBenchmarkReportWriter().writeReports(runDirectory, metadata(service.configuration(), benchmarkOptions()));
        return runDirectory;
    }

    Path run(Path inputDirectory, Path outputRoot, int limit) throws IOException {
        return run(inputDirectory, outputRoot, limit, BenchmarkOptions.baseline());
    }

    Path run(Path inputDirectory, Path outputRoot, int limit, BenchmarkOptions options) throws IOException {
        BenchmarkOptions safeOptions = options == null ? BenchmarkOptions.baseline() : options;
        List<Path> pdfs = discoverPdfs(inputDirectory, limit);
        String runId = safeOptions.variant() + "-" + DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").format(OffsetDateTime.now());
        Path runDirectory = outputRoot.resolve(runId);
        Files.createDirectories(runDirectory);

        LocalTesseractInvoiceOcrService service = service();
        LocalTesseractInvoiceOcrService.InvoiceOcrConfiguration configuration = service.configuration();
        OcrBenchmarkReportWriter.BenchmarkRunMetadata metadata = metadata(configuration, safeOptions);
        writeJson(runDirectory.resolve("run-manifest.json"), Map.of(
                "runId", runId,
                "inputDirectory", inputDirectory.toAbsolutePath().normalize().toString(),
                "pdfCount", pdfs.size(),
                "variant", safeOptions.variant(),
                "autoCrop", safeOptions.autoCrop(),
                "cropPaddingPixels", safeOptions.cropPaddingPixels(),
                "metadata", metadata
        ));

        int index = 1;
        for (Path pdf : pdfs) {
            processPdf(service, runId, inputDirectory, runDirectory, index, pdf, safeOptions);
            index++;
        }

        new OcrBenchmarkReportWriter().writeReports(runDirectory, metadata);
        return runDirectory;
    }

    List<Path> discoverPdfs(Path inputDirectory, int limit) throws IOException {
        if (!Files.isDirectory(inputDirectory)) {
            throw new IOException("Benchmark input directory does not exist: " + inputDirectory.toAbsolutePath().normalize());
        }
        try (Stream<Path> stream = Files.walk(inputDirectory)) {
            Stream<Path> pdfs = stream
                    .filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".pdf"))
                    .sorted(Comparator.comparing(path -> inputDirectory.relativize(path).toString().toLowerCase(Locale.ROOT)));
            if (limit > 0) {
                pdfs = pdfs.limit(limit);
            }
            return pdfs.toList();
        }
    }

    private void processPdf(LocalTesseractInvoiceOcrService service,
                            String runId,
                            Path inputDirectory,
                            Path runDirectory,
                            int index,
                            Path pdf,
                            BenchmarkOptions options) throws IOException {
        String relativePath = inputDirectory.relativize(pdf).toString();
        Path invoiceDirectory = runDirectory.resolve("%03d-%s".formatted(index, slug(pdf.getFileName().toString())));
        Files.createDirectories(invoiceDirectory);
        Files.writeString(invoiceDirectory.resolve("source-path.txt"), pdf.toAbsolutePath().normalize().toString(), StandardCharsets.UTF_8);

        try {
            LocalTesseractInvoiceOcrService.InvoiceOcrCaptureResult result =
                    service.extractTextForBenchmark(
                            pdf,
                            invoiceDirectory,
                            new LocalTesseractInvoiceOcrService.InvoiceOcrBenchmarkOptions(options.autoCrop(), options.cropPaddingPixels())
                    );
            Files.writeString(invoiceDirectory.resolve("ocr-raw.txt"), result.text(), StandardCharsets.UTF_8);
            writeJson(invoiceDirectory.resolve("page-images.json"), result.pageCaptures().stream()
                    .map(PageImageCaptureReport::from)
                    .toList());
            OcrBenchmarkEvaluation evaluation = OcrBenchmarkEvaluation.pending(
                    runId,
                    pdf.getFileName().toString(),
                    relativePath,
                    result.pages()
            );
            writeEvaluation(invoiceDirectory, evaluation);
        } catch (RuntimeException ex) {
            OcrBenchmarkEvaluation evaluation = OcrBenchmarkEvaluation.failed(
                    runId,
                    pdf.getFileName().toString(),
                    relativePath,
                    failureStage(ex),
                    safeFailureMessage(ex)
            );
            writeEvaluation(invoiceDirectory, evaluation);
            Files.writeString(invoiceDirectory.resolve("failure.md"), failureMarkdown(evaluation), StandardCharsets.UTF_8);
        }
    }

    private void writeEvaluation(Path invoiceDirectory, OcrBenchmarkEvaluation evaluation) throws IOException {
        writeJson(invoiceDirectory.resolve("evaluation.json"), evaluation);
        Files.writeString(invoiceDirectory.resolve("evaluation.md"), evaluationMarkdown(evaluation), StandardCharsets.UTF_8);
    }

    private void writeJson(Path file, Object value) throws IOException {
        Files.writeString(file, objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(value), StandardCharsets.UTF_8);
    }

    private String evaluationMarkdown(OcrBenchmarkEvaluation evaluation) {
        StringBuilder markdown = new StringBuilder();
        markdown.append("# Invoice: ").append(evaluation.filename()).append(System.lineSeparator()).append(System.lineSeparator());
        markdown.append("## Document Information").append(System.lineSeparator()).append(System.lineSeparator());
        markdown.append("Pages: ").append(evaluation.pages()).append(System.lineSeparator()).append(System.lineSeparator());
        markdown.append("Source quality: PENDING/10").append(System.lineSeparator()).append(System.lineSeparator());
        markdown.append("Challenges:").append(System.lineSeparator()).append(System.lineSeparator());
        markdown.append("- PENDING").append(System.lineSeparator()).append(System.lineSeparator());

        markdown.append("## OCR Scores").append(System.lineSeparator()).append(System.lineSeparator());
        markdown.append("- General OCR: PENDING/10").append(System.lineSeparator());
        markdown.append("- Financial data: PENDING/10").append(System.lineSeparator());
        markdown.append("- Products: PENDING/10").append(System.lineSeparator());
        markdown.append("- Layout preservation: PENDING/10").append(System.lineSeparator()).append(System.lineSeparator());

        markdown.append("## Important Fields").append(System.lineSeparator()).append(System.lineSeparator());
        markdown.append("| Field | Original | Source Confidence | OCR | Result |").append(System.lineSeparator());
        markdown.append("|---|---|---|---|---|").append(System.lineSeparator());
        markdown.append("| Merchant | PENDING | CLEAR/MODERATE/UNCERTAIN/UNREADABLE | PENDING | PENDING |").append(System.lineSeparator());
        markdown.append("| Invoice number | PENDING | CLEAR/MODERATE/UNCERTAIN/UNREADABLE | PENDING | PENDING |").append(System.lineSeparator());
        markdown.append("| Date | PENDING | CLEAR/MODERATE/UNCERTAIN/UNREADABLE | PENDING | PENDING |").append(System.lineSeparator());
        markdown.append("| Total | PENDING | CLEAR/MODERATE/UNCERTAIN/UNREADABLE | PENDING | PENDING |").append(System.lineSeparator());
        markdown.append("| VAT | PENDING | CLEAR/MODERATE/UNCERTAIN/UNREADABLE | PENDING | PENDING |").append(System.lineSeparator()).append(System.lineSeparator());

        markdown.append("## Line Items").append(System.lineSeparator()).append(System.lineSeparator());
        markdown.append("| Original | Source Confidence | OCR | Result |").append(System.lineSeparator());
        markdown.append("|---|---|---|---|").append(System.lineSeparator());
        markdown.append("| PENDING | CLEAR/MODERATE/UNCERTAIN/UNREADABLE | PENDING | PENDING |").append(System.lineSeparator()).append(System.lineSeparator());

        markdown.append("## OCR Errors").append(System.lineSeparator()).append(System.lineSeparator());
        markdown.append("Document significant differences after comparing the original invoice against `ocr-raw.txt`.").append(System.lineSeparator()).append(System.lineSeparator());

        markdown.append("## Critical Errors").append(System.lineSeparator()).append(System.lineSeparator());
        markdown.append("PENDING").append(System.lineSeparator()).append(System.lineSeparator());

        markdown.append("## OCR Usefulness").append(System.lineSeparator()).append(System.lineSeparator());
        markdown.append("PENDING: YES / YES_WITH_CAUTION / NO").append(System.lineSeparator()).append(System.lineSeparator());

        markdown.append("## Recommended Improvement").append(System.lineSeparator()).append(System.lineSeparator());
        markdown.append("PENDING").append(System.lineSeparator()).append(System.lineSeparator());

        markdown.append("## Evaluation Notes").append(System.lineSeparator()).append(System.lineSeparator());
        markdown.append("- Inspect the original PDF/rendered pages, not only OCR output.").append(System.lineSeparator());
        markdown.append("- Do not penalize Tesseract for fields that are uncertain or unreadable from the source.").append(System.lineSeparator());
        markdown.append("- Keep `ocr-raw.txt` unchanged.").append(System.lineSeparator());
        return markdown.toString();
    }

    private String failureMarkdown(OcrBenchmarkEvaluation evaluation) {
        return """
                # OCR Benchmark Failure

                File: %s

                Stage: %s

                Error: %s
                """.formatted(evaluation.filename(), evaluation.failureStage(), evaluation.failureMessage());
    }

    private String slug(String filename) {
        String base = filename.replaceFirst("(?i)\\.pdf$", "");
        String slug = base.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9._-]+", "-")
                .replaceAll("-+", "-")
                .replaceAll("(^-|-$)", "");
        if (slug.isBlank()) {
            return "invoice";
        }
        return slug.length() <= 80 ? slug : slug.substring(0, 80);
    }

    private String failureStage(RuntimeException ex) {
        if (ex instanceof InvoiceReaderException) {
            return "OCR";
        }
        return "BENCHMARK";
    }

    private String safeFailureMessage(Throwable ex) {
        String message = ex.getMessage();
        if (message == null || message.isBlank()) {
            message = ex.getClass().getSimpleName();
        }
        message = message.strip().replaceAll("\\s+", " ");
        return message.length() <= 500 ? message : message.substring(0, 500);
    }

    private LocalTesseractInvoiceOcrService service() {
        return new LocalTesseractInvoiceOcrService(
                property("invoice.ocr.tesseract-command", env("INVOICE_OCR_TESSERACT_COMMAND", "tesseract")),
                property("invoice.ocr.tesseract-languages", env("INVOICE_OCR_TESSERACT_LANGUAGES", "por+eng")),
                intProperty("invoice.ocr.pdf-dpi", intEnv("INVOICE_OCR_PDF_DPI", 300)),
                intProperty("invoice.ocr.raw-pdf-max-pages", intEnv("INVOICE_OCR_RAW_PDF_MAX_PAGES", 10)),
                longProperty("invoice.ocr.raw-max-file-size-bytes", longEnv("INVOICE_OCR_RAW_MAX_FILE_SIZE_BYTES", 10 * 1024 * 1024L)),
                longProperty("invoice.ocr.raw-max-rendered-page-pixels", longEnv("INVOICE_OCR_RAW_MAX_RENDERED_PAGE_PIXELS", 40_000_000L)),
                booleanProperty("invoice.ocr.preserve-interword-spaces", booleanEnv("INVOICE_OCR_PRESERVE_INTERWORD_SPACES", true)),
                longProperty("invoice.ocr.timeout-seconds", longEnv("INVOICE_OCR_TIMEOUT_SECONDS", 60)),
                processRunner
        );
    }

    private BenchmarkOptions benchmarkOptions() {
        String configuredVariant = property("ocr.benchmark.variant", "");
        boolean autoCrop = booleanProperty("ocr.benchmark.auto-crop", false);
        int cropPaddingPixels = intProperty("ocr.benchmark.crop-padding-pixels", 60);
        String variant;
        if (configuredVariant.isBlank()) {
            variant = autoCrop ? "cropped" : "baseline";
        } else {
            variant = slug(configuredVariant);
        }
        if (autoCrop && "baseline".equals(variant)) {
            variant = "cropped";
        }
        return new BenchmarkOptions(variant, autoCrop, cropPaddingPixels);
    }

    private OcrBenchmarkReportWriter.BenchmarkRunMetadata metadata(LocalTesseractInvoiceOcrService.InvoiceOcrConfiguration configuration,
                                                                  BenchmarkOptions options) {
        return new OcrBenchmarkReportWriter.BenchmarkRunMetadata(
                applicationVersion(),
                gitCommit(),
                gitDirty(),
                tesseractVersion(configuration.tesseractCommand()),
                configuration.languages(),
                pdfBoxVersion(),
                configuration.dpi(),
                configuration.pageSegmentationMode(),
                configuration.preserveInterwordSpaces(),
                options.autoCrop(),
                options.autoCrop() ? "AUTO_CROP" : "NONE",
                options.cropPaddingPixels(),
                System.getProperty("java.version", "unknown"),
                "%s %s %s".formatted(
                        System.getProperty("os.name", "unknown"),
                        System.getProperty("os.version", ""),
                        System.getProperty("os.arch", "")
                ).strip()
        );
    }

    private String tesseractVersion(String command) {
        ExternalProcessResult result = processRunner.run(List.of(command, "--version"), Duration.ofSeconds(10), null);
        if (!result.succeeded()) {
            return "unknown";
        }
        return result.stdout().lines().findFirst().orElse("unknown").strip();
    }

    private String gitCommit() {
        ExternalProcessResult result = processRunner.run(List.of("git", "rev-parse", "--short", "HEAD"), Duration.ofSeconds(10), null);
        return result.succeeded() ? result.stdout().strip() : "unknown";
    }

    private boolean gitDirty() {
        ExternalProcessResult result = processRunner.run(List.of("git", "status", "--short"), Duration.ofSeconds(10), null);
        return result.succeeded() && !result.stdout().isBlank();
    }

    private String applicationVersion() {
        Path pom = Path.of("pom.xml");
        if (!Files.isRegularFile(pom)) {
            return "unknown";
        }
        try {
            String xml = Files.readString(pom, StandardCharsets.UTF_8);
            int artifact = xml.indexOf("<artifactId>my-wallet</artifactId>");
            int versionStart = xml.indexOf("<version>", Math.max(0, artifact));
            int versionEnd = xml.indexOf("</version>", versionStart);
            if (artifact >= 0 && versionStart >= 0 && versionEnd > versionStart) {
                return xml.substring(versionStart + "<version>".length(), versionEnd).strip();
            }
        } catch (IOException ignored) {
            return "unknown";
        }
        return "unknown";
    }

    private String pdfBoxVersion() {
        String version = Loader.class.getPackage().getImplementationVersion();
        return version == null || version.isBlank() ? "3.0.4" : version;
    }

    private String property(String name, String defaultValue) {
        String value = System.getProperty(name);
        return value == null || value.isBlank() ? defaultValue : value.strip();
    }

    private int intProperty(String name, int defaultValue) {
        String value = System.getProperty(name);
        if (value == null || value.isBlank()) {
            return defaultValue;
        }
        try {
            return Integer.parseInt(value.strip());
        } catch (NumberFormatException ignored) {
            return defaultValue;
        }
    }

    private long longProperty(String name, long defaultValue) {
        String value = System.getProperty(name);
        if (value == null || value.isBlank()) {
            return defaultValue;
        }
        try {
            return Long.parseLong(value.strip());
        } catch (NumberFormatException ignored) {
            return defaultValue;
        }
    }

    private boolean booleanProperty(String name, boolean defaultValue) {
        String value = System.getProperty(name);
        return value == null || value.isBlank() ? defaultValue : Boolean.parseBoolean(value.strip());
    }

    private String env(String name, String defaultValue) {
        String value = System.getenv(name);
        return value == null || value.isBlank() ? defaultValue : value.strip();
    }

    private int intEnv(String name, int defaultValue) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) {
            return defaultValue;
        }
        try {
            return Integer.parseInt(value.strip());
        } catch (NumberFormatException ignored) {
            return defaultValue;
        }
    }

    private long longEnv(String name, long defaultValue) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) {
            return defaultValue;
        }
        try {
            return Long.parseLong(value.strip());
        } catch (NumberFormatException ignored) {
            return defaultValue;
        }
    }

    private boolean booleanEnv(String name, boolean defaultValue) {
        String value = System.getenv(name);
        return value == null || value.isBlank() ? defaultValue : Boolean.parseBoolean(value.strip());
    }

    record BenchmarkOptions(String variant, boolean autoCrop, int cropPaddingPixels) {
        BenchmarkOptions {
            variant = variant == null || variant.isBlank() ? "baseline" : variant;
            cropPaddingPixels = cropPaddingPixels < 0 ? 60 : cropPaddingPixels;
        }

        static BenchmarkOptions baseline() {
            return new BenchmarkOptions("baseline", false, 60);
        }
    }

    record PageImageCaptureReport(
            int page,
            String originalImage,
            String processedImage,
            String ocrImage,
            String cropStatus,
            int cropX,
            int cropY,
            int cropWidth,
            int cropHeight
    ) {
        static PageImageCaptureReport from(LocalTesseractInvoiceOcrService.PageImageCapture capture) {
            return new PageImageCaptureReport(
                    capture.page(),
                    stringPath(capture.originalImage()),
                    stringPath(capture.processedImage()),
                    stringPath(capture.ocrImage()),
                    capture.cropStatus().name(),
                    capture.cropX(),
                    capture.cropY(),
                    capture.cropWidth(),
                    capture.cropHeight()
            );
        }

        private static String stringPath(Path path) {
            return path == null ? null : path.getFileName().toString();
        }
    }
}
