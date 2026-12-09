package pt.finances.management.service;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Issue #111 (INV-PUR-11): how a line text read from an invoice is normalised to find its product link. */
class ProductLinkKeysTest {

    @Test
    void keepsAPlainNameInUpperCase() {
        assertThat(ProductLinkKeys.key("Batata Frita Light")).isEqualTo("BATATA FRITA LIGHT");
    }

    @Test
    void collapsesExtraSpaces() {
        assertThat(ProductLinkKeys.key("  BATATA   FRITA  LIGHT ")).isEqualTo("BATATA FRITA LIGHT");
    }

    @Test
    void dropsTheQuantityPrintedBeforeTheName() {
        assertThat(ProductLinkKeys.key("1 BATATA FRITA LIGHT")).isEqualTo("BATATA FRITA LIGHT");
    }

    @Test
    void dropsADecimalQuantityPrintedBeforeTheName() {
        assertThat(ProductLinkKeys.key("0,510 ROMA")).isEqualTo("ROMA");
    }

    @Test
    void dropsAStrayBarAndTrailingPunctuation() {
        assertThat(ProductLinkKeys.key("| MELÃO BRANCO C.")).isEqualTo("MELÃO BRANCO C");
    }

    @Test
    void dropsPunctuationBetweenWords() {
        assertThat(ProductLinkKeys.key("2 +PROT MANGA-MARACUJA")).isEqualTo("PROT MANGA MARACUJA");
    }

    @Test
    void keepsNumbersThatArePartOfTheName() {
        assertThat(ProductLinkKeys.key("LEITE MAGRO 1L")).isEqualTo("LEITE MAGRO 1L");
    }

    @Test
    void aNameThatIsOnlyANumberIsKept() {
        assertThat(ProductLinkKeys.key("7UP")).isEqualTo("7UP");
    }

    @Test
    void noTextHasNoKey() {
        assertThat(ProductLinkKeys.key(null)).isNull();
    }

    @Test
    void onlyPunctuationHasNoKey() {
        assertThat(ProductLinkKeys.key(" | . - ")).isNull();
    }

    @Test
    void aLongTextIsCutTo255Characters() {
        assertThat(ProductLinkKeys.key("A".repeat(300))).hasSize(255);
    }
}
