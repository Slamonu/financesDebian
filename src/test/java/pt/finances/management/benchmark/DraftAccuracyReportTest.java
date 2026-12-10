package pt.finances.management.benchmark;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static pt.finances.management.benchmark.DraftAccuracyFixtures.QR_READ;
import static pt.finances.management.benchmark.DraftAccuracyFixtures.draft;
import static pt.finances.management.benchmark.DraftAccuracyFixtures.line;
import static pt.finances.management.benchmark.DraftAccuracyFixtures.saved;
import static pt.finances.management.benchmark.DraftAccuracyFixtures.savedInvoice;

/** Issue #22: the benchmark's report, from the scores of every receipt. */
class DraftAccuracyReportTest {

    /* 1 of 2 lines found, total wrong, QR not read; then 1 of 1 found, total right, QR read: 2 of 3 lines found. */
    private final List<InvoiceScore> scores = List.of(
            DraftAccuracy.score(savedInvoice("514038942", "2025-08-31",
                            saved("Melancia", "1", "4.08", "4.08"), saved("Batata frita", "1", "1.30", "1.30")),
                    draft(null, "2025-08-31", "8.54", line("1 MELANCIA", "1", "4.08", "4.08")), 1200),
            DraftAccuracy.score(savedInvoice("502964014", "2026-06-20", saved("Gasolina 95, Paços", "22.67", "2.019", "45.77")),
                    draft("502964014", "2026-06-20", "45.77", List.of(QR_READ), line("EFITEC95PREM", "22.67", "2.019", "45.77")), 800));

    @Test
    void theReportGivesTheShareOfSavedLinesFound() {
        assertThat(DraftAccuracyReport.markdown(scores, "run-1")).contains("| Lines found | 2 of 3 (66.7%) |");
    }

    @Test
    void theReportGivesTheShareOfRightTotals() {
        assertThat(DraftAccuracyReport.markdown(scores, "run-1")).contains("| Total right | 1 of 2 (50.0%) |");
    }

    @Test
    void theReportSplitsTheReceiptsByWhetherTheFiscalQrWasRead() {
        assertThat(DraftAccuracyReport.markdown(scores, "run-1")).contains("| QR code read | 1 |");
    }

    @Test
    void theReportHasARowPerStore() {
        assertThat(DraftAccuracyReport.markdown(scores, "run-1")).contains("| Mercadona Paços de Ferreira | 2 |");
    }

    @Test
    void theResultsHaveAHeaderAndOneRowPerReceipt() {
        assertThat(DraftAccuracyReport.resultsCsv(scores).lines()).hasSize(3);
    }

    @Test
    void textWithACommaIsQuotedInTheCsv() {
        assertThat(DraftAccuracyReport.linesCsv(scores)).contains("\"Gasolina 95, Paços\"");
    }
}
