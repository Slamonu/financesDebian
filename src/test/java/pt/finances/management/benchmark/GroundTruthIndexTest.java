package pt.finances.management.benchmark;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Issue #113: a receipt is found by its SHA-256, or a photo by the name of the scan of the same receipt. */
class GroundTruthIndexTest {

    private final GroundTruthIndex index = new GroundTruthIndex(GroundTruth.parse("""
            [{"id":7,"sha256":"aa11","filename":"Image_20260805_0101.pdf","lines":[]},
             {"id":8,"sha256":"bb22","filename":"Image_20260805_0102.pdf","lines":[]}]
            """));

    @Test
    void findsAReceiptByItsSha256() {
        assertThat(index.find("aa11", "anything.pdf").id()).isEqualTo(7L);
    }

    @Test
    void findsAPhotoByTheNameOfTheScan() {
        assertThat(index.find("ffff", "Image_20260805_0102.jpg").id()).isEqualTo(8L);
    }

    @Test
    void theSha256WinsOverTheName() {
        assertThat(index.find("aa11", "Image_20260805_0102.jpg").id()).isEqualTo(7L);
    }

    @Test
    void anUnknownReceiptIsNotFound() {
        assertThat(index.find("ffff", "Image_19990101_0001.jpg")).isNull();
    }
}
