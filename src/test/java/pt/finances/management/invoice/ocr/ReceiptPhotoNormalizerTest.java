package pt.finances.management.invoice.ocr;

import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Issue #113: a photo is turned upright, cropped to the receipt and straightened, and its light evened out. */
class ReceiptPhotoNormalizerTest {

    private final ReceiptPhotoNormalizer normalizer = new ReceiptPhotoNormalizer();

    private static BufferedImage turnedReceipt() {
        return ReceiptPhotos.receiptOnTable(600, 800, ReceiptPhotos.turned(600, 800, 200, 600, 6));
    }

    @Test
    void cropsThePhotoToTheReceipt() {
        BufferedImage result = normalizer.normalize(turnedReceipt(), ExifOrientation.UPRIGHT).image();

        assertThat((double) result.getHeight() / result.getWidth()).isCloseTo(3.0, within(0.2));
    }

    @Test
    void saysWhenItFoundTheReceipt() {
        assertThat(normalizer.normalize(turnedReceipt(), ExifOrientation.UPRIGHT).receiptFound()).isTrue();
    }

    @Test
    void levelsTheLinesOfPrint() {
        BufferedImage result = normalizer.normalize(turnedReceipt(), ExifOrientation.UPRIGHT).image();

        // A line of print is 84% of the receipt's width: level, one row of pixels runs along most of it.
        assertThat((double) longestDarkRow(result)).isGreaterThan(0.75 * result.getWidth());
    }

    @Test
    void readsTheWholePhotoWhenItFindsNoReceipt() {
        BufferedImage result = normalizer.normalize(ReceiptPhotos.page(300, 400), ExifOrientation.UPRIGHT).image();

        assertThat(List.of(result.getWidth(), result.getHeight())).containsExactly(300, 400);
    }

    @Test
    void saysWhenItFoundNoReceipt() {
        assertThat(normalizer.normalize(ReceiptPhotos.page(300, 400), ExifOrientation.UPRIGHT).receiptFound()).isFalse();
    }

    @Test
    void turnsThePhotoUprightFirst() {
        BufferedImage result = normalizer.normalize(ReceiptPhotos.page(300, 400), 6).image();

        assertThat(List.of(result.getWidth(), result.getHeight())).containsExactly(400, 300);
    }

    @Test
    void saysItTurnedThePhoto() {
        assertThat(normalizer.normalize(ReceiptPhotos.page(300, 400), 6).steps()).contains("turned upright (EXIF orientation 6)");
    }

    @Test
    void shrinksAVeryLargePhoto() {
        BufferedImage result = new ReceiptPhotoNormalizer(400).normalize(ReceiptPhotos.page(800, 600), ExifOrientation.UPRIGHT).image();

        assertThat(Math.max(result.getWidth(), result.getHeight())).isEqualTo(400);
    }

    @Test
    void shrinksAVeryLargeReceipt() {
        BufferedImage result = new ReceiptPhotoNormalizer(300).normalize(turnedReceipt(), ExifOrientation.UPRIGHT).image();

        assertThat(Math.max(result.getWidth(), result.getHeight())).isEqualTo(300);
    }

    @Test
    void givesAGrayImage() {
        assertThat(normalizer.normalize(turnedReceipt(), ExifOrientation.UPRIGHT).image().getType())
                .isEqualTo(BufferedImage.TYPE_BYTE_GRAY);
    }

    /** The longest run of dark pixels along any one row. */
    private static int longestDarkRow(BufferedImage image) {
        int longest = 0;
        for (int y = 0; y < image.getHeight(); y++) {
            int run = 0;
            for (int x = 0; x < image.getWidth(); x++) {
                run = (image.getRaster().getSample(x, y, 0) < 128) ? run + 1 : 0;
                longest = Math.max(longest, run);
            }
        }
        return longest;
    }
}
