package pt.finances.management.invoice.ocr;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.awt.image.ConvolveOp;
import java.awt.image.Kernel;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public class OcrImagePreprocessor {

    private final OcrRegionCropper regionCropper = new OcrRegionCropper();

    public List<PreprocessedImage> preprocess(Path inputImage,
                                              List<OcrPreprocessingStrategy> strategies,
                                              Path outputDirectory,
                                              int cropPaddingPixels) throws IOException {
        Files.createDirectories(outputDirectory);
        BufferedImage original = readImage(inputImage);
        CropBounds crop = detectContentBounds(original, cropPaddingPixels);
        BufferedImage cropped = crop.cropped()
                ? copy(original.getSubimage(crop.left(), crop.top(), crop.width(), crop.height()))
                : original;

        List<PreprocessedImage> images = new ArrayList<>();
        int index = 1;
        for (OcrPreprocessingStrategy strategy : uniqueStrategies(strategies)) {
            BufferedImage processed = switch (strategy) {
                case ORIGINAL -> cropped;
                case GRAYSCALE -> grayscale(cropped);
                case HIGH_CONTRAST -> sharpen(contrastStretch(grayscale(cropped)));
                case BINARIZED -> binarize(grayscale(cropped));
                case UPSCALED_GRAYSCALE -> upscaleIfUseful(sharpen(grayscale(cropped)));
            };

            Path imagePath = inputImage;
            if (strategy != OcrPreprocessingStrategy.ORIGINAL || crop.cropped()) {
                imagePath = outputDirectory.resolve("pre-%03d-%s.png".formatted(index, strategy.name().toLowerCase()));
                ImageIO.write(processed, "png", imagePath.toFile());
            }

            images.add(new PreprocessedImage(
                    imagePath,
                    strategy,
                    original.getWidth(),
                    original.getHeight(),
                    processed.getWidth(),
                    processed.getHeight(),
                    crop.left(),
                    crop.top(),
                    crop.width(),
                    crop.height(),
                    crop.cropped()
            ));
            index++;
        }
        return images;
    }

    public PageImage pageImage(Path imageFile, int page, Integer dpi) throws IOException {
        BufferedImage image = readImage(imageFile);
        return new PageImage(page, imageFile, image.getWidth(), image.getHeight(), dpi);
    }

    public List<PreprocessedImage> preprocessRegion(PageImage pageImage,
                                                    OcrRegion region,
                                                    RegionOcrOptions options,
                                                    Path outputDirectory) throws IOException {
        Files.createDirectories(outputDirectory);
        RegionOcrOptions safeOptions = options == null
                ? new RegionOcrOptions(List.of(6), List.of(OcrPreprocessingStrategy.ORIGINAL), false, 1.0, 0)
                : options;
        BufferedImage original = readImage(pageImage.imageFile());
        OcrRegionCropper.RegionPixelBounds bounds = regionCropper.bounds(pageImage, region, safeOptions.paddingPixels());
        BufferedImage cropped = regionCropper.crop(original, bounds);

        List<PreprocessedImage> images = new ArrayList<>();
        int index = 1;
        for (OcrPreprocessingStrategy strategy : uniqueStrategies(safeOptions.preprocessingStrategies())) {
            BufferedImage processed = switch (strategy) {
                case ORIGINAL -> copy(cropped);
                case GRAYSCALE -> grayscale(cropped);
                case HIGH_CONTRAST -> sharpen(contrastStretch(grayscale(cropped)));
                case BINARIZED -> binarize(grayscale(cropped));
                case UPSCALED_GRAYSCALE -> upscaleIfUseful(sharpen(grayscale(cropped)));
            };
            if (safeOptions.scaleFactor() > 1.0) {
                processed = scale(processed, safeOptions.scaleFactor());
            }

            Path imagePath = outputDirectory.resolve("roi-%03d-%s.png".formatted(index, strategy.name().toLowerCase()));
            ImageIO.write(processed, "png", imagePath.toFile());
            images.add(new PreprocessedImage(
                    imagePath,
                    strategy,
                    pageImage.width(),
                    pageImage.height(),
                    processed.getWidth(),
                    processed.getHeight(),
                    bounds.left(),
                    bounds.top(),
                    bounds.width(),
                    bounds.height(),
                    true
            ));
            index++;
        }
        return images;
    }

    private Set<OcrPreprocessingStrategy> uniqueStrategies(List<OcrPreprocessingStrategy> strategies) {
        Set<OcrPreprocessingStrategy> unique = new LinkedHashSet<>();
        if (strategies != null) {
            unique.addAll(strategies);
        }
        if (unique.isEmpty()) {
            unique.add(OcrPreprocessingStrategy.ORIGINAL);
        }
        return unique;
    }

    private BufferedImage readImage(Path imageFile) throws IOException {
        BufferedImage image = ImageIO.read(imageFile.toFile());
        if (image != null) {
            return toRgb(image);
        }
        return toRgb(PnmImageIO.read(imageFile));
    }

    private BufferedImage toRgb(BufferedImage source) {
        if (source.getType() == BufferedImage.TYPE_INT_RGB) {
            return source;
        }
        BufferedImage image = new BufferedImage(source.getWidth(), source.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        try {
            graphics.drawImage(source, 0, 0, null);
        } finally {
            graphics.dispose();
        }
        return image;
    }

    private CropBounds detectContentBounds(BufferedImage image, int paddingPixels) {
        int width = image.getWidth();
        int height = image.getHeight();
        if (width <= 0 || height <= 0) {
            return CropBounds.full(width, height);
        }

        int stride = stride(width, height);
        int[] histogram = new int[256];
        int sampled = 0;
        for (int y = 0; y < height; y += stride) {
            for (int x = 0; x < width; x += stride) {
                histogram[luma(image.getRGB(x, y))]++;
                sampled++;
            }
        }
        int background = percentile(histogram, sampled, 0.92);
        if (background < 110) {
            return CropBounds.full(width, height);
        }

        int threshold = Math.max(25, Math.min(245, background - 24));
        int minX = width;
        int minY = height;
        int maxX = -1;
        int maxY = -1;
        int contentPixels = 0;
        for (int y = 0; y < height; y += stride) {
            for (int x = 0; x < width; x += stride) {
                if (luma(image.getRGB(x, y)) <= threshold) {
                    minX = Math.min(minX, x);
                    minY = Math.min(minY, y);
                    maxX = Math.max(maxX, x);
                    maxY = Math.max(maxY, y);
                    contentPixels++;
                }
            }
        }

        if (contentPixels < 64 || maxX < minX || maxY < minY) {
            return CropBounds.full(width, height);
        }

        int padding = Math.max(0, paddingPixels);
        int left = Math.max(0, minX - padding);
        int top = Math.max(0, minY - padding);
        int right = Math.min(width - 1, maxX + padding);
        int bottom = Math.min(height - 1, maxY + padding);
        int cropWidth = Math.max(1, right - left + 1);
        int cropHeight = Math.max(1, bottom - top + 1);
        double cropRatio = (cropWidth * (double) cropHeight) / Math.max(1.0, width * (double) height);

        if (cropRatio > 0.97
                || cropRatio < 0.015
                || cropWidth < width * 0.12
                || cropHeight < height * 0.12) {
            return CropBounds.full(width, height);
        }

        return new CropBounds(left, top, cropWidth, cropHeight, true);
    }

    private int stride(int width, int height) {
        long pixels = width * (long) height;
        if (pixels > 12_000_000L) {
            return 3;
        }
        if (pixels > 4_000_000L) {
            return 2;
        }
        return 1;
    }

    private int percentile(int[] histogram, int total, double percentile) {
        int target = Math.max(1, (int) Math.round(total * percentile));
        int cumulative = 0;
        for (int i = 0; i < histogram.length; i++) {
            cumulative += histogram[i];
            if (cumulative >= target) {
                return i;
            }
        }
        return 255;
    }

    private BufferedImage grayscale(BufferedImage source) {
        BufferedImage image = new BufferedImage(source.getWidth(), source.getHeight(), BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < source.getHeight(); y++) {
            for (int x = 0; x < source.getWidth(); x++) {
                int gray = luma(source.getRGB(x, y));
                image.setRGB(x, y, rgb(gray, gray, gray));
            }
        }
        return image;
    }

    private BufferedImage contrastStretch(BufferedImage source) {
        int[] histogram = new int[256];
        for (int y = 0; y < source.getHeight(); y++) {
            for (int x = 0; x < source.getWidth(); x++) {
                histogram[luma(source.getRGB(x, y))]++;
            }
        }
        int total = source.getWidth() * source.getHeight();
        int low = percentile(histogram, total, 0.02);
        int high = percentile(histogram, total, 0.985);
        if (high <= low + 12) {
            return copy(source);
        }

        BufferedImage image = new BufferedImage(source.getWidth(), source.getHeight(), BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < source.getHeight(); y++) {
            for (int x = 0; x < source.getWidth(); x++) {
                int gray = luma(source.getRGB(x, y));
                int stretched = (gray - low) * 255 / (high - low);
                int value = clamp(stretched);
                image.setRGB(x, y, rgb(value, value, value));
            }
        }
        return image;
    }

    private BufferedImage binarize(BufferedImage source) {
        int[] histogram = new int[256];
        for (int y = 0; y < source.getHeight(); y++) {
            for (int x = 0; x < source.getWidth(); x++) {
                histogram[luma(source.getRGB(x, y))]++;
            }
        }
        int threshold = otsuThreshold(histogram, source.getWidth() * source.getHeight());
        BufferedImage image = new BufferedImage(source.getWidth(), source.getHeight(), BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < source.getHeight(); y++) {
            for (int x = 0; x < source.getWidth(); x++) {
                int gray = luma(source.getRGB(x, y)) <= threshold ? 0 : 255;
                image.setRGB(x, y, rgb(gray, gray, gray));
            }
        }
        return image;
    }

    private int otsuThreshold(int[] histogram, int totalPixels) {
        double total = totalPixels;
        double sum = 0;
        for (int i = 0; i < histogram.length; i++) {
            sum += i * histogram[i];
        }

        double sumBackground = 0;
        double weightBackground = 0;
        double bestVariance = -1;
        int threshold = 180;
        for (int i = 0; i < histogram.length; i++) {
            weightBackground += histogram[i];
            if (weightBackground == 0) {
                continue;
            }
            double weightForeground = total - weightBackground;
            if (weightForeground == 0) {
                break;
            }
            sumBackground += i * histogram[i];
            double meanBackground = sumBackground / weightBackground;
            double meanForeground = (sum - sumBackground) / weightForeground;
            double difference = meanBackground - meanForeground;
            double variance = weightBackground * weightForeground * difference * difference;
            if (variance > bestVariance) {
                bestVariance = variance;
                threshold = i;
            }
        }
        return threshold;
    }

    private BufferedImage sharpen(BufferedImage source) {
        Kernel kernel = new Kernel(3, 3, new float[]{
                0f, -0.25f, 0f,
                -0.25f, 2f, -0.25f,
                0f, -0.25f, 0f
        });
        return new ConvolveOp(kernel, ConvolveOp.EDGE_NO_OP, null).filter(source, null);
    }

    private BufferedImage upscaleIfUseful(BufferedImage source) {
        double scale = source.getWidth() < 900 || source.getHeight() < 1300 ? 2.0
                : source.getWidth() < 1500 ? 1.5
                : 1.0;
        if (scale <= 1.0) {
            return source;
        }
        int width = Math.max(1, (int) Math.round(source.getWidth() * scale));
        int height = Math.max(1, (int) Math.round(source.getHeight() * scale));
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            graphics.drawImage(source, 0, 0, width, height, null);
        } finally {
            graphics.dispose();
        }
        return image;
    }

    private BufferedImage scale(BufferedImage source, double scale) {
        if (scale <= 1.0) {
            return source;
        }
        int width = Math.max(1, (int) Math.round(source.getWidth() * scale));
        int height = Math.max(1, (int) Math.round(source.getHeight() * scale));
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            graphics.drawImage(source, 0, 0, width, height, null);
        } finally {
            graphics.dispose();
        }
        return image;
    }

    private BufferedImage copy(BufferedImage source) {
        BufferedImage image = new BufferedImage(source.getWidth(), source.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        try {
            graphics.drawImage(source, 0, 0, null);
        } finally {
            graphics.dispose();
        }
        return image;
    }

    private int luma(int rgb) {
        int red = (rgb >> 16) & 0xff;
        int green = (rgb >> 8) & 0xff;
        int blue = rgb & 0xff;
        return (red * 299 + green * 587 + blue * 114) / 1000;
    }

    private int clamp(int value) {
        return Math.max(0, Math.min(255, value));
    }

    private int rgb(int red, int green, int blue) {
        return (clamp(red) << 16) | (clamp(green) << 8) | clamp(blue);
    }

    private record CropBounds(int left, int top, int width, int height, boolean cropped) {
        private static CropBounds full(int width, int height) {
            return new CropBounds(0, 0, Math.max(0, width), Math.max(0, height), false);
        }
    }
}
