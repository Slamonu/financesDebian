package pt.finances.management.invoice.ocr;

import java.util.Arrays;

/**
 * Levels print that is still tilted after the receipt was straightened (#113): a receipt slightly crooked when it was
 * scanned or printed, a corner of the outline found a few pixels off, a curled receipt. The OCR line reader pairs each
 * product with its price by height, so even 2 degrees across a receipt puts the price on the next line.
 * <p>
 * The angle is the one, within {@value #MAX_DEGREES} degrees either way, at which the dark pixels pile up into the
 * fewest, fullest rows (projection profile): lines of print are level when each falls into rows of its own.
 */
final class PrintSkew {

    static final double MAX_DEGREES = 6;
    private static final double STEP_DEGREES = 0.2;
    /** Below this the print is left as it is: turning it would only blur it. */
    static final double MIN_DEGREES = 0.3;
    private static final int DARK = 128;
    private static final int MIN_DARK_PIXELS = 200;

    private PrintSkew() {
    }

    /**
     * The angle the print is turned by, in degrees: positive when lines run downhill to the right. Zero when there is
     * too little print to tell.
     */
    static double angleOf(GrayImage image) {
        GrayImage small = image.shrunkBy(Math.max(1, (int) Math.round(image.width() / 600.0)));
        int width = small.width();
        int height = small.height();
        int count = 0;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                if (small.get(x, y) < DARK) {
                    count++;
                }
            }
        }
        if (count < MIN_DARK_PIXELS) {
            return 0;
        }
        int[] xs = new int[count];
        int[] ys = new int[count];
        for (int y = 0, i = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                if (small.get(x, y) < DARK) {
                    xs[i] = x;
                    ys[i++] = y;
                }
            }
        }
        int offset = width + 1;
        long[] rows = new long[height + 2 * offset];
        double bestAngle = 0;
        double bestScore = -1;
        int steps = (int) Math.round(MAX_DEGREES / STEP_DEGREES);
        for (int step = -steps; step <= steps; step++) {
            double degrees = step * STEP_DEGREES;
            double sin = Math.sin(Math.toRadians(degrees));
            double cos = Math.cos(Math.toRadians(degrees));
            Arrays.fill(rows, 0);
            for (int i = 0; i < count; i++) {
                int row = (int) Math.round(ys[i] * cos - xs[i] * sin) + offset;
                rows[Math.max(0, Math.min(rows.length - 1, row))]++;
            }
            double score = 0;
            for (long row : rows) {
                score += (double) row * row;
            }
            // Ties (no print to speak of, or none tilted) stay level: only a clearly better angle wins.
            if (score > bestScore * 1.0001) {
                bestScore = score;
                bestAngle = degrees;
            }
        }
        return Math.abs(bestAngle) < 1e-9 ? 0 : bestAngle;
    }

    /** The image turned back by {@code degrees}, on a canvas large enough to keep every corner; white where it was empty. */
    static GrayImage levelled(GrayImage image, double degrees) {
        double radians = Math.toRadians(degrees);
        double sin = Math.sin(radians);
        double cos = Math.cos(radians);
        int width = image.width();
        int height = image.height();
        int newWidth = (int) Math.ceil(width * Math.abs(cos) + height * Math.abs(sin));
        int newHeight = (int) Math.ceil(width * Math.abs(sin) + height * Math.abs(cos));
        double cx = (width - 1) / 2.0;
        double cy = (height - 1) / 2.0;
        double ncx = (newWidth - 1) / 2.0;
        double ncy = (newHeight - 1) / 2.0;
        GrayImage result = new GrayImage(newWidth, newHeight);
        for (int v = 0; v < newHeight; v++) {
            for (int u = 0; u < newWidth; u++) {
                double dx = u - ncx;
                double dy = v - ncy;
                double x = cx + dx * cos - dy * sin;
                double y = cy + dx * sin + dy * cos;
                result.set(u, v, (int) Math.round(image.sample(x, y)));
            }
        }
        return result;
    }
}
