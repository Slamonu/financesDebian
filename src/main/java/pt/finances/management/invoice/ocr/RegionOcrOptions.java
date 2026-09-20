package pt.finances.management.invoice.ocr;

import java.util.List;

public record RegionOcrOptions(
        List<Integer> pageSegmentationModes,
        List<OcrPreprocessingStrategy> preprocessingStrategies,
        boolean numericWhitelist,
        double scaleFactor,
        int paddingPixels
) {
    public RegionOcrOptions {
        pageSegmentationModes = pageSegmentationModes == null || pageSegmentationModes.isEmpty()
                ? List.of(6)
                : pageSegmentationModes.stream()
                .filter(psm -> psm != null && psm >= 3 && psm <= 13)
                .distinct()
                .toList();
        if (pageSegmentationModes.isEmpty()) {
            pageSegmentationModes = List.of(6);
        }
        preprocessingStrategies = preprocessingStrategies == null || preprocessingStrategies.isEmpty()
                ? List.of(OcrPreprocessingStrategy.ORIGINAL)
                : preprocessingStrategies.stream().distinct().toList();
        scaleFactor = Double.isNaN(scaleFactor) || Double.isInfinite(scaleFactor)
                ? 1.0
                : Math.max(1.0, Math.min(4.0, scaleFactor));
        paddingPixels = Math.max(0, paddingPixels);
    }
}
