package pt.finances.management.benchmark;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import pt.finances.management.invoice.process.ExternalProcessResult;
import pt.finances.management.invoice.process.ExternalProcessRunner;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class OcrBenchmarkToolTest {

    @TempDir
    Path tempDirectory;

    @Test
    void recordsInvoiceFailureAndStillWritesAggregateReports() throws Exception {
        Path input = tempDirectory.resolve("input");
        Path nested = input.resolve("nested");
        Files.createDirectories(nested);
        writeBlankPdf(nested.resolve("receipt.pdf"));
        Path output = tempDirectory.resolve("output");

        Path runDirectory = new OcrBenchmarkTool(new FailingTesseractRunner()).run(input, output, 0);

        assertThat(runDirectory.resolve("REPORT.md")).exists();
        assertThat(runDirectory.resolve("results.csv")).exists();
        assertThat(Files.walk(runDirectory)
                .filter(path -> path.getFileName().toString().equals("failure.md"))
                .toList()).hasSize(1);
        assertThat(Files.walk(runDirectory)
                .filter(path -> path.getFileName().toString().equals("evaluation.json"))
                .findFirst()).isPresent();
    }

    @Test
    void discoversPdfsRecursivelyInStableOrder() throws Exception {
        Path input = tempDirectory.resolve("input");
        Files.createDirectories(input.resolve("b"));
        Files.createDirectories(input.resolve("a"));
        writeBlankPdf(input.resolve("b").resolve("two.pdf"));
        writeBlankPdf(input.resolve("a").resolve("one.pdf"));
        Files.writeString(input.resolve("ignored.txt"), "ignore");

        List<Path> pdfs = new OcrBenchmarkTool(new FailingTesseractRunner()).discoverPdfs(input, 0);

        assertThat(pdfs).extracting(path -> input.relativize(path).toString())
                .containsExactly(Path.of("a").resolve("one.pdf").toString(), Path.of("b").resolve("two.pdf").toString());
    }

    private void writeBlankPdf(Path pdf) throws IOException {
        try (PDDocument document = new PDDocument()) {
            document.addPage(new PDPage());
            document.save(pdf.toFile());
        }
    }

    private static class FailingTesseractRunner extends ExternalProcessRunner {

        @Override
        public ExternalProcessResult run(List<String> command, Duration timeout, Path workDirectory) {
            if (command.contains("--list-langs")) {
                return new ExternalProcessResult(command, 0, false, "eng\npor\nosd\n", "", 1, null);
            }
            if (command.contains("--version")) {
                return new ExternalProcessResult(command, 0, false, "tesseract 5.5.3\n", "", 1, null);
            }
            if (command.size() >= 3 && command.getFirst().equals("git")) {
                return new ExternalProcessResult(command, 0, false, command.contains("status") ? "" : "abc123\n", "", 1, null);
            }
            if (command.contains("txt")) {
                return new ExternalProcessResult(command, 1, false, "", "simulated OCR failure", 1, null);
            }
            return new ExternalProcessResult(command, 0, false, "", "", 1, null);
        }
    }
}
