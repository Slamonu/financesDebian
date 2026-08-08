package pt.finances.management.invoice.ocr;

import java.nio.file.Path;

public record PreprocessedImage(
        Path imageFile,
        OcrPreprocessingStrategy strategy,
        int originalWidth,
        int originalHeight,
        int imageWidth,
        int imageHeight,
        int cropLeft,
        int cropTop,
        int cropWidth,
        int cropHeight,
        boolean cropped
) {
    public PreprocessedImage {
        strategy = strategy == null ? OcrPreprocessingStrategy.ORIGINAL : strategy;
        originalWidth = Math.max(0, originalWidth);
        originalHeight = Math.max(0, originalHeight);
        imageWidth = Math.max(0, imageWidth);
        imageHeight = Math.max(0, imageHeight);
        cropLeft = Math.max(0, cropLeft);
        cropTop = Math.max(0, cropTop);
        cropWidth = Math.max(0, cropWidth);
        cropHeight = Math.max(0, cropHeight);
    }

    public static PreprocessedImage original(Path imageFile) {
        return new PreprocessedImage(
                imageFile,
                OcrPreprocessingStrategy.ORIGINAL,
                0,
                0,
                0,
                0,
                0,
                0,
                0,
                0,
                false
        );
    }

    public boolean hasKnownGeometry() {
        return originalWidth > 0
                && originalHeight > 0
                && imageWidth > 0
                && imageHeight > 0
                && cropWidth > 0
                && cropHeight > 0;
    }

    public boolean needsCoordinateTransform() {
        return hasKnownGeometry()
                && (cropped || imageWidth != originalWidth || imageHeight != originalHeight);
    }

    public double toOriginalX(double normalizedX) {
        if (!hasKnownGeometry()) {
            return normalizedX;
        }
        double xInProcessedImage = normalizedX * imageWidth;
        double xInOriginalCrop = xInProcessedImage * cropWidth / Math.max(1.0, imageWidth);
        return clamp((cropLeft + xInOriginalCrop) / Math.max(1.0, originalWidth));
    }

    public double toOriginalY(double normalizedY) {
        if (!hasKnownGeometry()) {
            return normalizedY;
        }
        double yInProcessedImage = normalizedY * imageHeight;
        double yInOriginalCrop = yInProcessedImage * cropHeight / Math.max(1.0, imageHeight);
        return clamp((cropTop + yInOriginalCrop) / Math.max(1.0, originalHeight));
    }

    public double toOriginalWidth(double normalizedWidth) {
        if (!hasKnownGeometry()) {
            return normalizedWidth;
        }
        return clamp(normalizedWidth * cropWidth / Math.max(1.0, originalWidth));
    }

    public double toOriginalHeight(double normalizedHeight) {
        if (!hasKnownGeometry()) {
            return normalizedHeight;
        }
        return clamp(normalizedHeight * cropHeight / Math.max(1.0, originalHeight));
    }

    private double clamp(double value) {
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            return 0.0;
        }
        return Math.max(0.0, Math.min(1.0, value));
    }
}
