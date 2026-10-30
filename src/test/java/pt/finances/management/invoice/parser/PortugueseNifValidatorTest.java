package pt.finances.management.invoice.parser;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class PortugueseNifValidatorTest {

    private final PortugueseNifValidator validator = new PortugueseNifValidator();

    @ParameterizedTest(name = "\"{0}\"")
    @ValueSource(strings = {"500000000", "502464046"})
    void validatesPortugueseNifFormatAndChecksum(String nif) {
        assertThat(validator.isValid(nif)).isTrue();
    }

    @ParameterizedTest(name = "\"{0}\"")
    @ValueSource(strings = {"50294034", "502464044"})
    void rejectsMalformedOrChecksumInvalidNifs(String nif) {
        assertThat(validator.isValid(nif)).isFalse();
    }

    @ParameterizedTest(name = "\"{0}\" -> {1}")
    @CsvSource({
            "502464046, true",
            "502464044, true",
            "50294034, false"
    })
    void formatCheckRequiresNineDigitsRegardlessOfChecksum(String nif, boolean expected) {
        assertThat(validator.hasValidFormat(nif)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "\"{0}\" -> {1}")
    @CsvSource({
            "502464046, true",
            "502464044, false"
    })
    void checksumCheckVerifiesCheckDigit(String nif, boolean expected) {
        assertThat(validator.hasValidChecksum(nif)).isEqualTo(expected);
    }
}
