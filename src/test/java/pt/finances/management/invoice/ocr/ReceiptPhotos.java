package pt.finances.management.invoice.ocr;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import javax.imageio.ImageIO;

/** Photo-like test images of receipts (#113), drawn in code so that every test sees the same pixels. */
public final class ReceiptPhotos {

    public static final int TABLE = 90;
    public static final int PAPER = 240;
    public static final int PRINT = 30;

    private ReceiptPhotos() {
    }

    /** A plain table, with no receipt on it. */
    public static BufferedImage table(int width, int height) {
        BufferedImage photo = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = photo.createGraphics();
        graphics.setColor(gray(TABLE));
        graphics.fillRect(0, 0, width, height);
        graphics.dispose();
        return photo;
    }

    /** A white page filling the whole photo, with lines of print. */
    public static BufferedImage page(int width, int height) {
        BufferedImage photo = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = photo.createGraphics();
        graphics.setColor(gray(PAPER));
        graphics.fillRect(0, 0, width, height);
        graphics.setColor(gray(PRINT));
        for (int y = 30; y < height - 30; y += 24) {
            graphics.fillRect(30, y, width - 60, 8);
        }
        graphics.dispose();
        return photo;
    }

    /**
     * A receipt with lines of print lying on a table, its corners at {@code corners} (top left, top right, bottom
     * right, bottom left; x and y). The print is placed by bilinear interpolation between the corners.
     */
    public static BufferedImage receiptOnTable(int width, int height, double[][] corners) {
        BufferedImage photo = table(width, height);
        Graphics2D graphics = photo.createGraphics();
        graphics.setColor(gray(PAPER));
        graphics.fillPolygon(polygon(corners, 0, 0, 1, 1));
        graphics.setColor(gray(PRINT));
        for (double v = 0.06; v < 0.94; v += 0.05) {
            graphics.fillPolygon(polygon(corners, 0.08, v, 0.92, v + 0.012));
        }
        graphics.dispose();
        return photo;
    }

    /** The corners of a {@code receiptWidth} x {@code receiptHeight} receipt centred in the photo, turned by {@code degrees}. */
    public static double[][] turned(int width, int height, int receiptWidth, int receiptHeight, double degrees) {
        double angle = Math.toRadians(degrees);
        double cx = width / 2.0;
        double cy = height / 2.0;
        double[][] upright = {{-receiptWidth / 2.0, -receiptHeight / 2.0}, {receiptWidth / 2.0, -receiptHeight / 2.0},
                {receiptWidth / 2.0, receiptHeight / 2.0}, {-receiptWidth / 2.0, receiptHeight / 2.0}};
        double[][] corners = new double[4][];
        for (int i = 0; i < 4; i++) {
            double x = upright[i][0];
            double y = upright[i][1];
            corners[i] = new double[]{cx + x * Math.cos(angle) - y * Math.sin(angle), cy + x * Math.sin(angle) + y * Math.cos(angle)};
        }
        return corners;
    }

    /** The photo with the light falling off from {@code right} (fraction of full light) on the right to full on the left. */
    public static BufferedImage withLightFallingOff(BufferedImage photo, double right) {
        BufferedImage lit = new BufferedImage(photo.getWidth(), photo.getHeight(), BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < photo.getHeight(); y++) {
            for (int x = 0; x < photo.getWidth(); x++) {
                double light = 1 - (1 - right) * x / (photo.getWidth() - 1.0);
                int value = (int) Math.round((photo.getRGB(x, y) & 0xFF) * light);
                lit.setRGB(x, y, gray(value).getRGB());
            }
        }
        return lit;
    }

    /**
     * A receipt carrying {@code qr} near its bottom, on a table, photographed at a steep angle: the bottom of the receipt
     * is much nearer the camera than its top.
     */
    public static BufferedImage qrReceiptAtASteepAngle(BufferedImage qr) {
        BufferedImage flat = table(1300, 1300);
        Graphics2D graphics = flat.createGraphics();
        graphics.setColor(gray(PAPER));
        graphics.fillRect(500, 150, 300, 1000);
        graphics.setColor(gray(PRINT));
        for (int y = 200; y < 700; y += 30) {
            graphics.fillRect(530, y, 240, 10);
        }
        graphics.drawImage(qr, 530, 780, 240, 240, null);
        graphics.dispose();
        // The photo's corners see these points of the flat scene: its top row takes in a much wider strip of the table
        // than its bottom row, as when the camera looks along the receipt from near its bottom end.
        Quad view = new Quad(new Quad.Point(0, 0), new Quad.Point(1299, 0),
                new Quad.Point(920, 1299), new Quad.Point(380, 1299));
        return PerspectiveWarp.warp(GrayImage.of(flat), view, 900, 1300).toBufferedImage();
    }

    /** The image as JPEG bytes. */
    public static byte[] jpeg(BufferedImage image) {
        return encoded(image, "jpg");
    }

    /** The image as PNG bytes. */
    public static byte[] png(BufferedImage image) {
        return encoded(image, "png");
    }

    private static byte[] encoded(BufferedImage image, String format) {
        BufferedImage rgb = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = rgb.createGraphics();
        graphics.drawImage(image, 0, 0, null);
        graphics.dispose();
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            ImageIO.write(rgb, format, out);
            return out.toByteArray();
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    private static Polygon polygon(double[][] corners, double u0, double v0, double u1, double v1) {
        double[][] points = {at(corners, u0, v0), at(corners, u1, v0), at(corners, u1, v1), at(corners, u0, v1)};
        Polygon polygon = new Polygon();
        for (double[] point : points) {
            polygon.addPoint((int) Math.round(point[0]), (int) Math.round(point[1]));
        }
        return polygon;
    }

    private static double[] at(double[][] corners, double u, double v) {
        double topX = corners[0][0] + (corners[1][0] - corners[0][0]) * u;
        double topY = corners[0][1] + (corners[1][1] - corners[0][1]) * u;
        double bottomX = corners[3][0] + (corners[2][0] - corners[3][0]) * u;
        double bottomY = corners[3][1] + (corners[2][1] - corners[3][1]) * u;
        return new double[]{topX + (bottomX - topX) * v, topY + (bottomY - topY) * v};
    }

    private static Color gray(int value) {
        int clamped = Math.max(0, Math.min(255, value));
        return new Color(clamped, clamped, clamped);
    }
}
