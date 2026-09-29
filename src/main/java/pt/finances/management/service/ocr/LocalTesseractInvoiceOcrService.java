package pt.finances.management.service.ocr;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.util.FileSystemUtils;
import org.springframework.web.multipart.MultipartFile;
import pt.finances.management.dto.InvoiceOcrResponseDTO;
import pt.finances.management.exception.InvoiceReaderException;
import pt.finances.management.invoice.process.ExternalProcessResult;
import pt.finances.management.invoice.process.ExternalProcessRunner;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Stream;

@Service
public class LocalTesseractInvoiceOcrService implements InvoiceOcrService {

    private static final Logger log = LoggerFactory.getLogger(LocalTesseractInvoiceOcrService.class);
    private static final String DEFAULT_LANGUAGES = "por+eng";
    private static final int DEFAULT_DPI = 300;
    private static final int DEFAULT_MAX_PAGES = 10;
    private static final long DEFAULT_MAX_FILE_SIZE_BYTES = 10 * 1024 * 1024L;
    private static final long DEFAULT_MAX_RENDERED_PAGE_PIXELS = 40_000_000L;

    private final String tesseractCommand;
    private final String languages;
    private final int dpi;
    private final int maxPages;
    private final long maxFileSizeBytes;
    private final long maxRenderedPagePixels;
    private final boolean preserveInterwordSpaces;
    private final Duration timeout;
    private final ExternalProcessRunner processRunner;

    public LocalTesseractInvoiceOcrService(@Value("${invoice.ocr.tesseract-command:tesseract}") String tesseractCommand,
                                           @Value("${invoice.ocr.tesseract-languages:por+eng}") String languages,
                                           @Value("${invoice.ocr.pdf-dpi:300}") int dpi,
                                           @Value("${invoice.ocr.raw-pdf-max-pages:10}") int maxPages,
                                           @Value("${invoice.ocr.raw-max-file-size-bytes:${ai.invoice.max-file-size-bytes:10485760}}") long maxFileSizeBytes,
                                           @Value("${invoice.ocr.raw-max-rendered-page-pixels:40000000}") long maxRenderedPagePixels,
                                           @Value("${invoice.ocr.preserve-interword-spaces:true}") boolean preserveInterwordSpaces,
                                           @Value("${invoice.ocr.timeout-seconds:60}") long timeoutSeconds,
                                           ExternalProcessRunner processRunner) {
        this.tesseractCommand = tesseractCommand == null || tesseractCommand.isBlank() ? "tesseract" : tesseractCommand.strip();
        this.languages = normalizeLanguages(languages);
        this.dpi = normalizeDpi(dpi);
        this.maxPages = maxPages <= 0 ? DEFAULT_MAX_PAGES : maxPages;
        this.maxFileSizeBytes = maxFileSizeBytes <= 0 ? DEFAULT_MAX_FILE_SIZE_BYTES : maxFileSizeBytes;
        this.maxRenderedPagePixels = maxRenderedPagePixels <= 0 ? DEFAULT_MAX_RENDERED_PAGE_PIXELS : maxRenderedPagePixels;
        this.preserveInterwordSpaces = preserveInterwordSpaces;
        this.timeout = Duration.ofSeconds(Math.max(1, timeoutSeconds));
        this.processRunner = processRunner;
    }

    @Override
    public InvoiceOcrResponseDTO extractText(MultipartFile file) {
        byte[] pdfBytes = readAndValidatePdf(file);
        Path jobDirectory = null;
        try {
            jobDirectory = Files.createTempDirectory("invoice-raw-ocr-");
            verifyConfiguredLanguages(jobDirectory);
            InvoiceOcrCaptureResult result = ocrPdf(pdfBytes, jobDirectory, null);
            String text = result.text();
            return new InvoiceOcrResponseDTO(text);
        } catch (InvoiceReaderException exception) {
            log.warn("Invoice OCR request failed: {}", exception.getMessage());
            throw exception;
        } catch (InvalidPasswordException exception) {
            throw new InvoiceReaderException(HttpStatus.BAD_REQUEST, "Encrypted or password-protected PDFs cannot be read", exception);
        } catch (IOException exception) {
            log.warn("Could not read uploaded invoice PDF for OCR: {}", exception.getMessage());
            throw new InvoiceReaderException(HttpStatus.BAD_REQUEST, "Could not read the uploaded PDF", exception);
        } finally {
            if (jobDirectory != null) {
                try {
                    FileSystemUtils.deleteRecursively(jobDirectory);
                } catch (IOException exception) {
                    log.warn("Could not clean up temporary invoice OCR files: {}", exception.getMessage());
                }
            }
        }
    }

    public InvoiceOcrCaptureResult extractTextForBenchmark(Path pdfFile, Path renderedPageDirectory) {
        if (pdfFile == null) {
            throw new InvoiceReaderException(HttpStatus.BAD_REQUEST, "Choose a PDF invoice to run OCR");
        }
        Path jobDirectory = null;
        try {
            byte[] pdfBytes = readAndValidatePdf(pdfFile);
            jobDirectory = Files.createTempDirectory("invoice-raw-ocr-benchmark-");
            verifyConfiguredLanguages(jobDirectory);
            return ocrPdf(pdfBytes, jobDirectory, renderedPageDirectory, InvoiceOcrBenchmarkOptions.none());
        } catch (InvoiceReaderException exception) {
            throw exception;
        } catch (InvalidPasswordException exception) {
            throw new InvoiceReaderException(HttpStatus.BAD_REQUEST, "Encrypted or password-protected PDFs cannot be read", exception);
        } catch (IOException exception) {
            throw new InvoiceReaderException(HttpStatus.BAD_REQUEST, "Could not read the uploaded PDF", exception);
        } finally {
            if (jobDirectory != null) {
                try {
                    FileSystemUtils.deleteRecursively(jobDirectory);
                } catch (IOException exception) {
                    log.warn("Could not clean up temporary benchmark OCR files: {}", exception.getMessage());
                }
            }
        }
    }

    public InvoiceOcrCaptureResult extractTextForBenchmark(Path pdfFile,
                                                           Path renderedPageDirectory,
                                                           InvoiceOcrBenchmarkOptions options) {
        if (pdfFile == null) {
            throw new InvoiceReaderException(HttpStatus.BAD_REQUEST, "Choose a PDF invoice to run OCR");
        }
        Path jobDirectory = null;
        try {
            byte[] pdfBytes = readAndValidatePdf(pdfFile);
            jobDirectory = Files.createTempDirectory("invoice-raw-ocr-benchmark-");
            verifyConfiguredLanguages(jobDirectory);
            return ocrPdf(pdfBytes, jobDirectory, renderedPageDirectory, options);
        } catch (InvoiceReaderException exception) {
            throw exception;
        } catch (InvalidPasswordException exception) {
            throw new InvoiceReaderException(HttpStatus.BAD_REQUEST, "Encrypted or password-protected PDFs cannot be read", exception);
        } catch (IOException exception) {
            throw new InvoiceReaderException(HttpStatus.BAD_REQUEST, "Could not read the uploaded PDF", exception);
        } finally {
            if (jobDirectory != null) {
                try {
                    FileSystemUtils.deleteRecursively(jobDirectory);
                } catch (IOException exception) {
                    log.warn("Could not clean up temporary benchmark OCR files: {}", exception.getMessage());
                }
            }
        }
    }

    public InvoiceOcrConfiguration configuration() {
        return new InvoiceOcrConfiguration(
                tesseractCommand,
                languages,
                dpi,
                maxPages,
                maxFileSizeBytes,
                maxRenderedPagePixels,
                6,
                preserveInterwordSpaces,
                timeout.toSeconds(),
                false
        );
    }

    private byte[] readAndValidatePdf(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new InvoiceReaderException(HttpStatus.BAD_REQUEST, "Choose a PDF invoice to run OCR");
        }
        if (file.getSize() > maxFileSizeBytes) {
            throw new InvoiceReaderException(
                    HttpStatus.PAYLOAD_TOO_LARGE,
                    "Invoice PDF must be %d MB or smaller".formatted(Math.max(1, maxFileSizeBytes / (1024 * 1024)))
            );
        }

        byte[] data;
        try {
            data = file.getBytes();
        } catch (IOException exception) {
            throw new InvoiceReaderException(HttpStatus.BAD_REQUEST, "Could not read the uploaded file", exception);
        }

        if (!isPdf(data)) {
            throw new InvoiceReaderException(HttpStatus.BAD_REQUEST, "Only PDF invoice files are supported for OCR");
        }
        return data;
    }

    private byte[] readAndValidatePdf(Path file) throws IOException {
        if (!Files.isRegularFile(file)) {
            throw new InvoiceReaderException(HttpStatus.BAD_REQUEST, "Choose a PDF invoice to run OCR");
        }
        long size = Files.size(file);
        if (size > maxFileSizeBytes) {
            throw new InvoiceReaderException(
                    HttpStatus.PAYLOAD_TOO_LARGE,
                    "Invoice PDF must be %d MB or smaller".formatted(Math.max(1, maxFileSizeBytes / (1024 * 1024)))
            );
        }

        byte[] data = Files.readAllBytes(file);
        if (!isPdf(data)) {
            throw new InvoiceReaderException(HttpStatus.BAD_REQUEST, "Only PDF invoice files are supported for OCR");
        }
        return data;
    }

    private InvoiceOcrCaptureResult ocrPdf(byte[] pdfBytes, Path jobDirectory, Path renderedPageDirectory) throws IOException {
        return ocrPdf(pdfBytes, jobDirectory, renderedPageDirectory, InvoiceOcrBenchmarkOptions.none());
    }

    private InvoiceOcrCaptureResult ocrPdf(byte[] pdfBytes,
                                           Path jobDirectory,
                                           Path renderedPageDirectory,
                                           InvoiceOcrBenchmarkOptions options) throws IOException {
        InvoiceOcrBenchmarkOptions safeOptions = options == null ? InvoiceOcrBenchmarkOptions.none() : options;
        try (PDDocument document = Loader.loadPDF(pdfBytes)) {
            if (document.isEncrypted()) {
                throw new InvoiceReaderException(HttpStatus.BAD_REQUEST, "Encrypted or password-protected PDFs cannot be read");
            }

            int pageCount = document.getNumberOfPages();
            if (pageCount <= 0) {
                throw new InvoiceReaderException(HttpStatus.BAD_REQUEST, "The uploaded PDF does not contain any pages");
            }
            if (pageCount > maxPages) {
                throw new InvoiceReaderException(
                        HttpStatus.PAYLOAD_TOO_LARGE,
                        "Invoice PDFs are limited to %d page(s) for OCR".formatted(maxPages)
                );
            }

            log.info("Running local invoice OCR for {} PDF page(s) at {} DPI using languages {}", pageCount, dpi, languages);
            PDFRenderer renderer = new PDFRenderer(document);
            StringBuilder combinedText = new StringBuilder();
            List<Path> renderedPageImages = new ArrayList<>();
            List<PageImageCapture> pageCaptures = new ArrayList<>();
            if (renderedPageDirectory != null) {
                Files.createDirectories(renderedPageDirectory);
            }
            for (int pageIndex = 0; pageIndex < pageCount; pageIndex++) {
                int pageNumber = pageIndex + 1;
                BufferedImage image = renderer.renderImageWithDPI(pageIndex, dpi, ImageType.RGB);
                validateRenderedPageSize(image, pageNumber);

                PageImageCapture capture = safeOptions.autoCrop()
                        ? writeCroppedBenchmarkImages(image, pageNumber, renderedPageDirectory == null ? jobDirectory : renderedPageDirectory, safeOptions)
                        : writeOriginalBenchmarkImage(image, pageNumber, renderedPageDirectory == null ? jobDirectory : renderedPageDirectory);
                renderedPageImages.add(capture.ocrImage());
                pageCaptures.add(capture);

                String pageText = runTesseract(capture.ocrImage(), pageNumber, jobDirectory);
                appendPageText(combinedText, pageNumber, pageText);
            }
            return new InvoiceOcrCaptureResult(combinedText.toString().stripTrailing(), pageCount, renderedPageImages, pageCaptures);
        }
    }

    private PageImageCapture writeOriginalBenchmarkImage(BufferedImage image, int pageNumber, Path directory) {
        Path pageImage = directory.resolve("page-%03d.png".formatted(pageNumber));
        writePng(image, pageImage);
        return new PageImageCapture(pageNumber, pageImage, pageImage, pageImage, CropStatus.UNCHANGED, 0, 0, image.getWidth(), image.getHeight());
    }

    private PageImageCapture writeCroppedBenchmarkImages(BufferedImage image,
                                                        int pageNumber,
                                                        Path directory,
                                                        InvoiceOcrBenchmarkOptions options) {
        Path originalImage = directory.resolve("page-%03d-original.png".formatted(pageNumber));
        writePng(image, originalImage);
        CropBox crop = detectCropBox(image, options.cropPaddingPixels());
        if (!crop.shouldCrop(image.getWidth(), image.getHeight())) {
            return new PageImageCapture(pageNumber, originalImage, originalImage, originalImage, crop.status(), crop.x(), crop.y(), crop.width(), crop.height());
        }

        BufferedImage cropped = image.getSubimage(crop.x(), crop.y(), crop.width(), crop.height());
        Path croppedImage = directory.resolve("page-%03d-cropped.png".formatted(pageNumber));
        writePng(cropped, croppedImage);
        return new PageImageCapture(pageNumber, originalImage, croppedImage, croppedImage, crop.status(), crop.x(), crop.y(), crop.width(), crop.height());
    }

    private void writePng(BufferedImage image, Path path) {
        try {
            if (!ImageIO.write(image, "png", path.toFile())) {
                throw new InvoiceReaderException(HttpStatus.SERVICE_UNAVAILABLE, "Could not render PDF page for OCR");
            }
        } catch (IOException exception) {
            throw new InvoiceReaderException(HttpStatus.SERVICE_UNAVAILABLE, "Could not render PDF page for OCR", exception);
        }
    }

    CropBox detectCropBox(BufferedImage image, int paddingPixels) {
        int width = image.getWidth();
        int height = image.getHeight();
        int minColumnPixels = Math.max(3, height / 900);
        int minRowPixels = Math.max(3, width / 900);
        int minX = width;
        int minY = height;
        int maxX = -1;
        int maxY = -1;

        for (int x = 0; x < width; x++) {
            int darkPixels = 0;
            for (int y = 0; y < height; y++) {
                if (isContentPixel(image.getRGB(x, y))) {
                    darkPixels++;
                }
            }
            if (darkPixels >= minColumnPixels) {
                minX = Math.min(minX, x);
                maxX = Math.max(maxX, x);
            }
        }

        for (int y = 0; y < height; y++) {
            int darkPixels = 0;
            for (int x = 0; x < width; x++) {
                if (isContentPixel(image.getRGB(x, y))) {
                    darkPixels++;
                }
            }
            if (darkPixels >= minRowPixels) {
                minY = Math.min(minY, y);
                maxY = Math.max(maxY, y);
            }
        }

        if (maxX < minX || maxY < minY) {
            return new CropBox(0, 0, width, height, CropStatus.FALLBACK);
        }

        int padding = Math.max(0, paddingPixels);
        int x = Math.max(0, minX - padding);
        int y = Math.max(0, minY - padding);
        int right = Math.min(width - 1, maxX + padding);
        int bottom = Math.min(height - 1, maxY + padding);
        int cropWidth = right - x + 1;
        int cropHeight = bottom - y + 1;
        long cropPixels = cropWidth * (long) cropHeight;
        long originalPixels = width * (long) height;
        if (cropWidth < 100 || cropHeight < 100 || cropPixels < originalPixels / 100) {
            return new CropBox(0, 0, width, height, CropStatus.FALLBACK);
        }
        if (cropWidth >= width * 0.95 && cropHeight >= height * 0.95) {
            return new CropBox(0, 0, width, height, CropStatus.UNCHANGED);
        }
        return new CropBox(x, y, cropWidth, cropHeight, CropStatus.CROPPED);
    }

    private boolean isContentPixel(int rgb) {
        int red = (rgb >> 16) & 0xff;
        int green = (rgb >> 8) & 0xff;
        int blue = rgb & 0xff;
        int luminance = (red * 299 + green * 587 + blue * 114) / 1000;
        return luminance < 245;
    }

    private void validateRenderedPageSize(BufferedImage image, int pageNumber) {
        long pixels = image.getWidth() * (long) image.getHeight();
        if (pixels > maxRenderedPagePixels) {
            throw new InvoiceReaderException(
                    HttpStatus.PAYLOAD_TOO_LARGE,
                    "PDF page %d is too large to OCR safely".formatted(pageNumber)
            );
        }
    }

    private String runTesseract(Path imageFile, int pageNumber, Path jobDirectory) {
        Path outputBase = jobDirectory.resolve("ocr-page-%03d".formatted(pageNumber));
        ExternalProcessResult result = processRunner.run(tesseractCommand(imageFile, outputBase), timeout, jobDirectory);
        if (result.timedOut()) {
            throw new InvoiceReaderException(HttpStatus.GATEWAY_TIMEOUT, "OCR timed out while processing page %d".formatted(pageNumber));
        }
        if (result.startFailure() != null) {
            throw new InvoiceReaderException(HttpStatus.SERVICE_UNAVAILABLE, "Tesseract is not installed or is not available on PATH");
        }
        if (!result.succeeded()) {
            String output = result.combinedOutput();
            log.warn("Tesseract OCR failed for invoice page {}: {}", pageNumber, summarizeProcessOutput(output));
            if (looksLikeMissingLanguageData(output)) {
                throw new InvoiceReaderException(
                        HttpStatus.SERVICE_UNAVAILABLE,
                        "Tesseract language data is missing for configured OCR language: " + languages
                );
            }
            throw new InvoiceReaderException(HttpStatus.SERVICE_UNAVAILABLE, "Tesseract OCR failed while processing page %d".formatted(pageNumber));
        }

        try {
            return Files.readString(outputBase.resolveSibling(outputBase.getFileName() + ".txt"));
        } catch (IOException exception) {
            throw new InvoiceReaderException(HttpStatus.SERVICE_UNAVAILABLE, "Could not read Tesseract OCR output", exception);
        }
    }

    private List<String> tesseractCommand(Path imageFile, Path outputBase) {
        List<String> command = new ArrayList<>(List.of(
                tesseractCommand,
                imageFile.toString(),
                outputBase.toString(),
                "-l",
                languages,
                "--psm",
                "6"
        ));
        if (preserveInterwordSpaces) {
            command.add("-c");
            command.add("preserve_interword_spaces=1");
        }
        command.add("txt");
        return command;
    }

    private void verifyConfiguredLanguages(Path jobDirectory) {
        ExternalProcessResult result = processRunner.run(List.of(tesseractCommand, "--list-langs"), Duration.ofSeconds(10), jobDirectory);
        if (result.timedOut()) {
            throw new InvoiceReaderException(HttpStatus.SERVICE_UNAVAILABLE, "Tesseract language check timed out");
        }
        if (result.startFailure() != null) {
            throw new InvoiceReaderException(HttpStatus.SERVICE_UNAVAILABLE, "Tesseract is not installed or is not available on PATH");
        }
        if (!result.succeeded()) {
            throw new InvoiceReaderException(HttpStatus.SERVICE_UNAVAILABLE, "Could not verify installed Tesseract languages");
        }

        Set<String> installed = installedLanguages(result.stdout());
        List<String> missing = splitLanguages(languages).stream()
                .filter(language -> !installed.contains(language))
                .toList();
        if (!missing.isEmpty()) {
            throw new InvoiceReaderException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Tesseract language data is not installed for: " + String.join(", ", missing)
            );
        }
    }

    private Set<String> installedLanguages(String output) {
        Set<String> installed = new HashSet<>();
        for (String line : output.split("\\R")) {
            String value = line.strip();
            if (value.isBlank() || value.toLowerCase(Locale.ROOT).startsWith("list of available")) {
                continue;
            }
            installed.add(value);
        }
        return installed;
    }

    private void appendPageText(StringBuilder combinedText, int pageNumber, String pageText) {
        if (!combinedText.isEmpty()) {
            combinedText.append(System.lineSeparator()).append(System.lineSeparator());
        }
        combinedText.append("--- Page ").append(pageNumber).append(" ---")
                .append(System.lineSeparator())
                .append(System.lineSeparator())
                .append(pageText == null ? "" : pageText.stripTrailing());
    }

    private boolean isPdf(byte[] data) {
        return data != null
                && data.length >= 5
                && data[0] == 0x25
                && data[1] == 0x50
                && data[2] == 0x44
                && data[3] == 0x46
                && data[4] == 0x2d;
    }

    private String normalizeLanguages(String configuredLanguages) {
        List<String> parsed = splitLanguages(configuredLanguages);
        return parsed.isEmpty() ? DEFAULT_LANGUAGES : String.join("+", parsed);
    }

    private List<String> splitLanguages(String configuredLanguages) {
        if (configuredLanguages == null || configuredLanguages.isBlank()) {
            return List.of();
        }
        return Stream.of(configuredLanguages.split("\\+"))
                .map(String::strip)
                .filter(value -> !value.isBlank())
                .distinct()
                .toList();
    }

    private int normalizeDpi(int configuredDpi) {
        if (configuredDpi <= 0) {
            return DEFAULT_DPI;
        }
        return Math.max(150, Math.min(400, configuredDpi));
    }

    private boolean looksLikeMissingLanguageData(String output) {
        String normalized = output == null ? "" : output.toLowerCase(Locale.ROOT);
        return normalized.contains("error opening data file")
                || normalized.contains("failed loading language")
                || normalized.contains("could not initialize tesseract");
    }

    private String summarizeProcessOutput(String output) {
        if (output == null || output.isBlank()) {
            return "";
        }
        String summarized = output.strip().replaceAll("\\s+", " ");
        return summarized.length() <= 500 ? summarized : summarized.substring(0, 500);
    }

    public record InvoiceOcrCaptureResult(
            String text,
            int pages,
            List<Path> renderedPageImages,
            List<PageImageCapture> pageCaptures
    ) {
        public InvoiceOcrCaptureResult {
            text = text == null ? "" : text;
            renderedPageImages = renderedPageImages == null ? List.of() : List.copyOf(renderedPageImages);
            pageCaptures = pageCaptures == null ? List.of() : List.copyOf(pageCaptures);
        }

        public InvoiceOcrCaptureResult(String text, int pages, List<Path> renderedPageImages) {
            this(text, pages, renderedPageImages, List.of());
        }
    }

    public record PageImageCapture(
            int page,
            Path originalImage,
            Path processedImage,
            Path ocrImage,
            CropStatus cropStatus,
            int cropX,
            int cropY,
            int cropWidth,
            int cropHeight
    ) {
    }

    public enum CropStatus {
        CROPPED,
        UNCHANGED,
        FALLBACK
    }

    public record InvoiceOcrBenchmarkOptions(
            boolean autoCrop,
            int cropPaddingPixels
    ) {
        private static final int DEFAULT_CROP_PADDING_PIXELS = 60;

        public InvoiceOcrBenchmarkOptions {
            cropPaddingPixels = cropPaddingPixels < 0 ? DEFAULT_CROP_PADDING_PIXELS : cropPaddingPixels;
        }

        public static InvoiceOcrBenchmarkOptions none() {
            return new InvoiceOcrBenchmarkOptions(false, DEFAULT_CROP_PADDING_PIXELS);
        }
    }

    record CropBox(int x, int y, int width, int height, CropStatus status) {
        private boolean shouldCrop(int originalWidth, int originalHeight) {
            return status == CropStatus.CROPPED && (width < originalWidth || height < originalHeight);
        }
    }

    public record InvoiceOcrConfiguration(
            String tesseractCommand,
            String languages,
            int dpi,
            int maxPages,
            long maxFileSizeBytes,
            long maxRenderedPagePixels,
            int pageSegmentationMode,
            boolean preserveInterwordSpaces,
            long timeoutSeconds,
            boolean preprocessingEnabled
    ) {
    }
}
