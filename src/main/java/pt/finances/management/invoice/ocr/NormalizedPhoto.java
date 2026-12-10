package pt.finances.management.invoice.ocr;

import java.awt.image.BufferedImage;
import java.util.List;

/**
 * A photo prepared for OCR (#113): grayscale, upright, cropped to the receipt and straightened when the receipt was
 * found, with even light.
 *
 * @param receiptFound whether the receipt's outline was found; otherwise {@code image} is the whole photo
 * @param steps        what was done, for the extraction diagnostics
 */
public record NormalizedPhoto(BufferedImage image, boolean receiptFound, List<String> steps) {

    public NormalizedPhoto {
        steps = List.copyOf(steps);
    }
}
