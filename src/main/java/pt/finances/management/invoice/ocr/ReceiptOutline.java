package pt.finances.management.invoice.ocr;

import pt.finances.management.invoice.ocr.Quad.Point;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Finds a receipt in a photo (#113). The paper is told from what it lies on by its edge: in the logarithm of the
 * brightness, the step from paper to table is as strong in shadow as in light, while shadows and uneven light change
 * slowly and leave no edge. The pixels with no edge fall into areas (the table, the paper, the inside of letters).
 * <ul>
 *   <li>When the largest area (the table) encloses something clearly brighter than itself, that is the receipt, print
 *       and all, however much its print cuts the paper up.</li>
 *   <li>Otherwise (the receipt runs off the photo and cuts the table in two, say) the paper is the brightest large area
 *       that doesn't span the whole photo, together with any bright piece next to it (a barcode or a line of print can
 *       cut the paper in two).</li>
 * </ul>
 * Its outline is the four corners of the smallest rectangle around it, each moved to the nearest point of its outline,
 * so a receipt photographed at an angle gives its real (not rectangular) shape.
 * <p>
 * Nothing is found, and the whole photo should be read, when the paper is tiny or nearly the whole photo, reaches three
 * edges of the photo (it fills the photo), isn't clearly brighter than what is around it, or isn't four-sided.
 */
final class ReceiptOutline {

    private static final double MIN_AREA = 0.04;
    private static final double MAX_AREA = 0.92;
    /** The paper must be at least this many times as bright as the ring just outside its outline. */
    private static final double MIN_CONTRAST = 1.2;
    /**
     * Edges are widened by this many pixels, so that a small gap in the paper's edge (a tear, glare, a light spot on the
     * table) doesn't join the paper to the table; an outline found from the paper's own area is pushed back out by as
     * much, plus the edge's own pixel.
     */
    private static final int EDGE_WIDENING = 2;
    private static final double BORDER_TOUCH = 0.05;
    private static final double MIN_FILL = 0.88;
    private static final double MAX_FILL = 1.12;
    /** A step in log brightness steeper than this, per pixel, is an edge. */
    private static final double EDGE = 0.08;
    /** A piece next to the paper joins it when it is at least this bright, relative to the paper. */
    private static final double PIECE_BRIGHTNESS = 0.8;

    private ReceiptOutline() {
    }

    static Optional<Quad> find(GrayImage image) {
        int width = image.width();
        int height = image.height();
        if (width < 20 || height < 20) {
            return Optional.empty();
        }
        GrayImage blurred = boxBlur(boxBlur(image, 1), 1);
        int[] areas = new int[width * height];
        List<Area> found = areasWithoutEdges(blurred, widened(edges(blurred), width, height), areas);
        boolean[] paper = enclosedByTheTable(blurred, found, areas);
        // An enclosed region takes in the (widened) edge around the paper; a bright area stops short of it. Either way
        // the outline is moved to just outside the paper: a pixel or two of table is harmless, cut-off print is not.
        double outwards = paper != null ? -EDGE_WIDENING : EDGE_WIDENING + 1;
        if (paper == null) {
            paper = brightestArea(found, areas, width, height);
        }
        if (paper == null) {
            return Optional.empty();
        }
        int area = count(paper);
        int pixels = width * height;
        if (area < MIN_AREA * pixels || area > MAX_AREA * pixels || bordersTouched(paper, width, height) >= 3) {
            return Optional.empty();
        }
        List<Point> hull = convexHull(rowEnds(paper, width, height));
        if (hull.size() < 4) {
            return Optional.empty();
        }
        Point[] rectangle = smallestRectangle(hull);
        Quad fitted = ordered(Arrays.stream(rectangle).map(corner -> nearest(hull, corner)).toList());
        double hullArea = polygonArea(hull);
        Quad outline = fitted.isConvex() && fitted.area() >= MIN_FILL * hullArea && fitted.area() <= MAX_FILL * hullArea
                ? fitted
                : ordered(List.of(rectangle));
        if (!outline.isConvex() || contrast(blurred, outline) < MIN_CONTRAST) {
            return Optional.empty();
        }
        return Optional.of(outline.grown(outwards));
    }

    /** Where the log brightness changes steeply (Sobel), after a light blur. */
    private static boolean[] edges(GrayImage image) {
        int width = image.width();
        int height = image.height();
        double[] log = new double[width * height];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                log[y * width + x] = Math.log(1 + image.get(x, y));
            }
        }
        boolean[] edges = new boolean[width * height];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int i = y * width + x;
                if (x == 0 || y == 0 || x == width - 1 || y == height - 1) {
                    edges[i] = true; // the photo's frame separates areas; it must not link them all along it
                    continue;
                }
                double gx = (log[i - width + 1] + 2 * log[i + 1] + log[i + width + 1]
                        - log[i - width - 1] - 2 * log[i - 1] - log[i + width - 1]) / 8;
                double gy = (log[i + width - 1] + 2 * log[i + width] + log[i + width + 1]
                        - log[i - width - 1] - 2 * log[i - width] - log[i - width + 1]) / 8;
                edges[i] = Math.hypot(gx, gy) > EDGE;
            }
        }
        return edges;
    }

    private static boolean[] widened(boolean[] edges, int width, int height) {
        boolean[] widened = edges.clone();
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                if (!edges[y * width + x]) {
                    continue;
                }
                for (int dy = -EDGE_WIDENING; dy <= EDGE_WIDENING; dy++) {
                    for (int dx = -EDGE_WIDENING; dx <= EDGE_WIDENING; dx++) {
                        int xx = x + dx;
                        int yy = y + dy;
                        if (xx >= 0 && xx < width && yy >= 0 && yy < height) {
                            widened[yy * width + xx] = true;
                        }
                    }
                }
            }
        }
        return widened;
    }

    private record Area(int id, int size, double brightness, int left, int top, int right, int bottom) {

        boolean near(Area other, int margin) {
            return left <= other.right + margin && other.left <= right + margin
                    && top <= other.bottom + margin && other.top <= bottom + margin;
        }
    }

    /** The areas of connected pixels with no edge: each pixel gets its area's id (0 for edge pixels). */
    private static List<Area> areasWithoutEdges(GrayImage image, boolean[] edges, int[] ids) {
        int width = image.width();
        int height = image.height();
        int[] queue = new int[width * height];
        List<Area> found = new ArrayList<>();
        for (int start = 0; start < width * height; start++) {
            if (edges[start] || ids[start] != 0) {
                continue;
            }
            int id = found.size() + 1;
            int head = 0;
            int tail = 0;
            queue[tail++] = start;
            ids[start] = id;
            long brightness = 0;
            int left = width;
            int top = height;
            int right = 0;
            int bottom = 0;
            while (head < tail) {
                int index = queue[head++];
                int x = index % width;
                int y = index / width;
                brightness += image.get(x, y);
                left = Math.min(left, x);
                right = Math.max(right, x);
                top = Math.min(top, y);
                bottom = Math.max(bottom, y);
                int[] neighbours = {x > 0 ? index - 1 : -1, x < width - 1 ? index + 1 : -1,
                        y > 0 ? index - width : -1, y < height - 1 ? index + width : -1};
                for (int next : neighbours) {
                    if (next >= 0 && !edges[next] && ids[next] == 0) {
                        ids[next] = id;
                        queue[tail++] = next;
                    }
                }
            }
            found.add(new Area(id, tail, (double) brightness / tail, left, top, right, bottom));
        }
        return found;
    }

    /**
     * The largest region the largest area encloses (not reaching the photo's frame), when it is clearly brighter than
     * that area; null when there is none.
     */
    private static boolean[] enclosedByTheTable(GrayImage image, List<Area> areas, int[] ids) {
        Area table = areas.stream().max(Comparator.comparingInt(Area::size)).orElse(null);
        if (table == null) {
            return null;
        }
        int width = image.width();
        int height = image.height();
        int pixels = width * height;
        // Upper quartiles on both sides: the paper's print and the table's grain don't count.
        int[] tableValues = new int[table.size()];
        for (int i = 0, n = 0; i < pixels; i++) {
            if (ids[i] == table.id()) {
                tableValues[n++] = image.get(i % width, i / width);
            }
        }
        double tableBrightness = upperQuartile(tableValues);
        boolean[] seen = new boolean[pixels];
        int[] queue = new int[pixels];
        boolean[] best = null;
        int bestSize = 0;
        for (int start = 0; start < pixels; start++) {
            if (seen[start] || ids[start] == table.id()) {
                continue;
            }
            int head = 0;
            int tail = 0;
            queue[tail++] = start;
            seen[start] = true;
            boolean reachesFrame = false;
            while (head < tail) {
                int index = queue[head++];
                int x = index % width;
                int y = index / width;
                reachesFrame |= x == 0 || y == 0 || x == width - 1 || y == height - 1;
                int[] neighbours = {x > 0 ? index - 1 : -1, x < width - 1 ? index + 1 : -1,
                        y > 0 ? index - width : -1, y < height - 1 ? index + width : -1};
                for (int next : neighbours) {
                    if (next >= 0 && !seen[next] && ids[next] != table.id()) {
                        seen[next] = true;
                        queue[tail++] = next;
                    }
                }
            }
            if (reachesFrame || tail < MIN_AREA * pixels || tail <= bestSize) {
                continue;
            }
            int[] values = new int[tail];
            for (int i = 0; i < tail; i++) {
                values[i] = image.get(queue[i] % width, queue[i] / width);
            }
            if (upperQuartile(values) < MIN_CONTRAST * tableBrightness) {
                continue;
            }
            best = new boolean[pixels];
            for (int i = 0; i < tail; i++) {
                best[queue[i]] = true;
            }
            bestSize = tail;
        }
        return best;
    }

    private static int upperQuartile(int[] values) {
        int[] sorted = values.clone();
        Arrays.sort(sorted);
        return sorted[sorted.length * 3 / 4];
    }

    /**
     * The brightest area of at least 1% of the photo that doesn't span all of it, with the bright pieces next to it;
     * null when there is none.
     */
    private static boolean[] brightestArea(List<Area> areas, int[] ids, int width, int height) {
        int pixels = width * height;
        Area main = areas.stream()
                .filter(area -> area.size() >= 0.01 * pixels)
                .filter(area -> area.right() - area.left() < 0.97 * width || area.bottom() - area.top() < 0.97 * height)
                .max(Comparator.comparingDouble(Area::brightness))
                .orElse(null);
        if (main == null) {
            return null;
        }
        int margin = Math.max(2, Math.min(width, height) / 50);
        boolean[] joined = new boolean[areas.size() + 1];
        joined[main.id()] = true;
        for (Area area : areas) {
            if (area.size() >= 0.002 * pixels && area.brightness() >= PIECE_BRIGHTNESS * main.brightness()
                    && area.near(main, margin)) {
                joined[area.id()] = true;
            }
        }
        boolean[] paper = new boolean[pixels];
        for (int i = 0; i < pixels; i++) {
            paper[i] = ids[i] != 0 && joined[ids[i]];
        }
        return paper;
    }

    static GrayImage boxBlur(GrayImage image, int radius) {
        int width = image.width();
        int height = image.height();
        GrayImage horizontal = new GrayImage(width, height);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int sum = 0;
                int n = 0;
                for (int dx = -radius; dx <= radius; dx++) {
                    int xx = x + dx;
                    if (xx >= 0 && xx < width) {
                        sum += image.get(xx, y);
                        n++;
                    }
                }
                horizontal.set(x, y, sum / n);
            }
        }
        GrayImage blurred = new GrayImage(width, height);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int sum = 0;
                int n = 0;
                for (int dy = -radius; dy <= radius; dy++) {
                    int yy = y + dy;
                    if (yy >= 0 && yy < height) {
                        sum += horizontal.get(x, yy);
                        n++;
                    }
                }
                blurred.set(x, y, sum / n);
            }
        }
        return blurred;
    }

    private static int count(boolean[] mask) {
        int count = 0;
        for (boolean set : mask) {
            if (set) {
                count++;
            }
        }
        return count;
    }

    private static int bordersTouched(boolean[] paper, int width, int height) {
        int top = 0;
        int bottom = 0;
        int left = 0;
        int right = 0;
        // One pixel in: the photo's frame itself is always an edge.
        for (int x = 0; x < width; x++) {
            top += paper[width + x] ? 1 : 0;
            bottom += paper[(height - 2) * width + x] ? 1 : 0;
        }
        for (int y = 0; y < height; y++) {
            left += paper[y * width + 1] ? 1 : 0;
            right += paper[y * width + width - 2] ? 1 : 0;
        }
        int touched = 0;
        touched += top > BORDER_TOUCH * width ? 1 : 0;
        touched += bottom > BORDER_TOUCH * width ? 1 : 0;
        touched += left > BORDER_TOUCH * height ? 1 : 0;
        touched += right > BORDER_TOUCH * height ? 1 : 0;
        return touched;
    }


    /**
     * How many times brighter the paper is than a ring just outside its outline: samples are taken across each side,
     * a little way in and a little way out.
     */
    private static double contrast(GrayImage image, Quad outline) {
        Point centre = new Point(
                (outline.topLeft().x() + outline.topRight().x() + outline.bottomRight().x() + outline.bottomLeft().x()) / 4,
                (outline.topLeft().y() + outline.topRight().y() + outline.bottomRight().y() + outline.bottomLeft().y()) / 4);
        int ring = Math.max(3, Math.min(image.width(), image.height()) / 60);
        List<Integer> inside = new ArrayList<>();
        List<Integer> outside = new ArrayList<>();
        Point[] corners = {outline.topLeft(), outline.topRight(), outline.bottomRight(), outline.bottomLeft()};
        for (int side = 0; side < 4; side++) {
            Point a = corners[side];
            Point b = corners[(side + 1) % 4];
            double length = a.distanceTo(b);
            if (length == 0) {
                continue;
            }
            double nx = -(b.y() - a.y()) / length;
            double ny = (b.x() - a.x()) / length;
            if (nx * (a.x() - centre.x()) + ny * (a.y() - centre.y()) < 0) {
                nx = -nx;
                ny = -ny;
            }
            int steps = (int) Math.max(8, length);
            // Away from the corners, where the sides' samples would cross each other.
            for (int step = steps / 10; step < steps - steps / 10; step++) {
                double t = (double) step / steps;
                double x = a.x() + (b.x() - a.x()) * t;
                double y = a.y() + (b.y() - a.y()) * t;
                sampleInto(image, x - nx * ring * 2, y - ny * ring * 2, inside);
                sampleInto(image, x + nx * ring, y + ny * ring, outside);
            }
        }
        if (inside.isEmpty() || outside.isEmpty()) {
            return 0;
        }
        // The paper is the brightest thing inside: its upper quartile ignores print running up to the edge.
        return percentile(inside, 0.75) / Math.max(1.0, percentile(outside, 0.5));
    }

    private static void sampleInto(GrayImage image, double x, double y, List<Integer> values) {
        int px = (int) Math.round(x);
        int py = (int) Math.round(y);
        if (px >= 0 && py >= 0 && px < image.width() && py < image.height()) {
            values.add(image.get(px, py));
        }
    }

    private static double percentile(List<Integer> values, double fraction) {
        List<Integer> sorted = new ArrayList<>(values);
        sorted.sort(null);
        return sorted.get(Math.min(sorted.size() - 1, (int) (sorted.size() * fraction)));
    }

    /** The first and last paper pixel of every row: enough to know the area's convex outline. */
    private static List<Point> rowEnds(boolean[] paper, int width, int height) {
        List<Point> points = new ArrayList<>();
        for (int y = 0; y < height; y++) {
            int first = -1;
            int last = -1;
            for (int x = 0; x < width; x++) {
                if (paper[y * width + x]) {
                    if (first < 0) {
                        first = x;
                    }
                    last = x;
                }
            }
            if (first >= 0) {
                points.add(new Point(first, y));
                if (last != first) {
                    points.add(new Point(last, y));
                }
            }
        }
        return points;
    }

    /** Andrew's monotone chain: the convex outline, counter-clockwise, without repeated points. */
    static List<Point> convexHull(List<Point> points) {
        List<Point> sorted = new ArrayList<>(points);
        sorted.sort(Comparator.comparingDouble(Point::x).thenComparingDouble(Point::y));
        if (sorted.size() < 3) {
            return sorted;
        }
        Point[] hull = new Point[2 * sorted.size()];
        int k = 0;
        for (Point point : sorted) {
            while (k >= 2 && cross(hull[k - 2], hull[k - 1], point) <= 0) {
                k--;
            }
            hull[k++] = point;
        }
        for (int i = sorted.size() - 2, lower = k + 1; i >= 0; i--) {
            Point point = sorted.get(i);
            while (k >= lower && cross(hull[k - 2], hull[k - 1], point) <= 0) {
                k--;
            }
            hull[k++] = point;
        }
        return new ArrayList<>(Arrays.asList(hull).subList(0, k - 1));
    }

    private static double cross(Point o, Point a, Point b) {
        return (a.x() - o.x()) * (b.y() - o.y()) - (a.y() - o.y()) * (b.x() - o.x());
    }

    /** The smallest-area rectangle around the outline: one of its sides always lies along a side of the outline. */
    private static Point[] smallestRectangle(List<Point> hull) {
        double bestArea = Double.MAX_VALUE;
        Point[] best = null;
        for (int i = 0; i < hull.size(); i++) {
            Point a = hull.get(i);
            Point b = hull.get((i + 1) % hull.size());
            double length = a.distanceTo(b);
            if (length == 0) {
                continue;
            }
            double ux = (b.x() - a.x()) / length;
            double uy = (b.y() - a.y()) / length;
            double minU = Double.MAX_VALUE;
            double maxU = -Double.MAX_VALUE;
            double minV = Double.MAX_VALUE;
            double maxV = -Double.MAX_VALUE;
            for (Point p : hull) {
                double u = p.x() * ux + p.y() * uy;
                double v = -p.x() * uy + p.y() * ux;
                minU = Math.min(minU, u);
                maxU = Math.max(maxU, u);
                minV = Math.min(minV, v);
                maxV = Math.max(maxV, v);
            }
            double area = (maxU - minU) * (maxV - minV);
            if (area < bestArea) {
                bestArea = area;
                best = new Point[]{corner(minU, minV, ux, uy), corner(maxU, minV, ux, uy),
                        corner(maxU, maxV, ux, uy), corner(minU, maxV, ux, uy)};
            }
        }
        return best;
    }

    private static Point corner(double u, double v, double ux, double uy) {
        return new Point(u * ux - v * uy, u * uy + v * ux);
    }

    private static Point nearest(List<Point> points, Point target) {
        return points.stream().min(Comparator.comparingDouble(point -> point.distanceTo(target))).orElseThrow();
    }

    /** Top left, top right, bottom right, bottom left: the two highest corners are the top ones. */
    private static Quad ordered(List<Point> corners) {
        List<Point> byHeight = new ArrayList<>(corners);
        byHeight.sort(Comparator.comparingDouble(Point::y));
        Point[] top = {byHeight.get(0), byHeight.get(1)};
        Point[] bottom = {byHeight.get(2), byHeight.get(3)};
        Arrays.sort(top, Comparator.comparingDouble(Point::x));
        Arrays.sort(bottom, Comparator.comparingDouble(Point::x));
        return new Quad(top[0], top[1], bottom[1], bottom[0]);
    }

    private static double polygonArea(List<Point> polygon) {
        double twice = 0;
        for (int i = 0; i < polygon.size(); i++) {
            Point a = polygon.get(i);
            Point b = polygon.get((i + 1) % polygon.size());
            twice += a.x() * b.y() - b.x() * a.y();
        }
        return Math.abs(twice) / 2;
    }
}
