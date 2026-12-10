package pt.finances.management.benchmark;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import pt.finances.management.service.InvoiceImportDraftService;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Runs the draft benchmark (#21, #22) when asked to: {@code -Ddraft.benchmark.enabled=true}. It reads real receipts with
 * Tesseract, so it is skipped in every normal test run. See README, "Measuring the import draft".
 */
@EnabledIfSystemProperty(named = "draft.benchmark.enabled", matches = "true")
@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:draft-benchmark")
class DraftBenchmarkRunnerTest {

    @Autowired
    private InvoiceImportDraftService draftService;

    @Test
    void writesTheReport() throws Exception {
        Path runDirectory = new DraftBenchmark(draftService).runFromSystemProperties();

        assertThat(runDirectory.resolve("REPORT.md")).isRegularFile();
    }
}
