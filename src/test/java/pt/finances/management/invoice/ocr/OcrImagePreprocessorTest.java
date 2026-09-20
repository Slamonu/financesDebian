package pt.finances.management.invoice.ocr;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class OcrImagePreprocessorTest {

    private final OcrImagePreprocessor preprocessor = new OcrImagePreprocessor();

    @TempDir
    Path tempDir;

    @Test
    void cropsContentWithPaddingAndKeepsCoordinateTransformToOriginalImage() throws Exception {
        Path imageFile = tempDir.resolve("receipt.png");
        BufferedImage image = new BufferedImage(400, 300, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        try {
            graphics.setColor(Color.WHITE);
            graphics.fillRect(0, 0, image.getWidth(), image.getHeight());
            graphics.setColor(Color.BLACK);
            graphics.fillRect(120, 70, 120, 80);
        } finally {
            graphics.dispose();
        }
        ImageIO.write(image, "png", imageFile.toFile());

        List<PreprocessedImage> images = preprocessor.preprocess(
                imageFile,
                List.of(OcrPreprocessingStrategy.ORIGINAL, OcrPreprocessingStrategy.GRAYSCALE),
                tempDir.resolve("out"),
                20
        );

        PreprocessedImage originalVariant = images.getFirst();
        assertThat(originalVariant.cropped()).isTrue();
        assertThat(originalVariant.cropLeft()).isLessThanOrEqualTo(120);
        assertThat(originalVariant.cropTop()).isLessThanOrEqualTo(70);
        assertThat(originalVariant.cropWidth()).isLessThan(400);
        assertThat(originalVariant.toOriginalX(0.0)).isCloseTo(originalVariant.cropLeft() / 400.0, within(0.0001));
        assertThat(originalVariant.toOriginalY(0.0)).isCloseTo(originalVariant.cropTop() / 300.0, within(0.0001));
        assertThat(Files.exists(images.get(1).imageFile())).isTrue();
    }

    @Test
    void readsBinaryPpmRenderedByPdfToPpm() throws Exception {
        Path imageFile = tempDir.resolve("page.ppm");
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        output.write("P6\n2 1\n255\n".getBytes(StandardCharsets.US_ASCII));
        output.write(new byte[]{0, 0, 0, (byte) 255, (byte) 255, (byte) 255});
        Files.write(imageFile, output.toByteArray());

        List<PreprocessedImage> images = preprocessor.preprocess(
                imageFile,
                List.of(OcrPreprocessingStrategy.GRAYSCALE),
                tempDir.resolve("ppm-out"),
                0
        );

        assertThat(images).hasSize(1);
        assertThat(images.getFirst().imageWidth()).isEqualTo(2);
        assertThat(images.getFirst().imageHeight()).isEqualTo(1);
        assertThat(Files.exists(images.getFirst().imageFile())).isTrue();
    }

    @Test
    void preprocessesSemanticRegionFromOriginalPageWithScaleAndTransform() throws Exception {
        Path imageFile = tempDir.resolve("page.png");
        BufferedImage image = new BufferedImage(1000, 2000, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        try {
            graphics.setColor(Color.WHITE);
            graphics.fillRect(0, 0, image.getWidth(), image.getHeight());
            graphics.setColor(Color.BLACK);
            graphics.drawString("19,81", 420, 510);
        } finally {
            graphics.dispose();
        }
        ImageIO.write(image, "png", imageFile.toFile());

        PageImage page = preprocessor.pageImage(imageFile, 1, 500);
        OcrRegion region = new OcrRegion(
                "roi-row-0011-quantity",
                1,
                0.40,
                0.24,
                0.08,
                0.04,
                RegionPurpose.ITEM_QUANTITY,
                List.of("row-0011"),
                "quantity"
        );

        List<PreprocessedImage> images = preprocessor.preprocessRegion(
                page,
                region,
                new RegionOcrOptions(List.of(7), List.of(OcrPreprocessingStrategy.ORIGINAL), true, 2.0, 10),
                tempDir.resolve("roi-out")
        );

        PreprocessedImage crop = images.getFirst();
        assertThat(crop.cropped()).isTrue();
        assertThat(crop.originalWidth()).isEqualTo(1000);
        assertThat(crop.originalHeight()).isEqualTo(2000);
        assertThat(crop.cropLeft()).isEqualTo(390);
        assertThat(crop.cropTop()).isEqualTo(470);
        assertThat(crop.cropWidth()).isEqualTo(100);
        assertThat(crop.cropHeight()).isEqualTo(100);
        assertThat(crop.imageWidth()).isEqualTo(200);
        assertThat(crop.imageHeight()).isEqualTo(200);
        assertThat(crop.toOriginalX(0.0)).isCloseTo(0.39, within(0.0001));
        assertThat(crop.toOriginalY(0.0)).isCloseTo(0.235, within(0.0001));
        assertThat(crop.toOriginalWidth(1.0)).isCloseTo(0.10, within(0.0001));
        assertThat(Files.exists(crop.imageFile())).isTrue();
    }

    private org.assertj.core.data.Offset<Double> within(double value) {
        return org.assertj.core.data.Offset.offset(value);
    }
}
