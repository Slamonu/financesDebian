package pt.finances.management.invoice.ocr;

import java.util.Locale;
import java.util.Optional;

public enum OcrPreprocessingStrategy {
    ORIGINAL,
    GRAYSCALE,
    HIGH_CONTRAST,
    BINARIZED,
    UPSCALED_GRAYSCALE;

    public static Optional<OcrPreprocessingStrategy> fromConfigValue(String value) {
        if (value == null || value.isBlank()) {
            return Optional.empty();
        }
        String normalized = value.strip()
                .replace('-', '_')
                .replace(' ', '_')
                .toUpperCase(Locale.ROOT);
        try {
            return Optional.of(OcrPreprocessingStrategy.valueOf(normalized));
        } catch (IllegalArgumentException ex) {
            return Optional.empty();
        }
    }
}
