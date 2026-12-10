package pt.finances.management.invoice.ocr;

/** The four corners of a receipt in a photo, clockwise from the top left (#113). Pixel centres are at whole coordinates. */
record Quad(Point topLeft, Point topRight, Point bottomRight, Point bottomLeft) {

    record Point(double x, double y) {

        double distanceTo(Point other) {
            return Math.hypot(x - other.x, y - other.y);
        }
    }

    /** The same corners in an image {@code scaleX} times as wide and {@code scaleY} times as tall. */
    Quad resized(double scaleX, double scaleY) {
        return new Quad(resize(topLeft, scaleX, scaleY), resize(topRight, scaleX, scaleY),
                resize(bottomRight, scaleX, scaleY), resize(bottomLeft, scaleX, scaleY));
    }

    /** The quad with each side moved {@code distance} pixels outwards (parallel to itself). */
    Quad grown(double distance) {
        Point[] corners = {topLeft, topRight, bottomRight, bottomLeft};
        double cx = (topLeft.x() + topRight.x() + bottomRight.x() + bottomLeft.x()) / 4;
        double cy = (topLeft.y() + topRight.y() + bottomRight.y() + bottomLeft.y()) / 4;
        double[][] lines = new double[4][];
        for (int side = 0; side < 4; side++) {
            Point a = corners[side];
            Point b = corners[(side + 1) % 4];
            double length = a.distanceTo(b);
            double nx = -(b.y() - a.y()) / length;
            double ny = (b.x() - a.x()) / length;
            if (nx * (a.x() - cx) + ny * (a.y() - cy) < 0) {
                nx = -nx;
                ny = -ny;
            }
            // The side's line, as n . p = c, moved outwards.
            lines[side] = new double[]{nx, ny, nx * a.x() + ny * a.y() + distance};
        }
        Point[] moved = new Point[4];
        for (int corner = 0; corner < 4; corner++) {
            double[] before = lines[(corner + 3) % 4];
            double[] after = lines[corner];
            double determinant = before[0] * after[1] - before[1] * after[0];
            if (Math.abs(determinant) < 1e-9) {
                return this;
            }
            moved[corner] = new Point((before[2] * after[1] - before[1] * after[2]) / determinant,
                    (before[0] * after[2] - before[2] * after[0]) / determinant);
        }
        return new Quad(moved[0], moved[1], moved[2], moved[3]);
    }

    /** The width of the straightened receipt: the average length of its top and bottom edges. */
    double width() {
        return (topLeft.distanceTo(topRight) + bottomLeft.distanceTo(bottomRight)) / 2;
    }

    /** The height of the straightened receipt: the average length of its left and right edges. */
    double height() {
        return (topLeft.distanceTo(bottomLeft) + topRight.distanceTo(bottomRight)) / 2;
    }

    double area() {
        Point[] corners = {topLeft, topRight, bottomRight, bottomLeft};
        double twice = 0;
        for (int i = 0; i < 4; i++) {
            Point a = corners[i];
            Point b = corners[(i + 1) % 4];
            twice += a.x() * b.y() - b.x() * a.y();
        }
        return Math.abs(twice) / 2;
    }

    /** True when the corners make a convex shape, turning the same way at every corner. */
    boolean isConvex() {
        Point[] corners = {topLeft, topRight, bottomRight, bottomLeft};
        int sign = 0;
        for (int i = 0; i < 4; i++) {
            Point a = corners[i];
            Point b = corners[(i + 1) % 4];
            Point c = corners[(i + 2) % 4];
            double cross = (b.x() - a.x()) * (c.y() - b.y()) - (b.y() - a.y()) * (c.x() - b.x());
            int turn = (int) Math.signum(cross);
            if (turn == 0 || (sign != 0 && turn != sign)) {
                return false;
            }
            sign = turn;
        }
        return true;
    }

    private static Point resize(Point point, double scaleX, double scaleY) {
        return new Point((point.x() + 0.5) * scaleX - 0.5, (point.y() + 0.5) * scaleY - 0.5);
    }
}
