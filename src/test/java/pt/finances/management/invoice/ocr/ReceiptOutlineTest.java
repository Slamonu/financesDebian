package pt.finances.management.invoice.ocr;

import org.junit.jupiter.api.Test;
import pt.finances.management.invoice.ocr.Quad.Point;

import java.awt.image.BufferedImage;

import static org.assertj.core.api.Assertions.assertThat;

/** Issue #113: the receipt is found against the table it lies on, or not at all. */
class ReceiptOutlineTest {

    /** 2% of the photo's 400-pixel width: the outline is found in a small copy of the photo, so to within a few pixels. */
    private static final double MAX_CORNER_ERROR = 8.0;

    private static final double[][] TRAPEZOID = {{150, 60}, {330, 75}, {370, 560}, {110, 540}};

    @Test
    void findsAReceiptTurnedOnATable() {
        double[][] corners = ReceiptPhotos.turned(400, 600, 160, 480, 7);

        assertThat(cornerError(find(ReceiptPhotos.receiptOnTable(400, 600, corners)), corners)).isLessThan(MAX_CORNER_ERROR);
    }

    @Test
    void findsAReceiptPhotographedAtAnAngle() {
        assertThat(cornerError(find(ReceiptPhotos.receiptOnTable(400, 600, TRAPEZOID)), TRAPEZOID)).isLessThan(MAX_CORNER_ERROR);
    }

    @Test
    void findsAReceiptInUnevenLight() {
        double[][] corners = ReceiptPhotos.turned(400, 600, 160, 480, -5);
        BufferedImage photo = ReceiptPhotos.withLightFallingOff(ReceiptPhotos.receiptOnTable(400, 600, corners), 0.5);

        assertThat(cornerError(find(photo), corners)).isLessThan(MAX_CORNER_ERROR);
    }

    @Test
    void findsAReceiptThatRunsOffTheTopAndBottomOfThePhoto() {
        double[][] corners = ReceiptPhotos.turned(400, 600, 160, 700, 3);

        assertThat(ReceiptOutline.find(gray(ReceiptPhotos.receiptOnTable(400, 600, corners)))).isPresent();
    }

    @Test
    void aPageThatFillsThePhotoHasNoOutline() {
        assertThat(ReceiptOutline.find(gray(ReceiptPhotos.page(400, 600)))).isEmpty();
    }

    @Test
    void aTableWithoutPaperHasNoOutline() {
        assertThat(ReceiptOutline.find(gray(ReceiptPhotos.withLightFallingOff(ReceiptPhotos.table(400, 600), 0.6)))).isEmpty();
    }

    @Test
    void aTinyPictureHasNoOutline() {
        assertThat(ReceiptOutline.find(gray(ReceiptPhotos.table(10, 10)))).isEmpty();
    }

    private static Quad find(BufferedImage photo) {
        return ReceiptOutline.find(gray(photo)).orElseThrow();
    }

    private static GrayImage gray(BufferedImage photo) {
        return GrayImage.of(photo);
    }

    /** The largest distance between a found corner and the true one. */
    private static double cornerError(Quad found, double[][] corners) {
        Point[] points = {found.topLeft(), found.topRight(), found.bottomRight(), found.bottomLeft()};
        double worst = 0;
        for (int i = 0; i < 4; i++) {
            worst = Math.max(worst, points[i].distanceTo(new Point(corners[i][0], corners[i][1])));
        }
        return worst;
    }
}
