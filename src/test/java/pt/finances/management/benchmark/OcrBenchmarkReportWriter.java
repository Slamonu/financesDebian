package pt.finances.management.benchmark;

import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Stream;

class OcrBenchmarkReportWriter {

    private final ObjectMapper objectMapper = new ObjectMapper();

    void writeReports(Path runDirectory, BenchmarkRunMetadata metadata) throws IOException {
        List<OcrBenchmarkEvaluation> evaluations = readEvaluations(runDirectory);
        Files.writeString(runDirectory.resolve("results.json"), json(evaluations), StandardCharsets.UTF_8);
        Files.writeString(runDirectory.resolve("results.csv"), csv(evaluations), StandardCharsets.UTF_8);
        Files.writeString(runDirectory.resolve("REPORT.md"), markdown(evaluations, metadata), StandardCharsets.UTF_8);
    }

    private String json(Object value) throws IOException {
        return objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(value);
    }

    private List<OcrBenchmarkEvaluation> readEvaluations(Path runDirectory) throws IOException {
        if (!Files.exists(runDirectory)) {
            return List.of();
        }
        try (Stream<Path> stream = Files.walk(runDirectory)) {
            List<Path> files = stream
                    .filter(path -> path.getFileName().toString().equals("evaluation.json"))
                    .sorted()
                    .toList();
            List<OcrBenchmarkEvaluation> evaluations = new ArrayList<>();
            for (Path file : files) {
                evaluations.add(objectMapper.readValue(stripBom(Files.readString(file, StandardCharsets.UTF_8)), OcrBenchmarkEvaluation.class));
            }
            return evaluations;
        }
    }

    private String stripBom(String text) {
        return text != null && !text.isEmpty() && text.charAt(0) == '\uFEFF' ? text.substring(1) : text;
    }

    private String csv(List<OcrBenchmarkEvaluation> evaluations) {
        List<String> header = List.of(
                "filename",
                "relativePath",
                "status",
                "pages",
                "sourceQuality",
                "generalOcrScore",
                "financialAccuracyScore",
                "productAccuracyScore",
                "layoutScore",
                "criticalErrors",
                "importantErrors",
                "cosmeticErrors",
                "totalDetected",
                "totalCorrect",
                "vatDetected",
                "vatCorrect",
                "dateDetected",
                "dateCorrect",
                "invoiceNumberDetected",
                "invoiceNumberCorrect",
                "lineItemsExpected",
                "lineItemsDetected",
                "lineItemsCorrect",
                "downstreamLlmSuitable"
        );
        StringBuilder csv = new StringBuilder(String.join(",", header)).append(System.lineSeparator());
        for (OcrBenchmarkEvaluation evaluation : evaluations) {
            csv.append(row(
                    evaluation.filename(),
                    evaluation.relativePath(),
                    evaluation.status(),
                    evaluation.pages(),
                    evaluation.sourceQuality(),
                    evaluation.generalOcrScore(),
                    evaluation.financialAccuracyScore(),
                    evaluation.productAccuracyScore(),
                    evaluation.layoutScore(),
                    evaluation.criticalErrors(),
                    evaluation.importantErrors(),
                    evaluation.cosmeticErrors(),
                    evaluation.totalDetected(),
                    evaluation.totalCorrect(),
                    evaluation.vatDetected(),
                    evaluation.vatCorrect(),
                    evaluation.dateDetected(),
                    evaluation.dateCorrect(),
                    evaluation.invoiceNumberDetected(),
                    evaluation.invoiceNumberCorrect(),
                    evaluation.lineItemsExpected(),
                    evaluation.lineItemsDetected(),
                    evaluation.lineItemsCorrect(),
                    evaluation.downstreamLlmSuitable()
            )).append(System.lineSeparator());
        }
        return csv.toString();
    }

    private String row(Object... values) {
        List<String> cells = new ArrayList<>();
        for (Object value : values) {
            cells.add(escapeCsv(value));
        }
        return String.join(",", cells);
    }

    private String escapeCsv(Object value) {
        if (value == null) {
            return "";
        }
        String text = String.valueOf(value);
        if (text.contains("\"") || text.contains(",") || text.contains("\n") || text.contains("\r")) {
            return "\"" + text.replace("\"", "\"\"") + "\"";
        }
        return text;
    }

    private String markdown(List<OcrBenchmarkEvaluation> evaluations, BenchmarkRunMetadata metadata) {
        long total = evaluations.size();
        long processed = evaluations.stream().filter(not(status("FAILED"))).count();
        long failed = evaluations.stream().filter(status("FAILED")).count();
        long pending = evaluations.stream().filter(status("PENDING_EVALUATION")).count();
        int totalPages = evaluations.stream().mapToInt(OcrBenchmarkEvaluation::pages).sum();

        StringBuilder report = new StringBuilder();
        report.append("# OCR Benchmark Report").append(System.lineSeparator()).append(System.lineSeparator());
        report.append("Generated: ").append(Instant.now()).append(System.lineSeparator()).append(System.lineSeparator());

        report.append("## Dataset").append(System.lineSeparator()).append(System.lineSeparator());
        report.append("- Total PDFs: ").append(total).append(System.lineSeparator());
        report.append("- Total pages processed: ").append(totalPages).append(System.lineSeparator());
        report.append("- Successfully processed: ").append(processed).append(System.lineSeparator());
        report.append("- Failed: ").append(failed).append(System.lineSeparator());
        report.append("- Pending manual evaluation: ").append(pending).append(System.lineSeparator()).append(System.lineSeparator());

        report.append("## Baseline Configuration").append(System.lineSeparator()).append(System.lineSeparator());
        report.append("- Application version: ").append(metadata.applicationVersion()).append(System.lineSeparator());
        report.append("- Git commit: ").append(metadata.gitCommit()).append(metadata.gitDirty() ? " (dirty worktree)" : "").append(System.lineSeparator());
        report.append("- Tesseract version: ").append(metadata.tesseractVersion()).append(System.lineSeparator());
        report.append("- Tesseract languages: ").append(metadata.ocrLanguages()).append(System.lineSeparator());
        report.append("- PDFBox version: ").append(metadata.pdfBoxVersion()).append(System.lineSeparator());
        report.append("- Rendering DPI: ").append(metadata.pdfDpi()).append(System.lineSeparator());
        report.append("- Tesseract PSM: ").append(metadata.pageSegmentationMode()).append(System.lineSeparator());
        report.append("- Preserve interword spaces: ").append(metadata.preserveInterwordSpaces()).append(System.lineSeparator());
        report.append("- Preprocessing enabled: ").append(metadata.preprocessingEnabled()).append(System.lineSeparator());
        report.append("- Preprocessing strategy: ").append(metadata.preprocessingStrategy()).append(System.lineSeparator());
        report.append("- Crop padding pixels: ").append(metadata.cropPaddingPixels()).append(System.lineSeparator());
        report.append("- Java: ").append(metadata.javaVersion()).append(System.lineSeparator());
        report.append("- OS: ").append(metadata.operatingSystem()).append(System.lineSeparator()).append(System.lineSeparator());

        report.append("## Source Quality Distribution").append(System.lineSeparator()).append(System.lineSeparator());
        report.append("- Excellent (9-10): ").append(countQuality(evaluations, score -> score >= 9)).append(System.lineSeparator());
        report.append("- Good (7-8): ").append(countQuality(evaluations, score -> score >= 7 && score <= 8)).append(System.lineSeparator());
        report.append("- Moderate (5-6): ").append(countQuality(evaluations, score -> score >= 5 && score <= 6)).append(System.lineSeparator());
        report.append("- Poor (3-4): ").append(countQuality(evaluations, score -> score >= 3 && score <= 4)).append(System.lineSeparator());
        report.append("- Very poor (0-2): ").append(countQuality(evaluations, score -> score <= 2)).append(System.lineSeparator()).append(System.lineSeparator());

        report.append("## Average OCR Scores").append(System.lineSeparator()).append(System.lineSeparator());
        report.append(scoreLine("General OCR", evaluations, OcrBenchmarkEvaluation::generalOcrScore));
        report.append(scoreLine("Financial accuracy", evaluations, OcrBenchmarkEvaluation::financialAccuracyScore));
        report.append(scoreLine("Product accuracy", evaluations, OcrBenchmarkEvaluation::productAccuracyScore));
        report.append(scoreLine("Layout preservation", evaluations, OcrBenchmarkEvaluation::layoutScore)).append(System.lineSeparator());

        report.append("## Accuracy By Source Quality").append(System.lineSeparator()).append(System.lineSeparator());
        report.append(qualityBandLine("9-10", evaluations, score -> score >= 9));
        report.append(qualityBandLine("7-8", evaluations, score -> score >= 7 && score <= 8));
        report.append(qualityBandLine("5-6", evaluations, score -> score >= 5 && score <= 6));
        report.append(qualityBandLine("3-4", evaluations, score -> score >= 3 && score <= 4));
        report.append(qualityBandLine("0-2", evaluations, score -> score <= 2)).append(System.lineSeparator());

        report.append("## Financial Reliability").append(System.lineSeparator()).append(System.lineSeparator());
        report.append(booleanMetric("Total amount", evaluations, OcrBenchmarkEvaluation::totalDetected, OcrBenchmarkEvaluation::totalCorrect));
        report.append(booleanMetric("VAT", evaluations, OcrBenchmarkEvaluation::vatDetected, OcrBenchmarkEvaluation::vatCorrect));
        report.append(booleanMetric("Invoice date", evaluations, OcrBenchmarkEvaluation::dateDetected, OcrBenchmarkEvaluation::dateCorrect));
        report.append(booleanMetric("Invoice number", evaluations, OcrBenchmarkEvaluation::invoiceNumberDetected, OcrBenchmarkEvaluation::invoiceNumberCorrect));
        report.append(booleanMetric("Quantities", evaluations, evaluation -> evaluation.lineItemsExpected() == null ? null : evaluation.lineItemsExpected() > 0, OcrBenchmarkEvaluation::quantitiesCorrect));
        report.append(booleanMetric("Product prices", evaluations, evaluation -> evaluation.lineItemsExpected() == null ? null : evaluation.lineItemsExpected() > 0, OcrBenchmarkEvaluation::productPricesCorrect));
        report.append(booleanMetric("Product descriptions", evaluations, evaluation -> evaluation.lineItemsExpected() == null ? null : evaluation.lineItemsExpected() > 0, OcrBenchmarkEvaluation::productDescriptionsAcceptable));
        report.append("- Invoices containing critical financial OCR errors: ")
                .append(countNonNull(evaluations, OcrBenchmarkEvaluation::criticalErrors, value -> value > 0))
                .append("/")
                .append(countEvaluated(evaluations))
                .append(System.lineSeparator()).append(System.lineSeparator());

        report.append("## Error Patterns").append(System.lineSeparator()).append(System.lineSeparator());
        Map<String, PatternStats> patterns = patterns(evaluations);
        if (patterns.isEmpty()) {
            report.append("No evaluated OCR error patterns recorded yet.").append(System.lineSeparator()).append(System.lineSeparator());
        } else {
            patterns.values().stream()
                    .sorted(Comparator.comparingInt(PatternStats::count).reversed().thenComparing(PatternStats::pattern))
                    .forEach(pattern -> report.append("- ")
                            .append(pattern.pattern())
                            .append(": ")
                            .append(pattern.count())
                            .append(" occurrence(s), financial impact ")
                            .append(pattern.financialImpactCount())
                            .append(System.lineSeparator()));
            report.append(System.lineSeparator());
        }

        report.append("## Baseline Conclusions").append(System.lineSeparator()).append(System.lineSeparator());
        if (pending > 0) {
            report.append("Manual source inspection is still pending for ")
                    .append(pending)
                    .append(" invoice(s), so final reliability conclusions should not be drawn yet.")
                    .append(System.lineSeparator()).append(System.lineSeparator());
        }
        report.append("1. How good is Tesseract overall on this benchmark dataset? ")
                .append(conclusion(evaluations, OcrBenchmarkEvaluation::generalOcrScore)).append(System.lineSeparator());
        report.append("2. How reliable is it for monetary values? ")
                .append(conclusion(evaluations, OcrBenchmarkEvaluation::financialAccuracyScore)).append(System.lineSeparator());
        report.append("3. How reliable is it for product descriptions? ")
                .append(booleanConclusion(evaluations, OcrBenchmarkEvaluation::productDescriptionsAcceptable)).append(System.lineSeparator());
        report.append("4. How reliable is it for product codes? Record this in per-invoice field/line-item notes when present.").append(System.lineSeparator());
        report.append("5. How reliable is it for VAT? ")
                .append(booleanConclusion(evaluations, OcrBenchmarkEvaluation::vatCorrect)).append(System.lineSeparator());
        report.append("6. How reliable is it for totals? ")
                .append(booleanConclusion(evaluations, OcrBenchmarkEvaluation::totalCorrect)).append(System.lineSeparator());
        report.append("7. Source image quality effect: compare the accuracy-by-quality bands above after evaluation.").append(System.lineSeparator());
        report.append("8. Unreliable source-quality threshold: determine after all quality bands contain evaluated invoices.").append(System.lineSeparator());
        report.append("9. Three most common OCR failure modes: see ranked error patterns above.").append(System.lineSeparator());
        report.append("10. Most dangerous OCR errors: see critical financial errors in per-invoice reports and financial reliability counts.").append(System.lineSeparator());
        report.append("11. Cosmetic vs material errors: compare cosmetic, important, structural, and critical counts in results.csv.").append(System.lineSeparator());
        report.append("12. Downstream LLM suitability: ").append(llmSuitability(evaluations)).append(System.lineSeparator());
        report.append("13. First preprocessing experiment: choose from the most frequent image-related recommendations after evaluation.").append(System.lineSeparator());
        report.append("14. Fundamentally unsuitable invoices: invoices marked `NO` for downstream suitability with poor source quality or repeated critical errors.").append(System.lineSeparator());
        report.append("15. Architecture promise: answer only after pending evaluations are completed for this dataset.").append(System.lineSeparator());
        return report.toString();
    }

    private Predicate<OcrBenchmarkEvaluation> status(String status) {
        return evaluation -> Objects.equals(status, evaluation.status());
    }

    private Predicate<OcrBenchmarkEvaluation> not(Predicate<OcrBenchmarkEvaluation> predicate) {
        return predicate.negate();
    }

    private int countQuality(List<OcrBenchmarkEvaluation> evaluations, Predicate<Integer> predicate) {
        return (int) evaluations.stream()
                .map(OcrBenchmarkEvaluation::sourceQuality)
                .filter(Objects::nonNull)
                .filter(predicate)
                .count();
    }

    private String scoreLine(String label, List<OcrBenchmarkEvaluation> evaluations, Function<OcrBenchmarkEvaluation, Integer> extractor) {
        List<Integer> scores = evaluations.stream().map(extractor).filter(Objects::nonNull).sorted().toList();
        if (scores.isEmpty()) {
            return "- " + label + ": pending" + System.lineSeparator();
        }
        return "- %s: average %s, median %s (n=%d)%s".formatted(
                label,
                average(scores),
                median(scores),
                scores.size(),
                System.lineSeparator()
        );
    }

    private String qualityBandLine(String label, List<OcrBenchmarkEvaluation> evaluations, Predicate<Integer> qualityPredicate) {
        List<OcrBenchmarkEvaluation> band = evaluations.stream()
                .filter(evaluation -> evaluation.sourceQuality() != null && qualityPredicate.test(evaluation.sourceQuality()))
                .toList();
        List<Integer> financialScores = band.stream()
                .map(OcrBenchmarkEvaluation::financialAccuracyScore)
                .filter(Objects::nonNull)
                .sorted()
                .toList();
        if (financialScores.isEmpty()) {
            return "- Source quality " + label + ": pending" + System.lineSeparator();
        }
        return "- Source quality %s: average financial OCR %s (n=%d)%s".formatted(
                label,
                average(financialScores),
                financialScores.size(),
                System.lineSeparator()
        );
    }

    private String booleanMetric(String label,
                                 List<OcrBenchmarkEvaluation> evaluations,
                                 Function<OcrBenchmarkEvaluation, Boolean> present,
                                 Function<OcrBenchmarkEvaluation, Boolean> correct) {
        List<OcrBenchmarkEvaluation> presentItems = evaluations.stream()
                .filter(evaluation -> Boolean.TRUE.equals(present.apply(evaluation)))
                .toList();
        long correctCount = presentItems.stream().filter(evaluation -> Boolean.TRUE.equals(correct.apply(evaluation))).count();
        return "- %s: %d/%d correctly captured%s".formatted(label, correctCount, presentItems.size(), System.lineSeparator());
    }

    private <T> long countNonNull(List<OcrBenchmarkEvaluation> evaluations, Function<OcrBenchmarkEvaluation, T> extractor, Predicate<T> predicate) {
        return evaluations.stream().map(extractor).filter(Objects::nonNull).filter(predicate).count();
    }

    private long countEvaluated(List<OcrBenchmarkEvaluation> evaluations) {
        return evaluations.stream().filter(evaluation -> !"PENDING_EVALUATION".equals(evaluation.status())).filter(evaluation -> !"FAILED".equals(evaluation.status())).count();
    }

    private Map<String, PatternStats> patterns(List<OcrBenchmarkEvaluation> evaluations) {
        Map<String, PatternStats> patterns = new LinkedHashMap<>();
        for (OcrBenchmarkEvaluation evaluation : evaluations) {
            for (OcrBenchmarkEvaluation.OcrError error : evaluation.ocrErrors()) {
                if (error.pattern() == null || error.pattern().isBlank()) {
                    continue;
                }
                String key = error.pattern().strip();
                PatternStats existing = patterns.getOrDefault(key, new PatternStats(key, 0, 0));
                patterns.put(key, new PatternStats(key, existing.count() + 1, existing.financialImpactCount() + (error.financialImpact() ? 1 : 0)));
            }
        }
        return patterns;
    }

    private String average(List<Integer> scores) {
        BigDecimal total = scores.stream().map(BigDecimal::valueOf).reduce(BigDecimal.ZERO, BigDecimal::add);
        return total.divide(BigDecimal.valueOf(scores.size()), 2, RoundingMode.HALF_UP).toPlainString();
    }

    private String median(List<Integer> scores) {
        if (scores.isEmpty()) {
            return "pending";
        }
        int middle = scores.size() / 2;
        if (scores.size() % 2 == 1) {
            return String.valueOf(scores.get(middle));
        }
        return BigDecimal.valueOf(scores.get(middle - 1) + scores.get(middle))
                .divide(BigDecimal.valueOf(2), 2, RoundingMode.HALF_UP)
                .toPlainString();
    }

    private String conclusion(List<OcrBenchmarkEvaluation> evaluations, Function<OcrBenchmarkEvaluation, Integer> extractor) {
        List<Integer> scores = evaluations.stream().map(extractor).filter(Objects::nonNull).sorted().toList();
        return scores.isEmpty()
                ? "Pending manual evaluation."
                : "Average %s/10, median %s/10 on evaluated invoices.".formatted(average(scores), median(scores));
    }

    private String booleanConclusion(List<OcrBenchmarkEvaluation> evaluations, Function<OcrBenchmarkEvaluation, Boolean> extractor) {
        long known = evaluations.stream().map(extractor).filter(Objects::nonNull).count();
        long correct = evaluations.stream().map(extractor).filter(Boolean.TRUE::equals).count();
        return known == 0
                ? "Pending manual evaluation."
                : "%d/%d evaluated applicable invoices were correct or acceptable.".formatted(correct, known);
    }

    private String llmSuitability(List<OcrBenchmarkEvaluation> evaluations) {
        long known = evaluations.stream()
                .map(OcrBenchmarkEvaluation::downstreamLlmSuitable)
                .filter(value -> value != null && !value.equals("PENDING"))
                .count();
        if (known == 0) {
            return "pending manual evaluation.";
        }
        long suitable = evaluations.stream()
                .map(OcrBenchmarkEvaluation::downstreamLlmSuitable)
                .filter(value -> value != null && (value.equals("YES") || value.equals("YES_WITH_CAUTION")))
                .count();
        BigDecimal percentage = BigDecimal.valueOf(suitable * 100)
                .divide(BigDecimal.valueOf(known), 1, RoundingMode.HALF_UP);
        return "%d/%d (%s%%) invoices are suitable or suitable with caution.".formatted(suitable, known, percentage.toPlainString());
    }

    record BenchmarkRunMetadata(
            String applicationVersion,
            String gitCommit,
            boolean gitDirty,
            String tesseractVersion,
            String ocrLanguages,
            String pdfBoxVersion,
            int pdfDpi,
            int pageSegmentationMode,
            boolean preserveInterwordSpaces,
            boolean preprocessingEnabled,
            String preprocessingStrategy,
            int cropPaddingPixels,
            String javaVersion,
            String operatingSystem
    ) {
        static BenchmarkRunMetadata unknown() {
            return new BenchmarkRunMetadata(
                    "unknown",
                    "unknown",
                    false,
                    "unknown",
                    "unknown",
                    "unknown",
                    0,
                    0,
                    false,
                    false,
                    "NONE",
                    0,
                    System.getProperty("java.version", "unknown"),
                    "%s %s %s".formatted(
                            System.getProperty("os.name", "unknown"),
                            System.getProperty("os.version", ""),
                            System.getProperty("os.arch", "")
                    ).strip()
            );
        }
    }

    private record PatternStats(String pattern, int count, int financialImpactCount) {
    }
}
