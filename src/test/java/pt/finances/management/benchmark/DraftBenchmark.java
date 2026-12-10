package pt.finances.management.benchmark;

import org.springframework.mock.web.MockMultipartFile;
import pt.finances.management.dto.InvoiceImportDraftDTO;
import pt.finances.management.service.InvoiceImportDraftService;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

/**
 * The draft benchmark (#21, #22): reads each receipt with the same code as Extract draft and scores the draft against the
 * purchase invoice saved for the same file. Receipts, the export and the report stay in Git-ignored folders.
 */
final class DraftBenchmark {

    private final InvoiceImportDraftService draftService;

    DraftBenchmark(InvoiceImportDraftService draftService) {
        this.draftService = draftService;
    }

    Path runFromSystemProperties() throws IOException {
        return run(
                Path.of(System.getProperty("draft.benchmark.input-dir", "invoices/treated")),
                Path.of(System.getProperty("draft.benchmark.ground-truth", "invoices/ground-truth.json")),
                Path.of(System.getProperty("draft.benchmark.output-dir", "benchmark-results")),
                Integer.getInteger("draft.benchmark.limit", 0));
    }

    Path run(Path inputDirectory, Path groundTruthFile, Path outputRoot, int limit) throws IOException {
        GroundTruthIndex truth = new GroundTruthIndex(GroundTruth.bySha256(groundTruthFile));
        List<Path> receipts = receipts(inputDirectory, limit);
        String runId = "draft-" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
        Path runDirectory = Files.createDirectories(outputRoot.resolve(runId));

        List<InvoiceScore> scores = new ArrayList<>();
        List<String> skipped = new ArrayList<>();
        Map<String, String> failed = new LinkedHashMap<>();
        int index = 0;
        for (Path receipt : receipts) {
            index++;
            byte[] content = Files.readAllBytes(receipt);
            String name = receipt.getFileName().toString();
            GroundTruthInvoice saved = truth.find(sha256(content), name);
            if (saved == null) {
                skipped.add(name);
                continue;
            }
            long start = System.nanoTime();
            try {
                InvoiceImportDraftDTO draft = draftService.draftFor(new MockMultipartFile("file", name, contentType(name), content));
                InvoiceScore score = DraftAccuracy.score(saved, draft, (System.nanoTime() - start) / 1_000_000);
                scores.add(score);
                System.out.printf(Locale.ROOT, "[%d/%d] %s: %d of %d lines, %d made up, total %s, %.1f s%n", index,
                        receipts.size(), name, score.foundLines(), score.savedLines(), score.extraLines(),
                        score.total(), score.millis() / 1000.0);
            } catch (RuntimeException exception) {
                failed.put(name, exception.getClass().getSimpleName() + ": " + exception.getMessage());
                System.out.printf(Locale.ROOT, "[%d/%d] %s: failed (%s)%n", index, receipts.size(), name, exception.getMessage());
            }
        }

        Files.writeString(runDirectory.resolve("REPORT.md"), DraftAccuracyReport.markdown(scores, runId, skipped, failed),
                StandardCharsets.UTF_8);
        Files.writeString(runDirectory.resolve("results.csv"), DraftAccuracyReport.resultsCsv(scores), StandardCharsets.UTF_8);
        Files.writeString(runDirectory.resolve("lines.csv"), DraftAccuracyReport.linesCsv(scores), StandardCharsets.UTF_8);
        System.out.println("Draft benchmark report: " + runDirectory.resolve("REPORT.md").toAbsolutePath());
        return runDirectory;
    }

    private static List<Path> receipts(Path inputDirectory, int limit) throws IOException {
        try (Stream<Path> files = Files.list(inputDirectory)) {
            Stream<Path> receipts = files
                    .filter(Files::isRegularFile)
                    .filter(file -> file.getFileName().toString().toLowerCase(Locale.ROOT).matches(".*\\.(pdf|png|jpe?g|webp)"))
                    .sorted();
            return (limit > 0 ? receipts.limit(limit) : receipts).toList();
        }
    }

    private static String contentType(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".pdf")) {
            return "application/pdf";
        }
        if (lower.endsWith(".png")) {
            return "image/png";
        }
        return lower.endsWith(".webp") ? "image/webp" : "image/jpeg";
    }

    private static String sha256(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
