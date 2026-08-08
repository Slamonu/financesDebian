package pt.finances.management.invoice.parser;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PortugueseNifValidatorTest {

    private final PortugueseNifValidator validator = new PortugueseNifValidator();

    @Test
    void validatesPortugueseNifFormatAndChecksum() {
        assertThat(validator.isValid("500000000")).isTrue();
        assertThat(validator.isValid("502464046")).isTrue();
        assertThat(validator.hasValidFormat("502464046")).isTrue();
        assertThat(validator.hasValidChecksum("502464046")).isTrue();
    }

    @Test
    void rejectsMalformedOrChecksumInvalidNifs() {
        assertThat(validator.isValid("50294034")).isFalse();
        assertThat(validator.hasValidFormat("50294034")).isFalse();
        assertThat(validator.isValid("502464044")).isFalse();
        assertThat(validator.hasValidFormat("502464044")).isTrue();
        assertThat(validator.hasValidChecksum("502464044")).isFalse();
    }
}
