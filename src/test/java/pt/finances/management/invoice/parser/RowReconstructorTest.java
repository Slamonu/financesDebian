package pt.finances.management.invoice.parser;

import org.junit.jupiter.api.Test;
import pt.finances.management.invoice.model.ReconstructedRow;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class RowReconstructorTest {

    private final RowReconstructor reconstructor = new RowReconstructor();

    @Test
    void splitsEmbeddedDatedTransactionSegments() {
        String text = "Debito a 2025-08-14 no cartao n 4050679 1,80 2025-08-13 18:05 Alfena P32 (23% 0,55 0,00 2025-08-08 21:06 Maia P30 23% 0,90 0,00";

        List<ReconstructedRow> rows = reconstructor.reconstruct(text, List.of());

        assertThat(rows).hasSize(3);
        assertThat(rows.get(0).rawText()).startsWith("Debito a");
        assertThat(rows.get(1).rawText()).startsWith("2025-08-13 18:05");
        assertThat(rows.get(2).rawText()).startsWith("2025-08-08 21:06");
    }
}
