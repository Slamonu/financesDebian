package pt.finances.management.invoice.ocr;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Issue #113: shadows and uneven light are evened out, and print stays dark. */
class IlluminationFlattenerTest {

    /** Paper at 235 on the left, in a shadow at 110 on the right, with lines of print (30 in light, 14 in shadow). */
    private static GrayImage paperWithAShadow() {
        GrayImage image = new GrayImage(300, 300);
        for (int y = 0; y < 300; y++) {
            for (int x = 0; x < 300; x++) {
                boolean print = x >= 20 && x < 280 && y % 20 >= 10 && y % 20 < 16;
                boolean shadow = x >= 150;
                image.set(x, y, print ? (shadow ? 14 : 30) : (shadow ? 110 : 235));
            }
        }
        return image;
    }

    private static GrayImage whitePageWithPrint() {
        GrayImage image = new GrayImage(300, 300);
        for (int y = 10; y < 300; y += 20) {
            for (int x = 20; x < 280; x++) {
                for (int dy = 0; dy < 6; dy++) {
                    image.set(x, y + dy, 20);
                }
            }
        }
        return image;
    }

    @Test
    void evensOutAShadowAcrossThePaper() {
        GrayImage flat = IlluminationFlattener.flatten(paperWithAShadow());

        assertThat(Math.abs(paperMean(flat, 20, 120) - paperMean(flat, 180, 280))).isLessThan(12.0);
    }

    @Test
    void printInTheShadowStaysDark() {
        assertThat(IlluminationFlattener.flatten(paperWithAShadow()).get(220, 12)).isLessThan(80);
    }

    @Test
    void aWhitePageStaysWhite() {
        assertThat(IlluminationFlattener.flatten(whitePageWithPrint()).get(150, 5)).isGreaterThanOrEqualTo(250);
    }

    @Test
    void printOnAWhitePageStaysDark() {
        assertThat(IlluminationFlattener.flatten(whitePageWithPrint()).get(150, 12)).isLessThanOrEqualTo(30);
    }

    /** The mean of the paper (rows without print) between the two columns. */
    private static double paperMean(GrayImage image, int fromX, int toX) {
        long sum = 0;
        int count = 0;
        for (int y = 0; y < image.height(); y++) {
            if (y % 20 >= 8 && y % 20 < 18) {
                continue;
            }
            for (int x = fromX; x < toX; x++) {
                sum += image.get(x, y);
                count++;
            }
        }
        return (double) sum / count;
    }
}
