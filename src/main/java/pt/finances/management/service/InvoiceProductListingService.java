package pt.finances.management.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import pt.finances.management.invoice.model.EvidenceSource;
import pt.finances.management.invoice.model.ExtractionMetadata;
import pt.finances.management.invoice.model.ExtractionWarning;
import pt.finances.management.invoice.model.InvoiceExtractionResult;
import pt.finances.management.invoice.model.PageEvidence;
import pt.finances.management.invoice.model.TextToken;
import pt.finances.management.invoice.model.VisualLine;
import pt.finances.management.invoice.model.WarningCode;
import pt.finances.management.invoice.model.WarningSeverity;
import pt.finances.management.invoice.ocr.ExifOrientation;
import pt.finances.management.invoice.ocr.NormalizedPhoto;
import pt.finances.management.invoice.ocr.OcrAttempt;
import pt.finances.management.invoice.ocr.OcrAttemptEvidence;
import pt.finances.management.invoice.ocr.OcrAttemptScorer;
import pt.finances.management.invoice.ocr.OcrAttemptSummary;
import pt.finances.management.invoice.ocr.OcrDiagnostics;
import pt.finances.management.invoice.ocr.OcrImagePreprocessor;
import pt.finances.management.invoice.ocr.OcrPreprocessingStrategy;
import pt.finances.management.invoice.ocr.OcrRegion;
import pt.finances.management.invoice.ocr.PageImage;
import pt.finances.management.invoice.ocr.PreprocessedImage;
import pt.finances.management.invoice.ocr.RegionOcrOptions;
import pt.finances.management.invoice.ocr.ReceiptPhotoNormalizer;
import pt.finances.management.invoice.ocr.RegionPurpose;
import pt.finances.management.invoice.ocr.SemanticOcrRegionPlanner;
import pt.finances.management.invoice.ocr.TesseractTsvParser;
import pt.finances.management.invoice.ocr.TsvEvidence;
import pt.finances.management.invoice.parser.ExtractionInput;
import pt.finances.management.invoice.parser.InvoiceExtractionParser;
import pt.finances.management.invoice.process.ExternalProcessResult;
import pt.finances.management.invoice.process.ExternalProcessRunner;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

@Service
public class InvoiceProductListingService {

    private static final long MAX_UPLOAD_BYTES = 20 * 1024 * 1024;
    private static final String DEFAULT_TESSERACT_LANGUAGES = "por+eng";
    private static final int DEFAULT_PDF_DPI = 300;
    private static final int DEFAULT_MAX_ATTEMPTS_PER_PAGE = 4;
    private static final double DEFAULT_FAST_PATH_MIN_QUALITY = 0.82;
    private static final int DEFAULT_CROP_PADDING_PIXELS = 50;
    private static final int DEFAULT_SEMANTIC_REGION_OCR_MAX_ATTEMPTS = 8;
    private static final int DEFAULT_SEMANTIC_REGION_OCR_PADDING_PIXELS = 18;
    private static final int DEFAULT_SEMANTIC_REGION_OCR_PDF_DPI = 500;
    private static final double DEFAULT_SEMANTIC_REGION_OCR_SCALE_FACTOR = 2.0;
    private static final double DEFAULT_SEMANTIC_REGION_OCR_STOP_QUALITY = 0.88;

    private final String tesseractCommand;
    private final String tesseractLanguages;
    private final String pdfToTextCommand;
    private final String pdfToPpmCommand;
    private final int pdfOcrMaxPages;
    private final int pdfDpi;
    private final List<Integer> psmCandidates;
    private final List<OcrPreprocessingStrategy> preprocessingStrategies;
    private final String configuredLanguageCandidates;
    private final int maxAttemptsPerPage;
    private final double fastPathMinQuality;
    private final int cropPaddingPixels;
    private final boolean semanticRegionOcrEnabled;
    private final int semanticRegionOcrMaxAttempts;
    private final int semanticRegionOcrPaddingPixels;
    private final int semanticRegionOcrPdfDpi;
    private final double semanticRegionOcrScaleFactor;
    private final double semanticRegionOcrStopQuality;
    private final boolean preserveInterwordSpaces;
    private final Duration toolTimeout;
    private final String documentLanguage;
    private final ExternalProcessRunner processRunner;
    private final InvoiceExtractionParser parser;
    private final TesseractTsvParser tsvParser;
    private final OcrImagePreprocessor imagePreprocessor;
    private final ReceiptPhotoNormalizer photoNormalizer;
    private final OcrAttemptScorer attemptScorer;
    private final SemanticOcrRegionPlanner semanticRegionPlanner;

    @Autowired
    public InvoiceProductListingService(@Value("${invoice.ocr.tesseract-command:tesseract}") String tesseractCommand,
                                        @Value("${invoice.ocr.tesseract-languages:por+eng}") String tesseractLanguages,
                                        @Value("${invoice.ocr.pdftotext-command:pdftotext}") String pdfToTextCommand,
                                        @Value("${invoice.ocr.pdftoppm-command:pdftoppm}") String pdfToPpmCommand,
                                        @Value("${invoice.ocr.pdf-max-pages:3}") int pdfOcrMaxPages,
                                        @Value("${invoice.ocr.pdf-dpi:300}") int pdfDpi,
                                        @Value("${invoice.ocr.psm-candidates:4,6}") String psmCandidates,
                                        @Value("${invoice.ocr.preprocessing-strategies:ORIGINAL,GRAYSCALE,HIGH_CONTRAST}") String preprocessingStrategies,
                                        @Value("${invoice.ocr.language-candidates:}") String languageCandidates,
                                        @Value("${invoice.ocr.max-attempts-per-page:4}") int maxAttemptsPerPage,
                                        @Value("${invoice.ocr.fast-path-min-quality:0.82}") double fastPathMinQuality,
                                        @Value("${invoice.ocr.crop-padding-pixels:50}") int cropPaddingPixels,
                                        @Value("${invoice.ocr.semantic-regions.enabled:true}") boolean semanticRegionOcrEnabled,
                                        @Value("${invoice.ocr.semantic-regions.max-attempts:8}") int semanticRegionOcrMaxAttempts,
                                        @Value("${invoice.ocr.semantic-regions.padding-pixels:18}") int semanticRegionOcrPaddingPixels,
                                        @Value("${invoice.ocr.semantic-regions.pdf-dpi:500}") int semanticRegionOcrPdfDpi,
                                        @Value("${invoice.ocr.semantic-regions.scale-factor:2.0}") double semanticRegionOcrScaleFactor,
                                        @Value("${invoice.ocr.semantic-regions.stop-quality:0.88}") double semanticRegionOcrStopQuality,
                                        @Value("${invoice.ocr.preserve-interword-spaces:true}") boolean preserveInterwordSpaces,
                                        @Value("${invoice.ocr.timeout-seconds:60}") long timeoutSeconds,
                                        @Value("${invoice.extraction.document-language:pt-PT}") String documentLanguage,
                                        ExternalProcessRunner processRunner) {
        this.tesseractCommand = tesseractCommand;
        this.tesseractLanguages = normalizeConfiguredLanguages(tesseractLanguages);
        this.pdfToTextCommand = pdfToTextCommand;
        this.pdfToPpmCommand = pdfToPpmCommand;
        this.pdfOcrMaxPages = pdfOcrMaxPages;
        this.pdfDpi = normalizePdfDpi(pdfDpi);
        this.psmCandidates = normalizePsmCandidates(psmCandidates);
        this.preprocessingStrategies = normalizePreprocessingStrategies(preprocessingStrategies);
        this.configuredLanguageCandidates = languageCandidates == null ? "" : languageCandidates.strip();
        this.maxAttemptsPerPage = Math.max(1, maxAttemptsPerPage);
        this.fastPathMinQuality = clamp(fastPathMinQuality);
        this.cropPaddingPixels = Math.max(0, cropPaddingPixels);
        this.semanticRegionOcrEnabled = semanticRegionOcrEnabled;
        this.semanticRegionOcrMaxAttempts = Math.max(0, semanticRegionOcrMaxAttempts);
        this.semanticRegionOcrPaddingPixels = Math.max(0, semanticRegionOcrPaddingPixels);
        this.semanticRegionOcrPdfDpi = normalizeSemanticRegionOcrPdfDpi(semanticRegionOcrPdfDpi);
        this.semanticRegionOcrScaleFactor = normalizeScaleFactor(semanticRegionOcrScaleFactor);
        this.semanticRegionOcrStopQuality = clamp(semanticRegionOcrStopQuality);
        this.preserveInterwordSpaces = preserveInterwordSpaces;
        this.toolTimeout = Duration.ofSeconds(timeoutSeconds);
        this.documentLanguage = documentLanguage;
        this.processRunner = processRunner;
        this.parser = new InvoiceExtractionParser();
        this.tsvParser = new TesseractTsvParser();
        this.imagePreprocessor = new OcrImagePreprocessor();
        this.photoNormalizer = new ReceiptPhotoNormalizer();
        this.attemptScorer = new OcrAttemptScorer();
        this.semanticRegionPlanner = new SemanticOcrRegionPlanner();
    }

    public InvoiceProductListingService(String tesseractCommand,
                                        String tesseractLanguages,
                                        String pdfToTextCommand,
                                        String pdfToPpmCommand,
                                        int pdfOcrMaxPages,
                                        int pdfDpi,
                                        String psmCandidates,
                                        String preprocessingStrategies,
                                        String languageCandidates,
                                        int maxAttemptsPerPage,
                                        double fastPathMinQuality,
                                        int cropPaddingPixels,
                                        boolean preserveInterwordSpaces,
                                        long timeoutSeconds,
                                        String documentLanguage,
                                        ExternalProcessRunner processRunner) {
        this(
                tesseractCommand,
                tesseractLanguages,
                pdfToTextCommand,
                pdfToPpmCommand,
                pdfOcrMaxPages,
                pdfDpi,
                psmCandidates,
                preprocessingStrategies,
                languageCandidates,
                maxAttemptsPerPage,
                fastPathMinQuality,
                cropPaddingPixels,
                true,
                DEFAULT_SEMANTIC_REGION_OCR_MAX_ATTEMPTS,
                DEFAULT_SEMANTIC_REGION_OCR_PADDING_PIXELS,
                DEFAULT_SEMANTIC_REGION_OCR_PDF_DPI,
                DEFAULT_SEMANTIC_REGION_OCR_SCALE_FACTOR,
                DEFAULT_SEMANTIC_REGION_OCR_STOP_QUALITY,
                preserveInterwordSpaces,
                timeoutSeconds,
                documentLanguage,
                processRunner
        );
    }

    public InvoiceExtractionResult extractProductListing(MultipartFile file) {
        String detectedContentType = validateUpload(file);
        Path jobDirectory = null;

        try {
            jobDirectory = Files.createTempDirectory("invoice-extraction-");
            Path uploadedFile = jobDirectory.resolve("upload" + extensionFor(detectedContentType));
            file.transferTo(uploadedFile);

            Map<String, String> toolVersions = toolVersions(jobDirectory);
            ExtractionDocumentText extracted = UploadedFileTypes.PDF.equals(detectedContentType)
                    ? extractPdf(uploadedFile, jobDirectory, toolVersions)
                    : extractImage(uploadedFile, jobDirectory, toolVersions, detectedContentType);
            InvoiceExtractionResult firstPass = parse(extracted);
            if (!semanticRegionOcrEnabled
                    || extracted.primarySource() != EvidenceSource.OCR
                    || extracted.pageImages().isEmpty()
                    || semanticRegionOcrMaxAttempts <= 0) {
                return firstPass;
            }
            ExtractionDocumentText enriched = targetedRegionOcr(extracted, firstPass, jobDirectory);
            if (enriched.ocrAttempts().size() == extracted.ocrAttempts().size()) {
                return firstPass;
            }
            return parse(enriched);
        } catch (IOException ex) {
            throw new IllegalStateException("Could not process invoice file", ex);
        } finally {
            if (jobDirectory != null) {
                deleteDirectory(jobDirectory);
            }
        }
    }

    private InvoiceExtractionResult parse(ExtractionDocumentText extracted) {
        return parser.parse(new ExtractionInput(
                extracted.rawText(),
                extracted.primarySource(),
                extracted.pages(),
                extracted.tokens(),
                extracted.visualLines(),
                documentLanguage,
                extracted.metadata(),
                extracted.ocrAttempts(),
                extracted.warnings()
        ));
    }

    InvoiceExtractionResult parseProductListing(String text) {
        ExtractionMetadata metadata = new ExtractionMetadata(
                InvoiceExtractionParser.SCHEMA_VERSION,
                "text/plain",
                null,
                null,
                Map.of(),
                List.of(EvidenceSource.NATIVE_PDF_TEXT.name()),
                List.of("Parsed from supplied text fixture")
        );
        return parser.parse(new ExtractionInput(
                text,
                EvidenceSource.NATIVE_PDF_TEXT,
                List.of(),
                List.of(),
                List.of(),
                documentLanguage,
                metadata,
                List.of(),
                List.of()
        ));
    }

    private ExtractionDocumentText extractPdf(Path pdfFile, Path jobDirectory, Map<String, String> toolVersions) throws IOException {
        List<ExtractionWarning> warnings = new ArrayList<>();
        List<String> diagnostics = new ArrayList<>();
        ExternalProcessResult embeddedTextResult = runRequired(
                List.of(pdfToTextCommand, "-layout", pdfFile.toString(), "-"),
                "pdftotext",
                jobDirectory
        );
        addDiagnostics(diagnostics, "pdftotext", embeddedTextResult);

        if (!embeddedTextResult.stdout().isBlank()) {
            ExtractionMetadata metadata = new ExtractionMetadata(
                    InvoiceExtractionParser.SCHEMA_VERSION,
                    MediaType.APPLICATION_PDF_VALUE,
                    null,
                    null,
                    toolVersions,
                    List.of(EvidenceSource.NATIVE_PDF_TEXT.name()),
                    diagnostics
            );
            return new ExtractionDocumentText(
                    embeddedTextResult.stdout(),
                    EvidenceSource.NATIVE_PDF_TEXT,
                    List.of(),
                    List.of(),
                    List.of(),
                    metadata,
                    List.of(),
                    warnings,
                    List.of(),
                    pdfFile
            );
        }

        warnings.add(new ExtractionWarning(
                WarningCode.NO_EMBEDDED_PDF_TEXT,
                WarningSeverity.INFO,
                "/evidence/rawText",
                "No embedded PDF text was found; OCR was used.",
                List.of(),
                "Review OCR evidence and confidence"
        ));
        return extractScannedPdf(pdfFile, jobDirectory, warnings, diagnostics, toolVersions);
    }

    private ExtractionDocumentText extractScannedPdf(Path pdfFile,
                                                    Path jobDirectory,
                                                    List<ExtractionWarning> warnings,
                                                    List<String> diagnostics,
                                                    Map<String, String> toolVersions) throws IOException {
        Path pagesDirectory = Files.createDirectory(jobDirectory.resolve("pages"));
        Path pagePrefix = pagesDirectory.resolve("page");
        int maxPages = Math.max(1, pdfOcrMaxPages);
        diagnostics.add("PDF render dpi=%d".formatted(pdfDpi));
        ExternalProcessResult result = runRequired(
                List.of(
                        pdfToPpmCommand,
                        "-r",
                        String.valueOf(pdfDpi),
                        "-f",
                        "1",
                        "-l",
                        String.valueOf(maxPages),
                        pdfFile.toString(),
                        pagePrefix.toString()
                ),
                "pdftoppm",
                jobDirectory
        );
        addDiagnostics(diagnostics, "pdftoppm", result);

        List<Path> pageImages;
        try (Stream<Path> stream = Files.list(pagesDirectory)) {
            pageImages = stream
                    .filter(path -> path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".ppm"))
                    .sorted()
                    .toList();
        }
        if (pageImages.isEmpty()) {
            throw new IllegalStateException("pdftoppm did not create page images for OCR");
        }
        if (pageImages.size() == maxPages) {
            diagnostics.add("PDF OCR limited to first %d page(s)".formatted(maxPages));
        }

        TesseractLanguageSelection languageSelection = resolveTesseractLanguages(jobDirectory, warnings, diagnostics);
        List<OcrAttemptSummary> attemptSummaries = new ArrayList<>();
        List<String> selectedAttemptIds = new ArrayList<>();
        List<String> selectedLanguages = new ArrayList<>();
        StringBuilder rawText = new StringBuilder();
        List<PageEvidence> pages = new ArrayList<>();
        List<TextToken> tokens = new ArrayList<>();
        List<VisualLine> visualLines = new ArrayList<>();
        List<OcrAttemptEvidence> ocrAttempts = new ArrayList<>();
        List<PageImage> pageImageMetadata = new ArrayList<>();
        int pageNumber = 1;
        for (Path pageImage : pageImages) {
            pageImageMetadata.add(imagePreprocessor.pageImage(pageImage, pageNumber, pdfDpi));
            OcrPageEvidence pageEvidence = ocrImage(
                    pageImage,
                    pageNumber,
                    languageSelection,
                    jobDirectory,
                    warnings,
                    diagnostics,
                    attemptSummaries
            );
            selectedAttemptIds.add(pageEvidence.selectedAttemptId());
            selectedLanguages.add(pageEvidence.effectiveLanguages());
            rawText.append(pageEvidence.rawText()).append(System.lineSeparator());
            pages.addAll(pageEvidence.pages());
            tokens.addAll(pageEvidence.tokens());
            visualLines.addAll(pageEvidence.visualLines());
            ocrAttempts.addAll(pageEvidence.attempts());
            pageNumber++;
        }
        if (rawText.toString().isBlank()) {
            throw new IllegalStateException("The PDF looks scanned, but OCR did not extract any text from its page images");
        }

        ExtractionMetadata metadata = new ExtractionMetadata(
                InvoiceExtractionParser.SCHEMA_VERSION,
                MediaType.APPLICATION_PDF_VALUE,
                tesseractLanguages,
                selectedLanguages.stream().distinct().collect(java.util.stream.Collectors.joining(",")),
                toolVersions,
                List.of(EvidenceSource.OCR.name()),
                diagnostics,
                new OcrDiagnostics(
                        selectedAttemptIds,
                        attemptSummaries,
                        pdfDpi,
                        languageSelection.requestedCandidates(),
                        languageSelection.effectiveCandidates(),
                        languageSelection.installedLanguages()
                )
        );
        return new ExtractionDocumentText(
                rawText.toString(),
                EvidenceSource.OCR,
                pages,
                tokens,
                visualLines,
                metadata,
                ocrAttempts,
                warnings,
                pageImageMetadata,
                pdfFile
        );
    }

    private ExtractionDocumentText extractImage(Path imageFile,
                                                Path jobDirectory,
                                                Map<String, String> toolVersions,
                                                String contentType) throws IOException {
        List<ExtractionWarning> warnings = new ArrayList<>();
        List<String> diagnostics = new ArrayList<>();
        Path ocrImageFile = preparedPhoto(imageFile, jobDirectory, diagnostics);
        PageImage pageImage = safePageImage(ocrImageFile, 1, null, diagnostics);
        TesseractLanguageSelection languageSelection = resolveTesseractLanguages(jobDirectory, warnings, diagnostics);
        List<OcrAttemptSummary> attemptSummaries = new ArrayList<>();
        OcrPageEvidence pageEvidence = ocrImage(
                ocrImageFile,
                1,
                languageSelection,
                jobDirectory,
                warnings,
                diagnostics,
                attemptSummaries
        );
        ExtractionMetadata metadata = new ExtractionMetadata(
                InvoiceExtractionParser.SCHEMA_VERSION,
                contentType,
                tesseractLanguages,
                pageEvidence.effectiveLanguages(),
                toolVersions,
                List.of(EvidenceSource.OCR.name()),
                diagnostics,
                new OcrDiagnostics(
                        List.of(pageEvidence.selectedAttemptId()),
                        attemptSummaries,
                        null,
                        languageSelection.requestedCandidates(),
                        languageSelection.effectiveCandidates(),
                        languageSelection.installedLanguages()
                )
        );
        return new ExtractionDocumentText(
                pageEvidence.rawText(),
                EvidenceSource.OCR,
                pageEvidence.pages(),
                pageEvidence.tokens(),
                pageEvidence.visualLines(),
                metadata,
                pageEvidence.attempts(),
                warnings,
                List.of(pageImage),
                ocrImageFile
        );
    }

    /**
     * The photo turned upright, cropped to the receipt and straightened, with even light (#113), written next to the
     * upload; the upload itself when it can't be decoded or prepared, so OCR still gets its chance.
     */
    private Path preparedPhoto(Path imageFile, Path jobDirectory, List<String> diagnostics) {
        try {
            byte[] bytes = Files.readAllBytes(imageFile);
            BufferedImage photo = ImageIO.read(new ByteArrayInputStream(bytes));
            if (photo == null) {
                diagnostics.add("photo: not prepared, the image could not be decoded");
                return imageFile;
            }
            NormalizedPhoto prepared = photoNormalizer.normalize(photo, ExifOrientation.read(bytes));
            Path preparedFile = jobDirectory.resolve("photo-normalized.png");
            ImageIO.write(prepared.image(), "png", preparedFile.toFile());
            prepared.steps().forEach(step -> diagnostics.add("photo: " + step));
            return preparedFile;
        } catch (IOException | RuntimeException exception) {
            diagnostics.add("photo: not prepared, " + exception.getMessage());
            return imageFile;
        }
    }

    private ExtractionDocumentText targetedRegionOcr(ExtractionDocumentText extracted,
                                                     InvoiceExtractionResult firstPass,
                                                     Path jobDirectory) {
        List<OcrRegion> regions = semanticRegionPlanner.plan(firstPass, semanticRegionOcrMaxAttempts);
        if (regions.isEmpty()) {
            return extracted;
        }

        Map<Integer, PageImage> pageImages = pageImagesByPage(extracted.pageImages());
        Map<Integer, PageImage> highResolutionPageCache = new HashMap<>();
        List<String> diagnostics = new ArrayList<>(extracted.metadata().diagnostics());
        List<OcrAttemptSummary> summaries = new ArrayList<>(extracted.metadata().ocr() == null
                ? List.of()
                : extracted.metadata().ocr().attempts());
        List<OcrAttemptEvidence> attempts = new ArrayList<>(extracted.ocrAttempts());
        Set<String> attemptedKeys = new HashSet<>();
        AtomicInteger attemptIndex = new AtomicInteger(1);
        int remainingAttempts = semanticRegionOcrMaxAttempts;
        String languages = extracted.metadata().effectiveOcrLanguages() == null || extracted.metadata().effectiveOcrLanguages().isBlank()
                ? tesseractLanguages
                : extracted.metadata().effectiveOcrLanguages().split(",")[0].strip();

        diagnostics.add("semantic roi ocr planned regions=%d maxAttempts=%d".formatted(regions.size(), semanticRegionOcrMaxAttempts));
        for (OcrRegion region : regions) {
            if (remainingAttempts <= 0) {
                diagnostics.add("semantic roi ocr stopped: attempt budget exhausted");
                break;
            }
            PageImage pageImage = semanticPageImage(extracted, region, pageImages, highResolutionPageCache, jobDirectory, diagnostics);
            if (pageImage == null) {
                diagnostics.add("semantic roi ocr skipped %s: page image unavailable".formatted(region.id()));
                continue;
            }

            RegionOcrOptions options = regionOptions(region);
            Path regionDirectory;
            try {
                regionDirectory = Files.createDirectories(jobDirectory.resolve("semantic-roi").resolve(region.id()));
                List<PreprocessedImage> crops = imagePreprocessor.preprocessRegion(
                        pageImage,
                        region,
                        options,
                        regionDirectory.resolve("crops")
                );
                boolean acceptedStrongAttempt = false;
                for (int psm : options.pageSegmentationModes()) {
                    for (PreprocessedImage crop : crops) {
                        if (remainingAttempts <= 0 || acceptedStrongAttempt) {
                            break;
                        }
                        String key = "%s|%s|psm=%d|lang=%s|numeric=%s".formatted(
                                region.id(),
                                crop.imageFile().toAbsolutePath().normalize(),
                                psm,
                                languages,
                                options.numericWhitelist()
                        );
                        if (!attemptedKeys.add(key)) {
                            continue;
                        }
                        OcrAttempt attempt = runOcrAttempt(
                                "roi-p%02d-%04d".formatted(region.page(), attemptIndex.getAndIncrement()),
                                region.page(),
                                crop,
                                psm,
                                languages,
                                regionDirectory,
                                jobDirectory,
                                region,
                                options.numericWhitelist()
                        );
                        remainingAttempts--;
                        recordAttempt(attempt, new ArrayList<>(), summaries, diagnostics, new HashSet<>());
                        if (attempt.succeeded() && (!attempt.rawText().isBlank() || !attempt.visualLines().isEmpty())) {
                            attempts.add(attemptEvidence(attempt, ""));
                        }
                        if (attempt.succeeded() && attempt.qualityScore() >= semanticRegionOcrStopQuality) {
                            diagnostics.add("semantic roi ocr accepted %s for %s quality=%.4f".formatted(
                                    attempt.id(),
                                    region.id(),
                                    attempt.qualityScore()
                            ));
                            acceptedStrongAttempt = true;
                        }
                    }
                    if (acceptedStrongAttempt || remainingAttempts <= 0) {
                        break;
                    }
                }
            } catch (IOException ex) {
                diagnostics.add("semantic roi ocr skipped %s: %s".formatted(region.id(), ex.getMessage()));
            }
        }

        if (attempts.size() == extracted.ocrAttempts().size()) {
            return extracted;
        }
        return new ExtractionDocumentText(
                extracted.rawText(),
                extracted.primarySource(),
                extracted.pages(),
                extracted.tokens(),
                extracted.visualLines(),
                metadataWithDiagnostics(extracted.metadata(), diagnostics, summaries),
                attempts,
                extracted.warnings(),
                extracted.pageImages(),
                extracted.sourceFile()
        );
    }

    private Map<Integer, PageImage> pageImagesByPage(List<PageImage> images) {
        Map<Integer, PageImage> byPage = new HashMap<>();
        for (PageImage image : images == null ? List.<PageImage>of() : images) {
            byPage.put(image.page(), image);
        }
        return byPage;
    }

    private PageImage safePageImage(Path imageFile, int page, Integer dpi, List<String> diagnostics) {
        try {
            return imagePreprocessor.pageImage(imageFile, page, dpi);
        } catch (IOException ex) {
            diagnostics.add("image dimensions unavailable for page=%d: %s".formatted(page, ex.getMessage()));
            return new PageImage(page, imageFile, 1, 1, dpi);
        }
    }

    private PageImage semanticPageImage(ExtractionDocumentText extracted,
                                        OcrRegion region,
                                        Map<Integer, PageImage> pageImages,
                                        Map<Integer, PageImage> highResolutionPageCache,
                                        Path jobDirectory,
                                        List<String> diagnostics) {
        PageImage current = pageImages.get(region.page());
        if (current == null) {
            return null;
        }
        if (!MediaType.APPLICATION_PDF_VALUE.equals(extracted.metadata().sourceType())
                || extracted.sourceFile() == null
                || current.dpi() == null
                || current.dpi() >= semanticRegionOcrPdfDpi) {
            return current;
        }
        return highResolutionPageCache.computeIfAbsent(region.page(), page -> {
            try {
                return renderSemanticPdfPage(extracted.sourceFile(), page, jobDirectory, diagnostics);
            } catch (RuntimeException ex) {
                diagnostics.add("semantic roi pdf rerender failed page=%d: %s".formatted(page, ex.getMessage()));
                return current;
            }
        });
    }

    private PageImage renderSemanticPdfPage(Path pdfFile, int page, Path jobDirectory, List<String> diagnostics) {
        Path pagesDirectory;
        try {
            pagesDirectory = Files.createDirectories(jobDirectory.resolve("semantic-roi-render-p%02d-%d".formatted(page, semanticRegionOcrPdfDpi)));
        } catch (IOException ex) {
            throw new IllegalStateException("Could not prepare semantic ROI PDF render directory", ex);
        }
        Path pagePrefix = pagesDirectory.resolve("page");
        diagnostics.add("semantic roi pdf render page=%d dpi=%d".formatted(page, semanticRegionOcrPdfDpi));
        ExternalProcessResult result = runRequired(
                List.of(
                        pdfToPpmCommand,
                        "-r",
                        String.valueOf(semanticRegionOcrPdfDpi),
                        "-f",
                        String.valueOf(page),
                        "-l",
                        String.valueOf(page),
                        pdfFile.toString(),
                        pagePrefix.toString()
                ),
                "pdftoppm",
                jobDirectory
        );
        addDiagnostics(diagnostics, "pdftoppm-semantic-roi", result);
        try (Stream<Path> stream = Files.list(pagesDirectory)) {
            Path image = stream
                    .filter(path -> path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".ppm"))
                    .sorted()
                    .findFirst()
                    .orElseThrow(() -> new IllegalStateException("pdftoppm did not create a semantic ROI page image"));
            return imagePreprocessor.pageImage(image, page, semanticRegionOcrPdfDpi);
        } catch (IOException ex) {
            throw new IllegalStateException("Could not inspect semantic ROI page image", ex);
        }
    }

    private RegionOcrOptions regionOptions(OcrRegion region) {
        boolean numericOnly = region.purpose().numericOnly();
        List<Integer> psms = switch (region.purpose()) {
            case ITEM_BLOCK, TAX_TABLE -> List.of(6, 4);
            case ITEM_ROW, DISCOUNT_ROW, TOTAL_ROW, DOCUMENT_IDENTITY -> List.of(6, 7);
            case ITEM_QUANTITY, ITEM_UNIT_PRICE, ITEM_AMOUNT, DISCOUNT_AMOUNT -> List.of(7, 8);
            case ITEM_DESCRIPTION, ITEM_UNIT -> List.of(7);
        };
        List<OcrPreprocessingStrategy> strategies = numericOnly
                ? List.of(OcrPreprocessingStrategy.ORIGINAL, OcrPreprocessingStrategy.HIGH_CONTRAST, OcrPreprocessingStrategy.BINARIZED)
                : List.of(OcrPreprocessingStrategy.ORIGINAL, OcrPreprocessingStrategy.GRAYSCALE, OcrPreprocessingStrategy.HIGH_CONTRAST);
        return new RegionOcrOptions(
                psms,
                strategies,
                numericOnly,
                semanticRegionOcrScaleFactor,
                semanticRegionOcrPaddingPixels
        );
    }

    private ExtractionMetadata metadataWithDiagnostics(ExtractionMetadata metadata,
                                                       List<String> diagnostics,
                                                       List<OcrAttemptSummary> summaries) {
        OcrDiagnostics old = metadata.ocr();
        OcrDiagnostics ocr = old == null
                ? null
                : new OcrDiagnostics(
                old.selectedAttempts(),
                summaries,
                old.pdfDpi(),
                old.requestedLanguageCandidates(),
                old.effectiveLanguageCandidates(),
                old.installedLanguages()
        );
        return new ExtractionMetadata(
                metadata.parserVersion(),
                metadata.sourceType(),
                metadata.requestedOcrLanguages(),
                metadata.effectiveOcrLanguages(),
                metadata.toolVersions(),
                metadata.sources(),
                diagnostics,
                ocr
        );
    }

    private OcrPageEvidence ocrImage(Path imageFile,
                                     int pageNumber,
                                     TesseractLanguageSelection languageSelection,
                                     Path jobDirectory,
                                     List<ExtractionWarning> warnings,
                                     List<String> diagnostics,
                                     List<OcrAttemptSummary> attemptSummaries) {
        Path attemptDirectory;
        try {
            attemptDirectory = Files.createDirectories(jobDirectory.resolve("ocr-page-%03d".formatted(pageNumber)));
        } catch (IOException ex) {
            throw new IllegalStateException("Could not prepare OCR attempt directory", ex);
        }

        List<OcrAttempt> attempts = new ArrayList<>();
        Set<String> attemptedKeys = new HashSet<>();
        AtomicInteger attemptIndex = new AtomicInteger(1);
        String primaryLanguages = languageSelection.effectiveLanguages();
        int primaryPsm = psmCandidates.getFirst();
        PreprocessedImage originalImage = PreprocessedImage.original(imageFile);

        OcrAttempt firstAttempt = runOcrAttempt(
                nextAttemptId(pageNumber, attemptIndex),
                pageNumber,
                originalImage,
                primaryPsm,
                primaryLanguages,
                attemptDirectory,
                jobDirectory
        );
        recordAttempt(firstAttempt, attempts, attemptSummaries, diagnostics, attemptedKeys);
        if (firstAttempt.succeeded() && firstAttempt.qualityScore() >= fastPathMinQuality) {
            diagnostics.add("ocr fast-path accepted %s quality=%.4f".formatted(firstAttempt.id(), firstAttempt.qualityScore()));
            return selectedOcrEvidence(firstAttempt, attempts, warnings);
        }

        List<PreprocessedImage> preprocessedImages = preprocessedImages(imageFile, attemptDirectory, diagnostics);
        for (OcrAttemptPlan plan : additionalAttemptPlans(preprocessedImages, originalImage, languageSelection.effectiveCandidates(), primaryPsm)) {
            if (attempts.size() >= maxAttemptsPerPage) {
                break;
            }
            String key = attemptKey(plan.image(), plan.pageSegmentationMode(), plan.languages());
            if (attemptedKeys.contains(key)) {
                continue;
            }
            OcrAttempt attempt = runOcrAttempt(
                    nextAttemptId(pageNumber, attemptIndex),
                    pageNumber,
                    plan.image(),
                    plan.pageSegmentationMode(),
                    plan.languages(),
                    attemptDirectory,
                    jobDirectory
            );
            recordAttempt(attempt, attempts, attemptSummaries, diagnostics, attemptedKeys);
            if (attempt.succeeded() && attempt.qualityScore() >= fastPathMinQuality) {
                diagnostics.add("ocr accepted strong attempt %s quality=%.4f".formatted(attempt.id(), attempt.qualityScore()));
                break;
            }
        }

        OcrAttempt selected = attempts.stream()
                .filter(OcrAttempt::succeeded)
                .filter(attempt -> !attempt.rawText().isBlank() || !attempt.tokens().isEmpty())
                .max(Comparator.comparingDouble(OcrAttempt::qualityScore)
                        .thenComparingDouble(OcrAttempt::meanConfidence)
                        .thenComparingInt(attempt -> attempt.tokens().size()))
                .orElseThrow(() -> new IllegalStateException("tesseract did not extract any text from the invoice file"));
        diagnostics.add("ocr selected %s quality=%.4f preprocessing=%s psm=%d languages=%s".formatted(
                selected.id(),
                selected.qualityScore(),
                selected.image().strategy(),
                selected.pageSegmentationMode(),
                String.join("+", selected.languages())
        ));
        return selectedOcrEvidence(selected, attempts, warnings);
    }

    private List<PreprocessedImage> preprocessedImages(Path imageFile, Path attemptDirectory, List<String> diagnostics) {
        try {
            return imagePreprocessor.preprocess(
                    imageFile,
                    preprocessingStrategies,
                    attemptDirectory.resolve("preprocessed"),
                    cropPaddingPixels
            );
        } catch (IOException ex) {
            diagnostics.add("ocr preprocessing skipped: " + ex.getMessage());
            return List.of();
        }
    }

    private List<OcrAttemptPlan> additionalAttemptPlans(List<PreprocessedImage> preprocessedImages,
                                                        PreprocessedImage originalImage,
                                                        List<String> languageCandidates,
                                                        int primaryPsm) {
        List<PreprocessedImage> images = preprocessedImages == null || preprocessedImages.isEmpty()
                ? List.of(originalImage)
                : preprocessedImages;
        List<OcrAttemptPlan> plans = new ArrayList<>();
        for (String languages : languageCandidates) {
            images.stream()
                    .filter(image -> image.strategy() != OcrPreprocessingStrategy.ORIGINAL)
                    .forEach(image -> plans.add(new OcrAttemptPlan(image, primaryPsm, languages)));

            for (int psm : psmCandidates) {
                if (psm == primaryPsm) {
                    continue;
                }
                images.stream()
                        .filter(image -> image.strategy() == OcrPreprocessingStrategy.ORIGINAL)
                        .findFirst()
                        .ifPresent(image -> plans.add(new OcrAttemptPlan(image, psm, languages)));
            }

            for (int psm : psmCandidates) {
                if (psm == primaryPsm) {
                    continue;
                }
                images.stream()
                        .filter(image -> image.strategy() != OcrPreprocessingStrategy.ORIGINAL)
                        .forEach(image -> plans.add(new OcrAttemptPlan(image, psm, languages)));
            }
        }
        return plans;
    }

    private OcrAttempt runOcrAttempt(String attemptId,
                                     int pageNumber,
                                     PreprocessedImage image,
                                     int psm,
                                     String languages,
                                     Path attemptDirectory,
                                     Path jobDirectory) {
        return runOcrAttempt(attemptId, pageNumber, image, psm, languages, attemptDirectory, jobDirectory, null, false);
    }

    private OcrAttempt runOcrAttempt(String attemptId,
                                     int pageNumber,
                                     PreprocessedImage image,
                                     int psm,
                                     String languages,
                                     Path attemptDirectory,
                                     Path jobDirectory,
                                     OcrRegion region,
                                     boolean numericWhitelist) {
        Path outputBase = attemptDirectory.resolve(attemptId);
        ExternalProcessResult result = processRunner.run(
                tesseractCommand(languages, image.imageFile(), outputBase, psm, numericWhitelist),
                toolTimeout,
                jobDirectory
        );

        String rawText = "";
        TsvEvidence tsvEvidence = new TsvEvidence(List.of(), List.of(), List.of());
        String errorMessage = null;
        if (result.succeeded()) {
            try {
                rawText = readIfExists(outputBase.resolveSibling(outputBase.getFileName() + ".txt"));
                String tsv = readIfExists(outputBase.resolveSibling(outputBase.getFileName() + ".tsv"));
                if (!tsv.isBlank()) {
                    tsvEvidence = tsvParser.parse(tsv);
                }
            } catch (IOException ex) {
                errorMessage = "Could not read Tesseract output files: " + ex.getMessage();
            }
        } else {
            errorMessage = result.combinedOutput();
            if (errorMessage.isBlank()) {
                errorMessage = result.startFailure() == null ? "Tesseract attempt failed" : result.startFailure();
            }
        }

        OcrPageEvidence transformed = transformOcrEvidence(tsvEvidence, pageNumber, image, attemptId, languages);
        if (rawText.isBlank() && !transformed.visualLines().isEmpty()) {
            rawText = transformed.visualLines().stream()
                    .map(VisualLine::text)
                    .filter(Objects::nonNull)
                    .filter(line -> !line.isBlank())
                    .reduce((left, right) -> left + System.lineSeparator() + right)
                    .orElse("");
        }
        OcrAttemptScorer.Score score = attemptScorer.score(rawText, transformed.tokens(), transformed.visualLines());
        return new OcrAttempt(
                attemptId,
                pageNumber,
                image,
                psm,
                splitLanguages(languages),
                rawText,
                transformed.pages(),
                transformed.tokens(),
                transformed.visualLines(),
                result.succeeded() && errorMessage == null,
                errorMessage,
                score.meanConfidence(),
                score.medianConfidence(),
                score.usefulTokenRatio(),
                score.qualityScore(),
                result.durationMillis(),
                region == null ? null : region.id(),
                region == null ? null : region.purpose(),
                region == null ? null : region.semanticColumn(),
                region == null ? List.of() : region.evidenceIds(),
                numericWhitelist
        );
    }

    private void recordAttempt(OcrAttempt attempt,
                               List<OcrAttempt> attempts,
                               List<OcrAttemptSummary> summaries,
                               List<String> diagnostics,
                               Set<String> attemptedKeys) {
        attempts.add(attempt);
        summaries.add(attempt.toSummary());
        attemptedKeys.add(attemptKey(attempt.image(), attempt.pageSegmentationMode(), String.join("+", attempt.languages())));
        diagnostics.add("ocr attempt %s success=%s preprocessing=%s cropped=%s psm=%d languages=%s tokens=%d mean=%.4f median=%.4f useful=%.4f quality=%.4f durationMs=%d".formatted(
                attempt.id(),
                attempt.succeeded(),
                attempt.image().strategy(),
                attempt.image().cropped(),
                attempt.pageSegmentationMode(),
                String.join("+", attempt.languages()),
                attempt.tokens().size(),
                attempt.meanConfidence(),
                attempt.medianConfidence(),
                attempt.usefulTokenRatio(),
                attempt.qualityScore(),
                attempt.durationMillis()
        ));
        if (attempt.errorMessage() != null && !attempt.errorMessage().isBlank()) {
            diagnostics.add("ocr attempt %s error: %s".formatted(attempt.id(), attempt.errorMessage()));
        }
    }

    private OcrPageEvidence selectedOcrEvidence(OcrAttempt selected, List<OcrAttempt> attempts, List<ExtractionWarning> warnings) {
        if (selected.tokens().isEmpty() && !selected.rawText().isBlank()) {
            warnings.add(new ExtractionWarning(
                    WarningCode.EXTERNAL_TOOL_WARNING,
                    WarningSeverity.WARNING,
                    "/evidence/tokens",
                    "Tesseract text was extracted, but TSV geometry was not available.",
                    List.of(),
                    "Review raw OCR text; field highlighting may be unavailable"
            ));
        }
        return new OcrPageEvidence(
                selected.rawText(),
                selected.id(),
                String.join("+", selected.languages()),
                selected.pages(),
                selected.tokens(),
                selected.visualLines(),
                attempts.stream()
                        .filter(attempt -> attempt.succeeded() && (!attempt.rawText().isBlank() || !attempt.visualLines().isEmpty()))
                        .map(attempt -> attemptEvidence(attempt, selected.id()))
                        .toList()
        );
    }

    private OcrAttemptEvidence attemptEvidence(OcrAttempt attempt, String selectedAttemptId) {
        return new OcrAttemptEvidence(
                attempt.id(),
                attempt.page(),
                attempt.rawText(),
                attempt.pages(),
                attempt.tokens(),
                attempt.visualLines(),
                attempt.meanConfidence(),
                attempt.qualityScore(),
                attempt.id().equals(selectedAttemptId),
                attempt.pageSegmentationMode(),
                attempt.languages(),
                attempt.image() == null ? null : attempt.image().strategy().name(),
                attempt.image() != null && attempt.image().cropped(),
                attempt.image() == null || !attempt.image().cropped() ? null : attempt.image().cropLeft(),
                attempt.image() == null || !attempt.image().cropped() ? null : attempt.image().cropTop(),
                attempt.image() == null || !attempt.image().cropped() ? null : attempt.image().cropWidth(),
                attempt.image() == null || !attempt.image().cropped() ? null : attempt.image().cropHeight(),
                attempt.regionId(),
                attempt.regionPurpose(),
                attempt.semanticColumn(),
                attempt.regionEvidenceIds(),
                attempt.numericOnly()
        );
    }

    private OcrPageEvidence transformOcrEvidence(TsvEvidence evidence,
                                                 int pageNumber,
                                                 PreprocessedImage image,
                                                 String attemptId,
                                                 String effectiveLanguages) {
        Map<String, String> tokenIdMap = new HashMap<>();
        List<TextToken> tokens = new ArrayList<>();
        for (TextToken token : evidence.tokens()) {
            String id = "p%d-%s-%s".formatted(pageNumber, attemptId, token.id());
            tokenIdMap.put(token.id(), id);
            tokens.add(new TextToken(
                    id,
                    pageNumber,
                    token.text(),
                    image.toOriginalX(token.x()),
                    image.toOriginalY(token.y()),
                    image.toOriginalWidth(token.width()),
                    image.toOriginalHeight(token.height()),
                    token.sourceConfidence(),
                    token.source()
            ));
        }
        List<VisualLine> visualLines = new ArrayList<>();
        for (VisualLine line : evidence.visualLines()) {
            visualLines.add(new VisualLine(
                    "p%d-%s-%s".formatted(pageNumber, attemptId, line.id()),
                    pageNumber,
                    line.text(),
                    image.toOriginalX(line.x()),
                    image.toOriginalY(line.y()),
                    image.toOriginalWidth(line.width()),
                    image.toOriginalHeight(line.height()),
                    line.sourceConfidence(),
                    line.source(),
                    line.tokenIds().stream().map(id -> tokenIdMap.getOrDefault(id, id)).toList()
            ));
        }
        List<PageEvidence> pages = evidence.pages().isEmpty()
                ? List.of()
                : evidence.pages().stream()
                .map(page -> new PageEvidence(
                        pageNumber,
                        image.originalWidth() > 0 ? image.originalWidth() : page.width(),
                        image.originalHeight() > 0 ? image.originalHeight() : page.height(),
                        page.source()
                ))
                .toList();
        return new OcrPageEvidence("", attemptId, effectiveLanguages, pages, tokens, visualLines, List.of());
    }

    private String readIfExists(Path file) throws IOException {
        return Files.exists(file) ? Files.readString(file) : "";
    }

    private String nextAttemptId(int pageNumber, AtomicInteger attemptIndex) {
        return "ocr-p%02d-%04d".formatted(pageNumber, attemptIndex.getAndIncrement());
    }

    private String attemptKey(PreprocessedImage image, int psm, String languages) {
        return image.imageFile().toAbsolutePath().normalize() + "|psm=" + psm + "|lang=" + languages;
    }

    private TesseractLanguageSelection resolveTesseractLanguages(Path jobDirectory,
                                                                List<ExtractionWarning> warnings,
                                                                List<String> diagnostics) {
        List<String> requestedCandidates = configuredLanguageCandidates();
        ExternalProcessResult result = processRunner.run(List.of(tesseractCommand, "--list-langs"), Duration.ofSeconds(10), jobDirectory);
        addDiagnostics(diagnostics, "tesseract-list-langs", result);
        if (!result.succeeded()) {
            warnings.add(new ExtractionWarning(
                    WarningCode.EXTERNAL_TOOL_WARNING,
                    WarningSeverity.WARNING,
                    "/extraction/effectiveOcrLanguages",
                    "Could not list installed Tesseract languages; requested OCR languages will be used.",
                    List.of(),
                    "Verify Tesseract language installation"
            ));
            return new TesseractLanguageSelection(requestedCandidates, requestedCandidates, Set.of());
        }

        Set<String> installed = installedLanguages(result.stdout());
        List<String> effectiveCandidates = new ArrayList<>();
        Set<String> missing = new HashSet<>();
        for (String candidate : requestedCandidates) {
            List<String> requested = splitLanguages(candidate);
            List<String> installedRequested = requested.stream()
                    .filter(installed::contains)
                    .toList();
            Set<String> missingForCandidate = new HashSet<>(requested);
            missingForCandidate.removeAll(installedRequested);
            missing.addAll(missingForCandidate);

            List<String> effective = installedRequested.isEmpty() ? requested : installedRequested;
            String effectiveLanguages = String.join("+", effective);
            if (!effectiveLanguages.isBlank() && !effectiveCandidates.contains(effectiveLanguages)) {
                effectiveCandidates.add(effectiveLanguages);
            }
        }
        if (effectiveCandidates.isEmpty()) {
            effectiveCandidates = List.of(tesseractLanguages);
        }
        if (!missing.isEmpty()) {
            warnings.add(new ExtractionWarning(
                    WarningCode.OCR_LANGUAGE_FALLBACK,
                    WarningSeverity.WARNING,
                    "/extraction/effectiveOcrLanguages",
                    "Requested OCR languages %s are not all installed; Tesseract will be called with %s.".formatted(
                            String.join(",", requestedCandidates),
                            String.join(",", effectiveCandidates)
                    ),
                    List.of(),
                    "Install missing Tesseract languages or review OCR output carefully"
            ));
        }
        return new TesseractLanguageSelection(requestedCandidates, effectiveCandidates, installed);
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

    private String normalizeConfiguredLanguages(String languages) {
        List<String> configured = splitLanguages(languages);
        if (configured.isEmpty()) {
            return DEFAULT_TESSERACT_LANGUAGES;
        }
        return String.join("+", configured);
    }

    private List<String> configuredLanguageCandidates() {
        List<String> candidates = splitCommaSeparated(configuredLanguageCandidates).stream()
                .map(this::normalizeConfiguredLanguages)
                .filter(value -> !value.isBlank())
                .distinct()
                .toList();
        return candidates.isEmpty() ? List.of(tesseractLanguages) : candidates;
    }

    private List<String> splitLanguages(String languages) {
        if (languages == null) {
            return List.of();
        }
        return Stream.of(languages.split("\\+"))
                .map(String::strip)
                .filter(value -> !value.isBlank())
                .toList();
    }

    private List<Integer> normalizePsmCandidates(String value) {
        List<Integer> candidates = splitCommaSeparated(value).stream()
                .map(this::parseInteger)
                .flatMap(Optional::stream)
                .filter(psm -> psm >= 3 && psm <= 13)
                .distinct()
                .toList();
        return candidates.isEmpty() ? List.of(4, 6) : candidates;
    }

    private List<OcrPreprocessingStrategy> normalizePreprocessingStrategies(String value) {
        List<OcrPreprocessingStrategy> strategies = splitCommaSeparated(value).stream()
                .map(OcrPreprocessingStrategy::fromConfigValue)
                .flatMap(Optional::stream)
                .distinct()
                .toList();
        return strategies.isEmpty()
                ? List.of(OcrPreprocessingStrategy.ORIGINAL, OcrPreprocessingStrategy.GRAYSCALE, OcrPreprocessingStrategy.HIGH_CONTRAST)
                : strategies;
    }

    private List<String> splitCommaSeparated(String value) {
        if (value == null || value.isBlank()) {
            return List.of();
        }
        return Stream.of(value.split("[,;]"))
                .map(String::strip)
                .filter(part -> !part.isBlank())
                .toList();
    }

    private Optional<Integer> parseInteger(String value) {
        try {
            return Optional.of(Integer.parseInt(value));
        } catch (RuntimeException ex) {
            return Optional.empty();
        }
    }

    private int normalizePdfDpi(int configuredDpi) {
        if (configuredDpi <= 0) {
            return DEFAULT_PDF_DPI;
        }
        return Math.max(150, Math.min(450, configuredDpi));
    }

    private int normalizeSemanticRegionOcrPdfDpi(int configuredDpi) {
        if (configuredDpi <= 0) {
            return DEFAULT_SEMANTIC_REGION_OCR_PDF_DPI;
        }
        return Math.max(400, Math.min(600, configuredDpi));
    }

    private double normalizeScaleFactor(double configuredScaleFactor) {
        if (Double.isNaN(configuredScaleFactor) || Double.isInfinite(configuredScaleFactor) || configuredScaleFactor <= 0.0) {
            return DEFAULT_SEMANTIC_REGION_OCR_SCALE_FACTOR;
        }
        return Math.max(1.0, Math.min(4.0, configuredScaleFactor));
    }

    private double clamp(double value) {
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            return DEFAULT_FAST_PATH_MIN_QUALITY;
        }
        return Math.max(0.0, Math.min(1.0, value));
    }

    private Map<String, String> toolVersions(Path jobDirectory) {
        Map<String, String> versions = new HashMap<>();
        record ToolVersion(String name, List<String> command) {
        }
        List<ToolVersion> commands = List.of(
                new ToolVersion("tesseract", List.of(tesseractCommand, "--version")),
                new ToolVersion("pdftotext", List.of(pdfToTextCommand, "-v")),
                new ToolVersion("pdftoppm", List.of(pdfToPpmCommand, "-v"))
        );
        for (ToolVersion tool : commands) {
            ExternalProcessResult result = processRunner.run(tool.command(), Duration.ofSeconds(5), jobDirectory);
            String output = result.combinedOutput();
            if (!output.isBlank()) {
                versions.put(tool.name(), output.lines().findFirst().orElse(output).strip());
            }
        }
        return versions;
    }

    private ExternalProcessResult runRequired(List<String> command, String toolName, Path jobDirectory) {
        ExternalProcessResult result = processRunner.run(command, toolTimeout, jobDirectory);
        if (result.timedOut()) {
            throw new IllegalStateException(toolName + " timed out while reading the invoice file");
        }
        if (result.startFailure() != null) {
            throw new IllegalStateException(toolName + " is required for local invoice extraction and was not found on PATH");
        }
        if (result.exitCode() == null || result.exitCode() != 0) {
            String output = result.combinedOutput();
            throw new IllegalStateException(toolName + " failed" + (output.isBlank() ? "" : ": " + output));
        }
        return result;
    }

    private void addDiagnostics(List<String> diagnostics, String toolName, ExternalProcessResult result) {
        diagnostics.add("%s exit=%s timeout=%s durationMs=%d".formatted(
                toolName,
                result.exitCode(),
                result.timedOut(),
                result.durationMillis()
        ));
        if (result.stderr() != null && !result.stderr().isBlank()) {
            diagnostics.add("%s stderr: %s".formatted(toolName, result.stderr().strip()));
        }
    }

    private List<String> tesseractCommand(String languages, Path imageFile, Path outputBase, int pageSegmentationMode) {
        return tesseractCommand(languages, imageFile, outputBase, pageSegmentationMode, false);
    }

    private List<String> tesseractCommand(String languages,
                                          Path imageFile,
                                          Path outputBase,
                                          int pageSegmentationMode,
                                          boolean numericWhitelist) {
        List<String> command = new ArrayList<>(List.of(
                tesseractCommand,
                imageFile.toString(),
                outputBase.toString(),
                "-l",
                languages,
                "--psm",
                String.valueOf(pageSegmentationMode)
        ));
        if (preserveInterwordSpaces) {
            command.add("-c");
            command.add("preserve_interword_spaces=1");
        }
        if (numericWhitelist) {
            command.add("-c");
            command.add("tessedit_char_whitelist=0123456789.,-€");
        }
        command.add("txt");
        command.add("tsv");
        return command;
    }

    private String extensionFor(String contentType) {
        return switch (contentType) {
            case MediaType.APPLICATION_PDF_VALUE -> ".pdf";
            case MediaType.IMAGE_PNG_VALUE -> ".png";
            case "image/webp" -> ".webp";
            default -> ".jpg";
        };
    }

    /**
     * @return the type detected from the file's content (#15); the declared type and the name are not trusted
     */
    private String validateUpload(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Choose an invoice file to upload");
        }
        if (file.getSize() > MAX_UPLOAD_BYTES) {
            throw new IllegalArgumentException("Invoice file must be 20 MB or smaller");
        }
        return UploadedFileTypes.detect(file)
                .orElseThrow(() -> new IllegalArgumentException("Only PDF, JPEG, PNG, and WebP invoice files are supported"));
    }

    private void deleteDirectory(Path directory) {
        try (Stream<Path> stream = Files.walk(directory)) {
            stream.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException ignored) {
                    // Temporary files are best-effort cleanup.
                }
            });
        } catch (IOException ignored) {
            // Temporary files are best-effort cleanup.
        }
    }

    private record ExtractionDocumentText(
            String rawText,
            EvidenceSource primarySource,
            List<PageEvidence> pages,
            List<TextToken> tokens,
            List<VisualLine> visualLines,
            ExtractionMetadata metadata,
            List<OcrAttemptEvidence> ocrAttempts,
            List<ExtractionWarning> warnings,
            List<PageImage> pageImages,
            Path sourceFile
    ) {
        private ExtractionDocumentText {
            pages = pages == null ? List.of() : List.copyOf(pages);
            tokens = tokens == null ? List.of() : List.copyOf(tokens);
            visualLines = visualLines == null ? List.of() : List.copyOf(visualLines);
            ocrAttempts = ocrAttempts == null ? List.of() : List.copyOf(ocrAttempts);
            warnings = warnings == null ? List.of() : List.copyOf(warnings);
            pageImages = pageImages == null ? List.of() : List.copyOf(pageImages);
        }
    }

    private record OcrPageEvidence(
            String rawText,
            String selectedAttemptId,
            String effectiveLanguages,
            List<PageEvidence> pages,
            List<TextToken> tokens,
            List<VisualLine> visualLines,
            List<OcrAttemptEvidence> attempts
    ) {
        private OcrPageEvidence {
            pages = pages == null ? List.of() : List.copyOf(pages);
            tokens = tokens == null ? List.of() : List.copyOf(tokens);
            visualLines = visualLines == null ? List.of() : List.copyOf(visualLines);
            attempts = attempts == null ? List.of() : List.copyOf(attempts);
        }
    }

    private record OcrAttemptPlan(PreprocessedImage image, int pageSegmentationMode, String languages) {
    }

    private record TesseractLanguageSelection(
            List<String> requestedCandidates,
            List<String> effectiveCandidates,
            Set<String> installedLanguages
    ) {
        private TesseractLanguageSelection {
            requestedCandidates = requestedCandidates == null ? List.of() : List.copyOf(requestedCandidates);
            effectiveCandidates = effectiveCandidates == null || effectiveCandidates.isEmpty()
                    ? List.of(DEFAULT_TESSERACT_LANGUAGES)
                    : List.copyOf(effectiveCandidates);
            installedLanguages = installedLanguages == null ? Set.of() : Set.copyOf(installedLanguages);
        }

        private String effectiveLanguages() {
            return effectiveCandidates.getFirst();
        }
    }
}
