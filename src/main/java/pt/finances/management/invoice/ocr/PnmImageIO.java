package pt.finances.management.invoice.ocr;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

public final class PnmImageIO {

    private PnmImageIO() {
    }

    public static BufferedImage read(Path imageFile) throws IOException {
        byte[] data = Files.readAllBytes(imageFile);
        Cursor cursor = new Cursor();
        String magic = nextToken(data, cursor);
        if (!magic.startsWith("P")) {
            throw new IOException("Not a PNM image");
        }

        int width = parsePositiveInt(nextToken(data, cursor), "width");
        int height = parsePositiveInt(nextToken(data, cursor), "height");
        return switch (magic) {
            case "P6" -> readBinaryPixmap(data, cursor, width, height);
            case "P5" -> readBinaryGraymap(data, cursor, width, height);
            case "P4" -> readBinaryBitmap(data, cursor, width, height);
            case "P3" -> readAsciiPixmap(data, cursor, width, height);
            case "P2" -> readAsciiGraymap(data, cursor, width, height);
            default -> throw new IOException("Unsupported PNM image type: " + magic);
        };
    }

    private static BufferedImage readBinaryPixmap(byte[] data, Cursor cursor, int width, int height) throws IOException {
        int maxValue = parsePositiveInt(nextToken(data, cursor), "max value");
        skipWhitespaceAndComments(data, cursor);
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int red = readSample(data, cursor, maxValue);
                int green = readSample(data, cursor, maxValue);
                int blue = readSample(data, cursor, maxValue);
                image.setRGB(x, y, rgb(red, green, blue));
            }
        }
        return image;
    }

    private static BufferedImage readBinaryGraymap(byte[] data, Cursor cursor, int width, int height) throws IOException {
        int maxValue = parsePositiveInt(nextToken(data, cursor), "max value");
        skipWhitespaceAndComments(data, cursor);
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int gray = readSample(data, cursor, maxValue);
                image.setRGB(x, y, rgb(gray, gray, gray));
            }
        }
        return image;
    }

    private static BufferedImage readBinaryBitmap(byte[] data, Cursor cursor, int width, int height) throws IOException {
        skipWhitespaceAndComments(data, cursor);
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        int rowBytes = (width + 7) / 8;
        for (int y = 0; y < height; y++) {
            for (int byteIndex = 0; byteIndex < rowBytes; byteIndex++) {
                int value = readByte(data, cursor);
                for (int bit = 7; bit >= 0; bit--) {
                    int x = byteIndex * 8 + (7 - bit);
                    if (x >= width) {
                        continue;
                    }
                    int gray = ((value >> bit) & 1) == 1 ? 0 : 255;
                    image.setRGB(x, y, rgb(gray, gray, gray));
                }
            }
        }
        return image;
    }

    private static BufferedImage readAsciiPixmap(byte[] data, Cursor cursor, int width, int height) throws IOException {
        int maxValue = parsePositiveInt(nextToken(data, cursor), "max value");
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int red = scale(parsePositiveInt(nextToken(data, cursor), "red"), maxValue);
                int green = scale(parsePositiveInt(nextToken(data, cursor), "green"), maxValue);
                int blue = scale(parsePositiveInt(nextToken(data, cursor), "blue"), maxValue);
                image.setRGB(x, y, rgb(red, green, blue));
            }
        }
        return image;
    }

    private static BufferedImage readAsciiGraymap(byte[] data, Cursor cursor, int width, int height) throws IOException {
        int maxValue = parsePositiveInt(nextToken(data, cursor), "max value");
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int gray = scale(parsePositiveInt(nextToken(data, cursor), "gray"), maxValue);
                image.setRGB(x, y, rgb(gray, gray, gray));
            }
        }
        return image;
    }

    private static int readSample(byte[] data, Cursor cursor, int maxValue) throws IOException {
        int raw;
        if (maxValue <= 255) {
            raw = readByte(data, cursor);
        } else {
            int high = readByte(data, cursor);
            int low = readByte(data, cursor);
            raw = (high << 8) | low;
        }
        return scale(raw, maxValue);
    }

    private static int readByte(byte[] data, Cursor cursor) throws IOException {
        if (cursor.index >= data.length) {
            throw new IOException("PNM image ended before all pixels were read");
        }
        return data[cursor.index++] & 0xff;
    }

    private static String nextToken(byte[] data, Cursor cursor) throws IOException {
        skipWhitespaceAndComments(data, cursor);
        int start = cursor.index;
        while (cursor.index < data.length && !isWhitespace(data[cursor.index])) {
            cursor.index++;
        }
        if (cursor.index == start) {
            throw new IOException("Unexpected end of PNM header");
        }
        return new String(data, start, cursor.index - start, StandardCharsets.US_ASCII);
    }

    private static void skipWhitespaceAndComments(byte[] data, Cursor cursor) {
        while (cursor.index < data.length) {
            byte value = data[cursor.index];
            if (isWhitespace(value)) {
                cursor.index++;
                continue;
            }
            if (value == '#') {
                while (cursor.index < data.length && data[cursor.index] != '\n' && data[cursor.index] != '\r') {
                    cursor.index++;
                }
                continue;
            }
            return;
        }
    }

    private static boolean isWhitespace(byte value) {
        return value == ' ' || value == '\n' || value == '\r' || value == '\t' || value == '\f';
    }

    private static int parsePositiveInt(String value, String fieldName) throws IOException {
        try {
            int parsed = Integer.parseInt(value);
            if (parsed <= 0) {
                throw new IOException("PNM " + fieldName + " must be positive");
            }
            return parsed;
        } catch (NumberFormatException ex) {
            throw new IOException("Invalid PNM " + fieldName + ": " + value, ex);
        }
    }

    private static int scale(int value, int maxValue) {
        int clamped = Math.max(0, Math.min(maxValue, value));
        return (clamped * 255 + maxValue / 2) / maxValue;
    }

    private static int rgb(int red, int green, int blue) {
        return (red << 16) | (green << 8) | blue;
    }

    private static final class Cursor {
        private int index;
    }
}
