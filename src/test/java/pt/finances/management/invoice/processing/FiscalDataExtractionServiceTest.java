package pt.finances.management.invoice.processing;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class FiscalDataExtractionServiceTest {

    private final FiscalDataExtractionService service = new FiscalDataExtractionService(1, 220);

    @Test
    void parsesPortugueseFiscalQrFields() {
        Map<String, String> fields = service.parsePortugueseFiscalQr("A:505464942*B:123456789*G:FT 2025A350/4943*H:ABCD1234-4943*O:125.00");

        assertThat(fields)
                .containsEntry("A", "505464942")
                .containsEntry("B", "123456789")
                .containsEntry("G", "FT 2025A350/4943")
                .containsEntry("H", "ABCD1234-4943")
                .containsEntry("O", "125.00");
    }

    @Test
    void extractsAtcudFromVisibleText() {
        assertThat(service.extractAtcud("Documento com ATCUD: ABCD1234-4943 no rodape"))
                .isEqualTo("ABCD1234-4943");
    }
}
