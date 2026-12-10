package pt.finances.management.invoice.ocr;

import java.awt.image.BufferedImage;
import java.util.Arrays;

/** A grayscale image, one byte per pixel (0 is black, 255 white), row by row. Used to prepare receipt photos (#113). */
final class GrayImage {

    private final int width;
    private final int height;
    private final byte[] pixels;

    /** A white image. */
    GrayImage(int width, int height) {
        this(width, height, new byte[Math.multiplyExact(width, height)]);
        Arrays.fill(pixels, (byte) 255);
    }

    private GrayImage(int width, int height, byte[] pixels) {
        if (width < 1 || height < 1) {
            throw new IllegalArgumentException("An image needs at least one pixel");
        }
        this.width = width;
        this.height = height;
        this.pixels = pixels;
    }

    static GrayImage of(BufferedImage image) {
        int width = image.getWidth();
        int height = image.getHeight();
        byte[] pixels = new byte[Math.multiplyExact(width, height)];
        int[] row = new int[width];
        for (int y = 0; y < height; y++) {
            image.getRGB(0, y, width, 1, row, 0, width);
            for (int x = 0; x < width; x++) {
                int rgb = row[x];
                int luma = (299 * ((rgb >> 16) & 0xFF) + 587 * ((rgb >> 8) & 0xFF) + 114 * (rgb & 0xFF)) / 1000;
                pixels[y * width + x] = (byte) luma;
            }
        }
        return new GrayImage(width, height, pixels);
    }

    int width() {
        return width;
    }

    int height() {
        return height;
    }

    int get(int x, int y) {
        return pixels[y * width + x] & 0xFF;
    }

    void set(int x, int y, int value) {
        pixels[y * width + x] = (byte) Math.max(0, Math.min(255, value));
    }

    /** The brightness at a point between pixels (pixel centres are at whole coordinates); white outside the image. */
    double sample(double x, double y) {
        if (x < -0.5 || y < -0.5 || x > width - 0.5 || y > height - 0.5) {
            return 255;
        }
        double cx = Math.max(0, Math.min(width - 1, x));
        double cy = Math.max(0, Math.min(height - 1, y));
        int x0 = (int) Math.floor(cx);
        int y0 = (int) Math.floor(cy);
        int x1 = Math.min(x0 + 1, width - 1);
        int y1 = Math.min(y0 + 1, height - 1);
        double fx = cx - x0;
        double fy = cy - y0;
        double top = get(x0, y0) * (1 - fx) + get(x1, y0) * fx;
        double bottom = get(x0, y1) * (1 - fx) + get(x1, y1) * fx;
        return top * (1 - fy) + bottom * fy;
    }

    /** Each block of {@code factor} x {@code factor} pixels becomes one pixel, their average. */
    GrayImage shrunkBy(int factor) {
        if (factor <= 1) {
            return this;
        }
        return scaledTo(Math.max(1, width / factor), Math.max(1, height / factor));
    }

    /** The image at another size; when shrinking, each new pixel is the average of the pixels it covers. */
    GrayImage scaledTo(int newWidth, int newHeight) {
        if (newWidth == width && newHeight == height) {
            return this;
        }
        GrayImage scaled = new GrayImage(newWidth, newHeight);
        double sx = (double) width / newWidth;
        double sy = (double) height / newHeight;
        for (int y = 0; y < newHeight; y++) {
            int top = (int) Math.floor(y * sy);
            int bottom = Math.max(top + 1, Math.min(height, (int) Math.floor((y + 1) * sy)));
            for (int x = 0; x < newWidth; x++) {
                if (sx <= 1 && sy <= 1) {
                    scaled.set(x, y, (int) Math.round(sample((x + 0.5) * sx - 0.5, (y + 0.5) * sy - 0.5)));
                    continue;
                }
                int left = (int) Math.floor(x * sx);
                int right = Math.max(left + 1, Math.min(width, (int) Math.floor((x + 1) * sx)));
                long sum = 0;
                for (int yy = top; yy < bottom; yy++) {
                    int offset = yy * width;
                    for (int xx = left; xx < right; xx++) {
                        sum += pixels[offset + xx] & 0xFF;
                    }
                }
                scaled.set(x, y, (int) (sum / ((long) (right - left) * (bottom - top))));
            }
        }
        return scaled;
    }

    BufferedImage toBufferedImage() {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_BYTE_GRAY);
        image.getRaster().setDataElements(0, 0, width, height, pixels.clone());
        return image;
    }
}
