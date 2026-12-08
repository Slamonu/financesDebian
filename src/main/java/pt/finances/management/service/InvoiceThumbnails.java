package pt.finances.management.service;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.springframework.stereotype.Component;

import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Iterator;
import java.util.Optional;

/**
 * The small JPEG shown for a saved purchase invoice (#106): the first page of a PDF or the image itself, turned
 * upright by its EXIF orientation and shrunk so its longest side is at most {@value #MAX_SIDE} px. Made on demand and
 * never stored. Anything that can't be read (WebP, a broken file) has no thumbnail.
 */
@Component
public class InvoiceThumbnails {

    static final int MAX_SIDE = 320;

    private static final int EXIF_ORIENTATION_TAG = 0x0112;

    public Optional<byte[]> thumbnail(byte[] data, String contentType) {
        if (data == null || data.length == 0) {
            return Optional.empty();
        }
        try {
            boolean pdf = UploadedFileTypes.PDF.equals(contentType);
            BufferedImage image = pdf ? firstPdfPage(data) : readImage(data);
            if (image == null) {
                return Optional.empty();
            }
            BufferedImage thumbnail = scaleDown(image);
            if (!pdf) {
                thumbnail = orient(thumbnail, exifOrientation(data));
            }
            return Optional.of(jpeg(thumbnail));
        } catch (IOException | RuntimeException exception) {
            return Optional.empty();
        }
    }

    private static BufferedImage firstPdfPage(byte[] data) throws IOException {
        try (PDDocument document = Loader.loadPDF(data)) {
            if (document.getNumberOfPages() == 0) {
                return null;
            }
            PDRectangle page = document.getPage(0).getCropBox();
            float longestSidePoints = Math.max(page.getWidth(), page.getHeight());
            // Render a little larger than needed (2x), then shrink, so text stays legible.
            float dpi = longestSidePoints > 0 ? MAX_SIDE * 2 * 72f / longestSidePoints : 72f;
            return new PDFRenderer(document).renderImageWithDPI(0, dpi, ImageType.RGB);
        }
    }

    /** Reads every n-th pixel of a large image, so a huge photo never has to fit in memory at full size. */
    private static BufferedImage readImage(byte[] data) throws IOException {
        try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(data))) {
            if (input == null) {
                return null;
            }
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) {
                return null;
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(input, true, true);
                int longestSide = Math.max(reader.getWidth(0), reader.getHeight(0));
                int step = Math.max(1, longestSide / (MAX_SIDE * 2));
                ImageReadParam parameters = reader.getDefaultReadParam();
                parameters.setSourceSubsampling(step, step, 0, 0);
                return reader.read(0, parameters);
            } finally {
                reader.dispose();
            }
        }
    }

    /** Shrinks to at most MAX_SIDE on the longest side (never enlarges) onto white, so transparency isn't black. */
    private static BufferedImage scaleDown(BufferedImage image) {
        int width = image.getWidth();
        int height = image.getHeight();
        double scale = Math.min(1.0, (double) MAX_SIDE / Math.max(width, height));
        int targetWidth = Math.max(1, (int) Math.round(width * scale));
        int targetHeight = Math.max(1, (int) Math.round(height * scale));
        BufferedImage result = new BufferedImage(targetWidth, targetHeight, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = result.createGraphics();
        try {
            graphics.setColor(Color.WHITE);
            graphics.fillRect(0, 0, targetWidth, targetHeight);
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            graphics.drawImage(image, 0, 0, targetWidth, targetHeight, null);
        } finally {
            graphics.dispose();
        }
        return result;
    }

    /** Applies an EXIF orientation (1-8) the way a browser shows the photo: 6 is a quarter turn clockwise. */
    static BufferedImage orient(BufferedImage image, int orientation) {
        if (orientation < 2 || orientation > 8) {
            return image;
        }
        int width = image.getWidth();
        int height = image.getHeight();
        boolean swapsSides = orientation >= 5;
        BufferedImage result = new BufferedImage(swapsSides ? height : width, swapsSides ? width : height,
                BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int targetX;
                int targetY;
                switch (orientation) {
                    case 2 -> { targetX = width - 1 - x; targetY = y; }
                    case 3 -> { targetX = width - 1 - x; targetY = height - 1 - y; }
                    case 4 -> { targetX = x; targetY = height - 1 - y; }
                    case 5 -> { targetX = y; targetY = x; }
                    case 6 -> { targetX = height - 1 - y; targetY = x; }
                    case 7 -> { targetX = height - 1 - y; targetY = width - 1 - x; }
                    default -> { targetX = y; targetY = width - 1 - x; }
                }
                result.setRGB(targetX, targetY, image.getRGB(x, y));
            }
        }
        return result;
    }

    /** The EXIF orientation of a JPEG (1 when there is none): the Orientation tag of the first IFD in APP1. */
    static int exifOrientation(byte[] data) {
        if (data.length < 4 || (data[0] & 0xFF) != 0xFF || (data[1] & 0xFF) != 0xD8) {
            return 1;
        }
        int offset = 2;
        while (offset + 4 <= data.length && (data[offset] & 0xFF) == 0xFF) {
            int marker = data[offset + 1] & 0xFF;
            if (marker == 0xDA || marker == 0xD9) {
                return 1; // image data starts: no more metadata segments
            }
            int length = ((data[offset + 2] & 0xFF) << 8) | (data[offset + 3] & 0xFF);
            if (length < 2 || offset + 2 + length > data.length) {
                return 1;
            }
            if (marker == 0xE1) {
                int orientation = orientationInExif(data, offset + 4, offset + 2 + length);
                if (orientation > 0) {
                    return orientation;
                }
            }
            offset += 2 + length;
        }
        return 1;
    }

    private static int orientationInExif(byte[] data, int start, int end) {
        if (end - start < 14 || data[start] != 'E' || data[start + 1] != 'x' || data[start + 2] != 'i'
                || data[start + 3] != 'f' || data[start + 4] != 0 || data[start + 5] != 0) {
            return 0;
        }
        int tiff = start + 6;
        boolean littleEndian;
        if (data[tiff] == 'I' && data[tiff + 1] == 'I') {
            littleEndian = true;
        } else if (data[tiff] == 'M' && data[tiff + 1] == 'M') {
            littleEndian = false;
        } else {
            return 0;
        }
        long ifdOffset = readInt(data, tiff + 4, littleEndian);
        if (ifdOffset < 8 || tiff + ifdOffset + 2 > end) {
            return 0;
        }
        int ifd = tiff + (int) ifdOffset;
        int entries = readShort(data, ifd, littleEndian);
        for (int index = 0; index < entries; index++) {
            int entry = ifd + 2 + index * 12;
            if (entry + 12 > end) {
                return 0;
            }
            if (readShort(data, entry, littleEndian) == EXIF_ORIENTATION_TAG) {
                int value = readShort(data, entry + 8, littleEndian);
                return value >= 1 && value <= 8 ? value : 0;
            }
        }
        return 0;
    }

    private static int readShort(byte[] data, int offset, boolean littleEndian) {
        int first = data[offset] & 0xFF;
        int second = data[offset + 1] & 0xFF;
        return littleEndian ? (second << 8) | first : (first << 8) | second;
    }

    private static long readInt(byte[] data, int offset, boolean littleEndian) {
        long value = 0;
        for (int index = 0; index < 4; index++) {
            int shift = littleEndian ? index * 8 : (3 - index) * 8;
            value |= (long) (data[offset + index] & 0xFF) << shift;
        }
        return value;
    }

    private static byte[] jpeg(BufferedImage image) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        if (!ImageIO.write(image, "jpg", output)) {
            throw new IOException("No JPEG writer");
        }
        return output.toByteArray();
    }
}
