package pt.finances.management.benchmark;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class OcrBenchmarkReportWriterTest {

    @TempDir
    Path tempDirectory;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void aggregatesEvaluationsIntoJsonResults() throws Exception {
        writeReportsForEvaluatedInvoice();

        assertThat(tempDirectory.resolve("results.json")).exists();
    }

    @Test
    void aggregatesEvaluationsIntoCsvResults() throws Exception {
        writeReportsForEvaluatedInvoice();

        assertThat(tempDirectory.resolve("results.csv")).content().contains(
                "filename,relativePath,status,pages",
                "invoice.pdf",
                "YES"
        );
    }

    @Test
    void aggregatesEvaluationsIntoMarkdownReport() throws Exception {
        writeReportsForEvaluatedInvoice();

        assertThat(tempDirectory.resolve("REPORT.md")).content().contains(
                "# OCR Benchmark Report",
                "Total PDFs: 1",
                "Total amount: 1/1 correctly captured",
                "I -> T"
        );
    }

    private void writeReportsForEvaluatedInvoice() throws IOException {
        Path invoiceDirectory = tempDirectory.resolve("001-test");
        Files.createDirectories(invoiceDirectory);
        Files.writeString(
                invoiceDirectory.resolve("evaluation.json"),
                objectMapper.writeValueAsString(evaluated()),
                StandardCharsets.UTF_8
        );

        new OcrBenchmarkReportWriter().writeReports(tempDirectory, metadata());
    }

    private OcrBenchmarkEvaluation evaluated() {
        return new OcrBenchmarkEvaluation(
                "1",
                "baseline-test",
                "EVALUATED",
                "invoice.pdf",
                "invoice.pdf",
                1,
                null,
                null,
                8,
                List.of("small text"),
                7,
                9,
                8,
                6,
                0,
                1,
                0,
                1,
                2,
                true,
                true,
                true,
                true,
                true,
                true,
                true,
                true,
                true,
                true,
                true,
                2,
                2,
                2,
                "YES",
                "0.03",
                "0.10",
                "CLEAR fields only",
                List.of(new OcrBenchmarkEvaluation.FieldComparison("Total", "12,50", "CLEAR", "12,50", "Correct", null)),
                List.of(new OcrBenchmarkEvaluation.LineItemComparison("Milk | 1 | 0,95", "CLEAR", "Milk | 1 | 0,95", "Excellent", null)),
                List.of(new OcrBenchmarkEvaluation.OcrError("IVA", "CLEAR", "TVA", "MINOR", "I interpreted as T", "I -> T", false)),
                List.of(),
                List.of("crop receipt before OCR"),
                "Evaluated test fixture"
        );
    }

    private OcrBenchmarkReportWriter.BenchmarkRunMetadata metadata() {
        return new OcrBenchmarkReportWriter.BenchmarkRunMetadata(
                "1.1.8-SNAPSHOT",
                "abc123",
                true,
                "tesseract 5.5.3",
                "por+eng",
                "3.0.4",
                300,
                6,
                true,
                false,
                "NONE",
                0,
                "21",
                "Windows"
        );
    }
}
