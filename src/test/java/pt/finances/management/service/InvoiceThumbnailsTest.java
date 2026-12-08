package pt.finances.management.service;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;

/** Issue #106: the small JPEG shown for a saved purchase invoice. */
class InvoiceThumbnailsTest {

    private final InvoiceThumbnails thumbnails = new InvoiceThumbnails();

    @Test
    void aLargeImageIsShrunkSoItsLongestSideIs320Pixels() throws IOException {
        BufferedImage thumbnail = thumbnailOf(png(1000, 2000), "image/png");

        assertThat(thumbnail.getHeight()).isEqualTo(320);
    }

    @Test
    void aLargeImageKeepsItsAspectRatio() throws IOException {
        BufferedImage thumbnail = thumbnailOf(png(1000, 2000), "image/png");

        assertThat(thumbnail.getWidth()).isEqualTo(160);
    }

    @Test
    void aSmallImageIsNotEnlarged() throws IOException {
        BufferedImage thumbnail = thumbnailOf(png(100, 50), "image/png");

        assertThat(thumbnail.getWidth()).isEqualTo(100);
    }

    @Test
    void theThumbnailIsAJpeg() throws IOException {
        byte[] thumbnail = thumbnails.thumbnail(png(100, 50), "image/png").orElseThrow();

        assertThat(Arrays.copyOf(thumbnail, 2)).containsExactly(0xFF, 0xD8);
    }

    @Test
    void aTransparentImageIsShownOnWhite() throws IOException {
        BufferedImage thumbnail = thumbnailOf(transparentPng(), "image/png");

        assertThat(thumbnail.getRGB(5, 5) & 0xFFFFFF).isGreaterThanOrEqualTo(0xF0F0F0);
    }

    @Test
    void aPdfShowsItsFirstPageShrunkToTheLongestSide() throws IOException {
        BufferedImage thumbnail = thumbnailOf(a4Pdf(), "application/pdf");

        assertThat(thumbnail.getHeight()).isEqualTo(320);
    }

    @Test
    void aPhotoTakenSidewaysIsTurnedUprightByItsExifOrientation() throws IOException {
        BufferedImage thumbnail = thumbnailOf(jpegWithOrientation(200, 100, 6), "image/jpeg");

        assertThat(thumbnail.getWidth()).isEqualTo(100);
    }

    @Test
    void aPhotoWithoutExifOrientationKeepsItsShape() throws IOException {
        BufferedImage thumbnail = thumbnailOf(jpegWithOrientation(200, 100, 1), "image/jpeg");

        assertThat(thumbnail.getWidth()).isEqualTo(200);
    }

    @Test
    void aFileThatIsNotAReadableImageHasNoThumbnail() {
        byte[] notAnImage = {(byte) 0x89, 'P', 'N', 'G', 0x0d, 0x0a, 0x1a, 0x0a, 'p', 'n', 'g'};

        assertThat(thumbnails.thumbnail(notAnImage, "image/png")).isEmpty();
    }

    @Test
    void aBrokenPdfHasNoThumbnail() {
        assertThat(thumbnails.thumbnail("%PDF-1.4 broken".getBytes(), "application/pdf")).isEmpty();
    }

    @Test
    void anEmptyFileHasNoThumbnail() {
        assertThat(thumbnails.thumbnail(new byte[0], "image/jpeg")).isEmpty();
    }

    private BufferedImage thumbnailOf(byte[] data, String contentType) throws IOException {
        return ImageIO.read(new ByteArrayInputStream(thumbnails.thumbnail(data, contentType).orElseThrow()));
    }

    private static byte[] png(int width, int height) throws IOException {
        return encode(new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), "png");
    }

    private static byte[] transparentPng() throws IOException {
        return encode(new BufferedImage(10, 10, BufferedImage.TYPE_INT_ARGB), "png");
    }

    private static byte[] encode(BufferedImage image, String format) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ImageIO.write(image, format, output);
        return output.toByteArray();
    }

    private static byte[] a4Pdf() throws IOException {
        try (PDDocument document = new PDDocument()) {
            document.addPage(new PDPage(PDRectangle.A4));
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            document.save(output);
            return output.toByteArray();
        }
    }

    /** A JPEG with an EXIF APP1 segment, right after the start-of-image marker, holding only the orientation tag. */
    private static byte[] jpegWithOrientation(int width, int height, int orientation) throws IOException {
        byte[] jpeg = encode(new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), "jpg");
        byte[] exif = {
                'E', 'x', 'i', 'f', 0, 0,
                'M', 'M', 0, 42, 0, 0, 0, 8,          // big-endian TIFF header, first IFD at offset 8
                0, 1,                                  // one entry
                0x01, 0x12, 0, 3, 0, 0, 0, 1,          // Orientation, SHORT, count 1
                0, (byte) orientation, 0, 0,           // value
                0, 0, 0, 0                             // no next IFD
        };
        int length = exif.length + 2;
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        output.write(jpeg, 0, 2);
        output.write(new byte[]{(byte) 0xFF, (byte) 0xE1, (byte) (length >> 8), (byte) length});
        output.write(exif);
        output.write(jpeg, 2, jpeg.length - 2);
        return output.toByteArray();
    }
}
