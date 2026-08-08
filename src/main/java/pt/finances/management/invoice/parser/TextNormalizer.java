package pt.finances.management.invoice.parser;

import java.text.Normalizer;
import java.util.Locale;

public final class TextNormalizer {

    private TextNormalizer() {
    }

    public static String normalize(String value) {
        if (value == null || value.isBlank()) {
            return "";
        }
        String withoutAccents = Normalizer.normalize(value, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "");
        return withoutAccents
                .replace('€', ' ')
                .toLowerCase(Locale.ROOT)
                .replaceAll("[\\u00A0\\t]+", " ")
                .replaceAll("\\s+", " ")
                .strip();
    }
}
