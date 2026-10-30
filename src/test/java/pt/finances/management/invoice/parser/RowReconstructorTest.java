package pt.finances.management.invoice.parser;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import pt.finances.management.invoice.model.ReconstructedRow;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class RowReconstructorTest {

    private static final String EMBEDDED_TRANSACTIONS = "Debito a 2025-08-14 no cartao n 4050679 1,80 2025-08-13 18:05 Alfena P32 (23% 0,55 0,00 2025-08-08 21:06 Maia P30 23% 0,90 0,00";

    private final RowReconstructor reconstructor = new RowReconstructor();

    @Test
    void splitsEmbeddedDatedTransactionSegments() {
        assertThat(reconstructEmbeddedTransactions()).hasSize(3);
    }

    @ParameterizedTest(name = "row {0} starts with \"{1}\"")
    @CsvSource({
            "0, Debito a",
            "1, 2025-08-13 18:05",
            "2, 2025-08-08 21:06"
    })
    void eachSplitSegmentStartsAtItsOwnTransaction(int index, String expectedStart) {
        assertThat(reconstructEmbeddedTransactions().get(index).rawText()).startsWith(expectedStart);
    }

    private List<ReconstructedRow> reconstructEmbeddedTransactions() {
        return reconstructor.reconstruct(EMBEDDED_TRANSACTIONS, List.of());
    }
}
