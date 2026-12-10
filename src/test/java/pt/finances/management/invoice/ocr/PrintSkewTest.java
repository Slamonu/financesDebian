package pt.finances.management.invoice.ocr;

import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Issue #113: print still tilted after the receipt was straightened is levelled. */
class PrintSkewTest {

    /** A white 600 x 400 page with 500-pixel lines of print, turned by {@code degrees} (positive: downhill to the right). */
    static GrayImage printTurnedBy(double degrees) {
        BufferedImage page = new BufferedImage(600, 400, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = page.createGraphics();
        graphics.setColor(Color.WHITE);
        graphics.fillRect(0, 0, 600, 400);
        graphics.rotate(Math.toRadians(degrees), 300, 200);
        graphics.setColor(Color.BLACK);
        for (int y = 60; y < 340; y += 24) {
            graphics.fillRect(50, y, 500, 8);
        }
        graphics.dispose();
        return GrayImage.of(page);
    }

    @Test
    void findsTheAngleOfPrintRunningDownhill() {
        assertThat(PrintSkew.angleOf(printTurnedBy(3))).isCloseTo(3.0, within(0.25));
    }

    @Test
    void findsTheAngleOfPrintRunningUphill() {
        assertThat(PrintSkew.angleOf(printTurnedBy(-2))).isCloseTo(-2.0, within(0.25));
    }

    @Test
    void levelPrintHasNoAngle() {
        assertThat(PrintSkew.angleOf(printTurnedBy(0))).isZero();
    }

    @Test
    void aBlankPageHasNoAngle() {
        assertThat(PrintSkew.angleOf(new GrayImage(600, 400))).isZero();
    }

    @Test
    void levelledPrintRunsAlongOneRow() {
        GrayImage tilted = printTurnedBy(3);

        assertThat(longestDarkRow(PrintSkew.levelled(tilted, PrintSkew.angleOf(tilted)))).isGreaterThan(450);
    }

    @Test
    void levellingWidensTheCanvasToKeepEveryCorner() {
        GrayImage levelled = PrintSkew.levelled(printTurnedBy(3), 3);

        assertThat(List.of(levelled.width(), levelled.height())).containsExactly(621, 431);
    }

    @Test
    void theNewCornersOfTheCanvasAreWhite() {
        assertThat(PrintSkew.levelled(printTurnedBy(3), 3).get(0, 0)).isEqualTo(255);
    }

    @Test
    void preparingAPhotoLevelsTiltedPrint() {
        BufferedImage photo = printTurnedBy(3).toBufferedImage();

        assertThat(new ReceiptPhotoNormalizer().normalize(photo, ExifOrientation.UPRIGHT).steps())
                .contains("levelled the print (3.0 degrees)");
    }

    @Test
    void preparingAPhotoLeavesLevelPrintAlone() {
        BufferedImage photo = printTurnedBy(0).toBufferedImage();

        assertThat(new ReceiptPhotoNormalizer().normalize(photo, ExifOrientation.UPRIGHT).steps())
                .noneMatch(step -> step.startsWith("levelled"));
    }

    private static int longestDarkRow(GrayImage image) {
        int longest = 0;
        for (int y = 0; y < image.height(); y++) {
            int run = 0;
            for (int x = 0; x < image.width(); x++) {
                run = image.get(x, y) < 128 ? run + 1 : 0;
                longest = Math.max(longest, run);
            }
        }
        return longest;
    }
}
