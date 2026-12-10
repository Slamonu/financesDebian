package pt.finances.management.invoice.ocr;

/**
 * Evens out the light on a photographed receipt (#113). The brightness of the bare paper is estimated everywhere (the
 * brightest pixel of each small block, widened and smoothed so that print doesn't count), and every pixel is divided by
 * it: paper becomes white in shadow and in light alike, while print keeps its darkness relative to the paper around it.
 * On a clean white scan this changes almost nothing.
 */
final class IlluminationFlattener {

    private static final double DARKEST_PAPER = 16;

    private IlluminationFlattener() {
    }

    static GrayImage flatten(GrayImage image) {
        int width = image.width();
        int height = image.height();
        int block = Math.max(4, (int) Math.round(Math.max(width, height) / 150.0));
        int gridWidth = (width + block - 1) / block;
        int gridHeight = (height + block - 1) / block;
        double[] paper = new double[gridWidth * gridHeight];
        for (int gy = 0; gy < gridHeight; gy++) {
            for (int gx = 0; gx < gridWidth; gx++) {
                int brightest = 0;
                for (int y = gy * block; y < Math.min(height, (gy + 1) * block); y++) {
                    for (int x = gx * block; x < Math.min(width, (gx + 1) * block); x++) {
                        brightest = Math.max(brightest, image.get(x, y));
                    }
                }
                paper[gy * gridWidth + gx] = brightest;
            }
        }
        paper = smoothed(smoothed(widened(paper, gridWidth, gridHeight), gridWidth, gridHeight), gridWidth, gridHeight);

        GrayImage flat = new GrayImage(width, height);
        for (int y = 0; y < height; y++) {
            double gy = Math.max(0, Math.min(gridHeight - 1, (y + 0.5) / block - 0.5));
            int y0 = (int) gy;
            int y1 = Math.min(y0 + 1, gridHeight - 1);
            double fy = gy - y0;
            for (int x = 0; x < width; x++) {
                double gx = Math.max(0, Math.min(gridWidth - 1, (x + 0.5) / block - 0.5));
                int x0 = (int) gx;
                int x1 = Math.min(x0 + 1, gridWidth - 1);
                double fx = gx - x0;
                double top = paper[y0 * gridWidth + x0] * (1 - fx) + paper[y0 * gridWidth + x1] * fx;
                double bottom = paper[y1 * gridWidth + x0] * (1 - fx) + paper[y1 * gridWidth + x1] * fx;
                double background = Math.max(DARKEST_PAPER, top * (1 - fy) + bottom * fy);
                flat.set(x, y, (int) Math.round(image.get(x, y) * 255.0 / background));
            }
        }
        return flat;
    }

    /** Each cell takes the brightest of itself and its eight neighbours, so a cell covered by thick print still sees paper. */
    private static double[] widened(double[] grid, int width, int height) {
        double[] result = new double[grid.length];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                double brightest = 0;
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dx = -1; dx <= 1; dx++) {
                        int xx = x + dx;
                        int yy = y + dy;
                        if (xx >= 0 && xx < width && yy >= 0 && yy < height) {
                            brightest = Math.max(brightest, grid[yy * width + xx]);
                        }
                    }
                }
                result[y * width + x] = brightest;
            }
        }
        return result;
    }

    private static double[] smoothed(double[] grid, int width, int height) {
        double[] result = new double[grid.length];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                double sum = 0;
                int n = 0;
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dx = -1; dx <= 1; dx++) {
                        int xx = x + dx;
                        int yy = y + dy;
                        if (xx >= 0 && xx < width && yy >= 0 && yy < height) {
                            sum += grid[yy * width + xx];
                            n++;
                        }
                    }
                }
                result[y * width + x] = sum / n;
            }
        }
        return result;
    }
}
