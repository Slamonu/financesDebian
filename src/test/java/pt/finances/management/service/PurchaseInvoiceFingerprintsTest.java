package pt.finances.management.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The SHA-256 of a purchase invoice's file and its ATCUD identify an invoice that was already saved (#17,
 * INV-PUR-8, INV-PUR-9).
 */
class PurchaseInvoiceFingerprintsTest {

    @Test
    void theFileFingerprintIsTheLowerCaseHexSha256OfItsContent() {
        assertThat(PurchaseInvoiceFingerprints.sha256Hex("abc".getBytes(StandardCharsets.US_ASCII)))
                .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
    }

    @Test
    void anUploadIsFingerprintedByItsContent() {
        MockMultipartFile upload = new MockMultipartFile("file", "talao.pdf", "application/pdf",
                "abc".getBytes(StandardCharsets.US_ASCII));

        assertThat(PurchaseInvoiceFingerprints.sha256Hex(upload))
                .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
    }

    @Test
    void noUploadHasNoFingerprint() {
        assertThat(PurchaseInvoiceFingerprints.sha256Hex((MockMultipartFile) null)).isNull();
    }

    @Test
    void anAtcudIsStoredWithoutSpacesAndInUpperCase() {
        assertThat(PurchaseInvoiceFingerprints.normalizeAtcud(" jfbtxrks - 1234 ")).isEqualTo("JFBTXRKS-1234");
    }

    @ParameterizedTest(name = "\"{0}\"")
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "0", " 0 "})
    void aMissingAtcudOrZeroMeansNone(String atcud) {
        assertThat(PurchaseInvoiceFingerprints.normalizeAtcud(atcud)).isNull();
    }

    @ParameterizedTest(name = "\"{0}\"")
    @ValueSource(strings = {"ABC-1", "JFBTXRKS", "JFBTXRKS-", "JFBTXRKS-12A", "JFB_TXRKS-1"})
    void anAtcudThatDoesNotLookLikeOneIsRejected(String atcud) {
        assertThatThrownBy(() -> PurchaseInvoiceFingerprints.normalizeAtcud(atcud))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("ATCUD must look like ABCD1234-123");
    }

    @Test
    void anAtcudLongerThan100CharactersIsRejected() {
        String atcud = "A".repeat(95) + "-123456";

        assertThatThrownBy(() -> PurchaseInvoiceFingerprints.normalizeAtcud(atcud))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("ATCUD must look like ABCD1234-123");
    }

    @Test
    void anAtcudReadFromAnInvoiceIsKeptWhenItLooksLikeOne() {
        assertThat(PurchaseInvoiceFingerprints.atcudOrNull("jfbtxrks-77")).isEqualTo("JFBTXRKS-77");
    }

    @Test
    void anAtcudReadFromAnInvoiceIsDroppedWhenItDoesNotLookLikeOne() {
        assertThat(PurchaseInvoiceFingerprints.atcudOrNull("ATCUD")).isNull();
    }
}
