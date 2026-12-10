package pt.finances.management.invoice.ocr;

import pt.finances.management.invoice.ocr.Quad.Point;

/** Straightens a four-sided area of a photo into an upright rectangle, undoing the angle it was photographed at (#113). */
final class PerspectiveWarp {

    private PerspectiveWarp() {
    }

    /**
     * A {@code width} x {@code height} image of the area inside {@code quad}: its corners become the corners of the
     * result. Points that fall outside the photo are white.
     */
    static GrayImage warp(GrayImage source, Quad quad, int width, int height) {
        if (width < 2 || height < 2) {
            throw new IllegalArgumentException("The straightened image needs at least 2 x 2 pixels");
        }
        double[] h = homography(width - 1, height - 1, quad);
        GrayImage result = new GrayImage(width, height);
        for (int v = 0; v < height; v++) {
            for (int u = 0; u < width; u++) {
                double w = h[6] * u + h[7] * v + 1;
                double x = (h[0] * u + h[1] * v + h[2]) / w;
                double y = (h[3] * u + h[4] * v + h[5]) / w;
                result.set(u, v, (int) Math.round(source.sample(x, y)));
            }
        }
        return result;
    }

    /** The eight coefficients mapping the rectangle (0,0)-(right,bottom) onto the quad. */
    private static double[] homography(double right, double bottom, Quad quad) {
        double[][] from = {{0, 0}, {right, 0}, {right, bottom}, {0, bottom}};
        Point[] to = {quad.topLeft(), quad.topRight(), quad.bottomRight(), quad.bottomLeft()};
        double[][] system = new double[8][9];
        for (int i = 0; i < 4; i++) {
            double u = from[i][0];
            double v = from[i][1];
            double x = to[i].x();
            double y = to[i].y();
            system[2 * i] = new double[]{u, v, 1, 0, 0, 0, -u * x, -v * x, x};
            system[2 * i + 1] = new double[]{0, 0, 0, u, v, 1, -u * y, -v * y, y};
        }
        return solve(system);
    }

    /** Gaussian elimination with partial pivoting on an 8 x 9 augmented matrix. */
    private static double[] solve(double[][] m) {
        int n = 8;
        for (int column = 0; column < n; column++) {
            int pivot = column;
            for (int row = column + 1; row < n; row++) {
                if (Math.abs(m[row][column]) > Math.abs(m[pivot][column])) {
                    pivot = row;
                }
            }
            if (Math.abs(m[pivot][column]) < 1e-12) {
                throw new IllegalArgumentException("The corners don't make a four-sided shape");
            }
            double[] swap = m[column];
            m[column] = m[pivot];
            m[pivot] = swap;
            for (int row = 0; row < n; row++) {
                if (row != column) {
                    double factor = m[row][column] / m[column][column];
                    for (int k = column; k <= n; k++) {
                        m[row][k] -= factor * m[column][k];
                    }
                }
            }
        }
        double[] solution = new double[n];
        for (int i = 0; i < n; i++) {
            solution[i] = m[i][n] / m[i][i];
        }
        return solution;
    }
}
