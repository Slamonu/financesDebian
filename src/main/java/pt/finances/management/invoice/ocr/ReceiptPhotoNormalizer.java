package pt.finances.management.invoice.ocr;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Prepares a photo of a receipt for OCR and the QR decoder (#113): turns it upright from its EXIF orientation, finds
 * the receipt against what it lies on and straightens it (undoing the turn and the angle it was photographed at),
 * shrinks very large photos, evens out shadows and uneven light, and levels print that is still tilted. When the receipt's outline can't be found, the
 * whole photo is kept, upright and evened out, so nothing is ever cut off by mistake.
 */
public final class ReceiptPhotoNormalizer {

    /** Long side of the result: a receipt as tall as a 12-megapixel photo keeps about its full detail. */
    public static final int DEFAULT_MAX_LONG_EDGE = 3200;

    /** The receipt is looked for in a copy this size: enough to find its corners, small enough to be quick. */
    private static final int DETECTION_LONG_EDGE = 800;

    private final int maxLongEdge;

    public ReceiptPhotoNormalizer() {
        this(DEFAULT_MAX_LONG_EDGE);
    }

    ReceiptPhotoNormalizer(int maxLongEdge) {
        this.maxLongEdge = Math.max(100, maxLongEdge);
    }

    public NormalizedPhoto normalize(BufferedImage photo, int exifOrientation) {
        List<String> steps = new ArrayList<>();
        GrayImage gray = GrayImage.of(photo);
        if (exifOrientation >= 2 && exifOrientation <= 8) {
            gray = ExifOrientation.upright(gray, exifOrientation);
            steps.add("turned upright (EXIF orientation %d)".formatted(exifOrientation));
        }

        int detectionFactor = Math.max(1, (int) Math.ceil(Math.max(gray.width(), gray.height()) / (double) DETECTION_LONG_EDGE));
        GrayImage small = gray.shrunkBy(detectionFactor);
        Optional<Quad> outline = ReceiptOutline.find(small);

        GrayImage straight;
        if (outline.isPresent()) {
            Quad quad = outline.get().resized((double) gray.width() / small.width(), (double) gray.height() / small.height());
            straight = straightened(gray, quad);
            steps.add("cropped to the receipt and straightened (%dx%d)".formatted(straight.width(), straight.height()));
        } else {
            straight = withinMaxSize(gray);
            steps.add("no receipt outline found: the whole photo is read");
        }
        if (straight.width() != gray.width() || straight.height() != gray.height()) {
            steps.add("size %dx%d -> %dx%d".formatted(gray.width(), gray.height(), straight.width(), straight.height()));
        }
        GrayImage flat = IlluminationFlattener.flatten(straight);
        steps.add("evened out light and shadows");
        double skew = PrintSkew.angleOf(flat);
        if (Math.abs(skew) >= PrintSkew.MIN_DEGREES) {
            flat = PrintSkew.levelled(flat, skew);
            steps.add(String.format(Locale.ROOT, "levelled the print (%.1f degrees)", skew));
        }
        return new NormalizedPhoto(flat.toBufferedImage(), outline.isPresent(), steps);
    }

    private GrayImage straightened(GrayImage gray, Quad quad) {
        double scale = Math.min(1.0, maxLongEdge / Math.max(quad.width(), quad.height()));
        int width = Math.max(2, (int) Math.round(quad.width() * scale));
        int height = Math.max(2, (int) Math.round(quad.height() * scale));
        int shrink = (int) Math.floor(1 / scale);
        if (shrink >= 2) {
            // Sampling a much larger photo pixel by pixel would alias the print: average it down first.
            GrayImage smaller = gray.shrunkBy(shrink);
            Quad onSmaller = quad.resized((double) smaller.width() / gray.width(), (double) smaller.height() / gray.height());
            return PerspectiveWarp.warp(smaller, onSmaller, width, height);
        }
        return PerspectiveWarp.warp(gray, quad, width, height);
    }

    private GrayImage withinMaxSize(GrayImage gray) {
        int longEdge = Math.max(gray.width(), gray.height());
        if (longEdge <= maxLongEdge) {
            return gray;
        }
        double scale = (double) maxLongEdge / longEdge;
        return gray.scaledTo(Math.max(1, (int) Math.round(gray.width() * scale)), Math.max(1, (int) Math.round(gray.height() * scale)));
    }
}
