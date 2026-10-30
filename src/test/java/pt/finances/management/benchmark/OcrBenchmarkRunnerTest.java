package pt.finances.management.benchmark;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class OcrBenchmarkRunnerTest {

    @Test
    void runsOnlyWhenExplicitlyEnabled() throws Exception {
        if (!Boolean.getBoolean("ocr.benchmark.enabled")) {
            return;
        }

        String reportDirectory = System.getProperty("ocr.benchmark.report-dir");
        Path runDirectory = reportDirectory == null || reportDirectory.isBlank()
                ? new OcrBenchmarkTool().runFromSystemProperties()
                : new OcrBenchmarkTool().regenerateReports(Path.of(reportDirectory));

        assertThat(runDirectory)
                .isDirectory()
                .isDirectoryContaining("glob:**/REPORT.md")
                .isDirectoryContaining("glob:**/results.json")
                .isDirectoryContaining("glob:**/results.csv");
    }
}
