package pt.finances.management.invoice.ocr;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Issue #113: a photo is read the way the phone was held, from its EXIF orientation. */
class ExifOrientationTest {

    @Test
    void readsTheOrientationOfABigEndianExifBlock() {
        assertThat(ExifOrientation.read(jpegWithOrientation(6, false))).isEqualTo(6);
    }

    @Test
    void readsTheOrientationOfALittleEndianExifBlock() {
        assertThat(ExifOrientation.read(jpegWithOrientation(8, true))).isEqualTo(8);
    }

    @Test
    void aJpegWithoutExifIsUpright() {
        assertThat(ExifOrientation.read(ReceiptPhotos.jpeg(ReceiptPhotos.table(8, 8)))).isEqualTo(ExifOrientation.UPRIGHT);
    }

    @Test
    void aPngIsUpright() {
        assertThat(ExifOrientation.read(ReceiptPhotos.png(ReceiptPhotos.table(8, 8)))).isEqualTo(ExifOrientation.UPRIGHT);
    }

    @Test
    void aCutOffExifBlockIsUpright() {
        assertThat(ExifOrientation.read(Arrays.copyOf(jpegWithOrientation(6, false), 30))).isEqualTo(ExifOrientation.UPRIGHT);
    }

    @Test
    void anOrientationOutsideOneToEightIsUpright() {
        assertThat(ExifOrientation.read(jpegWithOrientation(9, false))).isEqualTo(ExifOrientation.UPRIGHT);
    }

    @Test
    void noBytesAreUpright() {
        assertThat(ExifOrientation.read(new byte[0])).isEqualTo(ExifOrientation.UPRIGHT);
    }

    @Test
    void orientation6TurnsThePhotoClockwise() {
        assertThat(ExifOrientation.upright(markedTopLeft(), 6).get(1, 0)).isZero();
    }

    @Test
    void orientation6SwapsWidthAndHeight() {
        GrayImage shown = ExifOrientation.upright(markedTopLeft(), 6);

        assertThat(List.of(shown.width(), shown.height())).containsExactly(2, 3);
    }

    @Test
    void orientation8TurnsThePhotoAnticlockwise() {
        assertThat(ExifOrientation.upright(markedTopLeft(), 8).get(0, 2)).isZero();
    }

    @Test
    void orientation3TurnsThePhotoUpsideDown() {
        assertThat(ExifOrientation.upright(markedTopLeft(), 3).get(2, 1)).isZero();
    }

    @Test
    void orientation2MirrorsThePhoto() {
        assertThat(ExifOrientation.upright(markedTopLeft(), 2).get(2, 0)).isZero();
    }

    @Test
    void anUprightPhotoIsLeftAsItIs() {
        assertThat(ExifOrientation.upright(markedTopLeft(), ExifOrientation.UPRIGHT).get(0, 0)).isZero();
    }

    /** A white 3 x 2 image whose top left pixel is black. */
    private static GrayImage markedTopLeft() {
        GrayImage image = new GrayImage(3, 2);
        image.set(0, 0, 0);
        return image;
    }

    /** A JPEG with an EXIF block holding just the orientation, as a phone writes it. */
    static byte[] jpegWithOrientation(int orientation, boolean littleEndian) {
        byte[] jpeg = ReceiptPhotos.jpeg(ReceiptPhotos.table(8, 8));
        ByteArrayOutputStream tiff = new ByteArrayOutputStream();
        tiff.writeBytes(littleEndian ? new byte[]{'I', 'I', 42, 0, 8, 0, 0, 0} : new byte[]{'M', 'M', 0, 42, 0, 0, 0, 8});
        tiff.writeBytes(short16(1, littleEndian));
        tiff.writeBytes(short16(0x0112, littleEndian));
        tiff.writeBytes(short16(3, littleEndian));
        tiff.writeBytes(littleEndian ? new byte[]{1, 0, 0, 0} : new byte[]{0, 0, 0, 1});
        tiff.writeBytes(short16(orientation, littleEndian));
        tiff.writeBytes(new byte[]{0, 0, 0, 0, 0, 0});
        byte[] exif = tiff.toByteArray();
        int length = 2 + 6 + exif.length;

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.writeBytes(new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE1, (byte) (length >> 8), (byte) length});
        out.writeBytes(new byte[]{'E', 'x', 'i', 'f', 0, 0});
        out.writeBytes(exif);
        out.write(jpeg, 2, jpeg.length - 2);
        return out.toByteArray();
    }

    private static byte[] short16(int value, boolean littleEndian) {
        return littleEndian ? new byte[]{(byte) value, (byte) (value >> 8)} : new byte[]{(byte) (value >> 8), (byte) value};
    }
}
