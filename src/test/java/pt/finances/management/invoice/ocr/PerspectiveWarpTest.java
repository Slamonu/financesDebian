package pt.finances.management.invoice.ocr;

import org.junit.jupiter.api.Test;
import pt.finances.management.invoice.ocr.Quad.Point;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Issue #113: a four-sided area of a photo is straightened into a rectangle. */
class PerspectiveWarpTest {

    @Test
    void theWholePhotoComesBackAsItWas() {
        GrayImage photo = new GrayImage(40, 30);
        photo.set(10, 5, 0);

        GrayImage result = PerspectiveWarp.warp(photo, quad(0, 0, 39, 0, 39, 29, 0, 29), 40, 30);

        assertThat(result.get(10, 5)).isZero();
    }

    @Test
    void straightensATrapezoid() {
        BufferedImage picture = new BufferedImage(200, 200, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = picture.createGraphics();
        graphics.setColor(Color.WHITE);
        graphics.fillRect(0, 0, 200, 200);
        graphics.setColor(Color.BLACK);
        graphics.fillPolygon(new int[]{60, 140, 190, 10}, new int[]{20, 20, 180, 180}, 4);
        graphics.dispose();

        GrayImage result = PerspectiveWarp.warp(GrayImage.of(picture), quad(66, 26, 134, 26, 180, 174, 20, 174), 50, 50);

        assertThat(mean(result)).isLessThan(10.0);
    }

    @Test
    void whatLiesOutsideThePhotoIsWhite() {
        GrayImage black = new GrayImage(10, 10);
        for (int y = 0; y < 10; y++) {
            for (int x = 0; x < 10; x++) {
                black.set(x, y, 0);
            }
        }

        GrayImage result = PerspectiveWarp.warp(black, quad(-20, -20, 9, -20, 9, 9, -20, 9), 30, 30);

        assertThat(result.get(0, 0)).isEqualTo(255);
    }

    @Test
    void refusesAResultNarrowerThanTwoPixels() {
        assertThatThrownBy(() -> PerspectiveWarp.warp(new GrayImage(10, 10), quad(0, 0, 9, 0, 9, 9, 0, 9), 1, 5))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void refusesCornersThatAreAllInOnePlace() {
        assertThatThrownBy(() -> PerspectiveWarp.warp(new GrayImage(10, 10), quad(5, 5, 5, 5, 5, 5, 5, 5), 5, 5))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static Quad quad(double... xy) {
        return new Quad(new Point(xy[0], xy[1]), new Point(xy[2], xy[3]), new Point(xy[4], xy[5]), new Point(xy[6], xy[7]));
    }

    private static double mean(GrayImage image) {
        long sum = 0;
        for (int y = 0; y < image.height(); y++) {
            for (int x = 0; x < image.width(); x++) {
                sum += image.get(x, y);
            }
        }
        return (double) sum / (image.width() * image.height());
    }
}
