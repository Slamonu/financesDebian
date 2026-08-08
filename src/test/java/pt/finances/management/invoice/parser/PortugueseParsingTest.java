package pt.finances.management.invoice.parser;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

class PortugueseParsingTest {

    private final PortugueseNumberParser numberParser = new PortugueseNumberParser();
    private final PortugueseDateParser dateParser = new PortugueseDateParser();

    @Test
    void normalizesAccentsForClassification() {
        assertThat(TextNormalizer.normalize("CARTÃO REFERÊNCIA INCIDÊNCIA"))
                .isEqualTo("cartao referencia incidencia");
    }

    @Test
    void parsesPortugueseDecimalCommaAndThousandsSeparators() {
        assertThat(numberParser.parseMoney("1.234,56")).contains(new BigDecimal("1234.56"));
        assertThat(numberParser.parseMoney("54,51")).contains(new BigDecimal("54.51"));
        assertThat(numberParser.parseDecimal("1,579")).contains(new BigDecimal("1.579"));
    }

    @Test
    void parsesLocalPortugueseDates() {
        assertThat(dateParser.firstDate("Data de emissão: 05/08/2026")).contains("2026-08-05");
    }
}
