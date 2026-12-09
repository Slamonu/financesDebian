package pt.finances.management.service;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * How a line text read from an invoice is matched to a remembered product link (#111, INV-PUR-11).
 * <p>
 * The same product is printed slightly differently from one receipt to the next, and OCR adds noise: the quantity in
 * front ("1 BATATA FRITA LIGHT"), a stray bar ("| MELÃO BRANCO C."), punctuation, letter case and spacing. None of
 * that names a different product, so it is left out of the key.
 */
final class ProductLinkKeys {

    static final int MAX_KEY_LENGTH = 255;
    private static final Pattern LEADING_QUANTITY = Pattern.compile("^\\d+(?:[.,]\\d+)?\\s+(?=\\S)");
    private static final Pattern LEADING_NOISE = Pattern.compile("^[^\\p{L}\\p{N}]+");
    private static final Pattern NOT_A_LETTER_OR_DIGIT = Pattern.compile("[^\\p{L}\\p{N}]+");

    private ProductLinkKeys() {
    }

    /** The key of a line text, or null when it has no letters or digits. */
    static String key(String sourceName) {
        if (sourceName == null) {
            return null;
        }
        // The quantity goes first, while its decimal comma still joins it ("0,510 ROMA"), then the punctuation.
        String text = LEADING_NOISE.matcher(sourceName.trim()).replaceFirst("");
        text = LEADING_QUANTITY.matcher(text).replaceFirst("");
        text = NOT_A_LETTER_OR_DIGIT.matcher(text).replaceAll(" ").trim().toUpperCase(Locale.ROOT);
        if (text.isEmpty()) {
            return null;
        }
        return text.length() > MAX_KEY_LENGTH ? text.substring(0, MAX_KEY_LENGTH).trim() : text;
    }
}
