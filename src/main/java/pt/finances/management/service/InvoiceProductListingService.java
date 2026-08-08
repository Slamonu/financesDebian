package pt.finances.management.service;

import org.springframework.beans.factory.annotation.Value;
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
import pt.finances.management.invoice.ocr.OcrAttempt;
import pt.finances.management.invoice.ocr.OcrAttemptEvidence;
import pt.finances.management.invoice.ocr.OcrAttemptScorer;
import pt.finances.management.invoice.ocr.OcrAttemptSummary;
import pt.finances.management.invoice.ocr.OcrDiagnostics;
import pt.finances.management.invoice.ocr.OcrImagePreprocessor;
import pt.finances.management.invoice.ocr.OcrPreprocessingStrategy;
import pt.finances.management.invoice.ocr.PreprocessedImage;
import pt.finances.management.invoice.ocr.TesseractTsvParser;
import pt.finances.management.invoice.ocr.TsvEvidence;
import pt.finances.management.invoice.parser.ExtractionInput;
import pt.finances.management.invoice.parser.InvoiceExtractionParser;
import pt.finances.management.invoice.process.ExternalProcessResult;
import pt.finances.management.invoice.process.ExternalProcessRunner;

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
    private static final List<String> SUPPORTED_CONTENT_TYPES = List.of(
            MediaType.IMAGE_JPEG_VALUE,
            MediaType.IMAGE_PNG_VALUE,
            "image/webp",
            MediaType.APPLICATION_PDF_VALUE
    );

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
    private final boolean preserveInterwordSpaces;
    private final Duration toolTimeout;
    private final String documentLanguage;
    private final ExternalProcessRunner processRunner;
    private final InvoiceExtractionParser parser;
    private final TesseractTsvParser tsvParser;
    private final OcrImagePreprocessor imagePreprocessor;
    private final OcrAttemptScorer attemptScorer;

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
        this.preserveInterwordSpaces = preserveInterwordSpaces;
        this.toolTimeout = Duration.ofSeconds(timeoutSeconds);
        this.documentLanguage = documentLanguage;
        this.processRunner = processRunner;
        this.parser = new InvoiceExtractionParser();
        this.tsvParser = new TesseractTsvParser();
        this.imagePreprocessor = new OcrImagePreprocessor();
        this.attemptScorer = new OcrAttemptScorer();
    }

    public InvoiceExtractionResult extractProductListing(MultipartFile file) {
        validateUpload(file);
        Path jobDirectory = null;

        try {
            jobDirectory = Files.createTempDirectory("invoice-extraction-");
            Path uploadedFile = jobDirectory.resolve("upload" + extensionFor(file));
            file.transferTo(uploadedFile);

            Map<String, String> toolVersions = toolVersions(jobDirectory);
            ExtractionDocumentText extracted = MediaType.APPLICATION_PDF_VALUE.equals(file.getContentType())
                    ? extractPdf(uploadedFile, jobDirectory, toolVersions)
                    : extractImage(uploadedFile, jobDirectory, toolVersions, String.valueOf(file.getContentType()));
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
        } catch (IOException ex) {
            throw new IllegalStateException("Could not process invoice file", ex);
        } finally {
            if (jobDirectory != null) {
                deleteDirectory(jobDirectory);
            }
        }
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
                    warnings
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
        int pageNumber = 1;
        for (Path pageImage : pageImages) {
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
        return new ExtractionDocumentText(rawText.toString(), EvidenceSource.OCR, pages, tokens, visualLines, metadata, ocrAttempts, warnings);
    }

    private ExtractionDocumentText extractImage(Path imageFile,
                                                Path jobDirectory,
                                                Map<String, String> toolVersions,
                                                String contentType) {
        List<ExtractionWarning> warnings = new ArrayList<>();
        List<String> diagnostics = new ArrayList<>();
        TesseractLanguageSelection languageSelection = resolveTesseractLanguages(jobDirectory, warnings, diagnostics);
        List<OcrAttemptSummary> attemptSummaries = new ArrayList<>();
        OcrPageEvidence pageEvidence = ocrImage(
                imageFile,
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
                warnings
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
        Path outputBase = attemptDirectory.resolve(attemptId);
        ExternalProcessResult result = processRunner.run(
                tesseractCommand(languages, image.imageFile(), outputBase, psm),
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
                result.durationMillis()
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
                attempt.image() == null || !attempt.image().cropped() ? null : attempt.image().cropHeight()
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
        command.add("txt");
        command.add("tsv");
        return command;
    }

    private String extensionFor(MultipartFile file) {
        return switch (String.valueOf(file.getContentType())) {
            case MediaType.APPLICATION_PDF_VALUE -> ".pdf";
            case MediaType.IMAGE_PNG_VALUE -> ".png";
            case "image/webp" -> ".webp";
            default -> ".jpg";
        };
    }

    private void validateUpload(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Choose an invoice file to upload");
        }
        if (file.getSize() > MAX_UPLOAD_BYTES) {
            throw new IllegalArgumentException("Invoice file must be 20 MB or smaller");
        }
        if (!SUPPORTED_CONTENT_TYPES.contains(file.getContentType())) {
            throw new IllegalArgumentException("Only PDF, JPEG, PNG, and WebP invoice files are supported");
        }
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
            List<ExtractionWarning> warnings
    ) {
        private ExtractionDocumentText {
            pages = pages == null ? List.of() : List.copyOf(pages);
            tokens = tokens == null ? List.of() : List.copyOf(tokens);
            visualLines = visualLines == null ? List.of() : List.copyOf(visualLines);
            ocrAttempts = ocrAttempts == null ? List.of() : List.copyOf(ocrAttempts);
            warnings = warnings == null ? List.of() : List.copyOf(warnings);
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
