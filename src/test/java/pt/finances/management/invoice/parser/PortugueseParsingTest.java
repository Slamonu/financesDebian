package pt.finances.management.invoice.parser;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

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

    @ParameterizedTest(name = "\"{0}\" -> {1}")
    @CsvSource(delimiter = '|', value = {
            "1.234,56 | 1234.56",
            "54,51    | 54.51"
    })
    void parsesPortugueseDecimalCommaAndThousandsSeparators(String text, BigDecimal expected) {
        assertThat(numberParser.parseMoney(text)).contains(expected);
    }

    @Test
    void parsesPortugueseDecimalCommaInPlainDecimals() {
        assertThat(numberParser.parseDecimal("1,579")).contains(new BigDecimal("1.579"));
    }

    @Test
    void parsesLocalPortugueseDates() {
        assertThat(dateParser.firstDate("Data de emissão: 05/08/2026")).contains("2026-08-05");
    }
}
