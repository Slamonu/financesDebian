package pt.finances.management.invoice.ocr;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.from;

class OcrImagePreprocessorTest {

    private final OcrImagePreprocessor preprocessor = new OcrImagePreprocessor();

    @TempDir
    Path tempDir;

    @Test
    void cropsContentWithPadding() throws Exception {
        PreprocessedImage originalVariant = preprocessReceiptWithCenteredContent().getFirst();

        assertThat(originalVariant)
                .returns(true, from(PreprocessedImage::cropped))
                .matches(image -> image.cropLeft() <= 120, "crop left <= 120 (content left edge)")
                .matches(image -> image.cropTop() <= 70, "crop top <= 70 (content top edge)")
                .matches(image -> image.cropWidth() < 400, "crop width < 400 (image width)");
    }

    @Test
    void keepsCoordinateTransformToOriginalImage() throws Exception {
        PreprocessedImage originalVariant = preprocessReceiptWithCenteredContent().getFirst();

        assertThat(new double[]{originalVariant.toOriginalX(0.0), originalVariant.toOriginalY(0.0)})
                .containsExactly(
                        new double[]{originalVariant.cropLeft() / 400.0, originalVariant.cropTop() / 300.0},
                        within(0.0001)
                );
    }

    @Test
    void writesEveryRequestedPreprocessingVariant() throws Exception {
        List<PreprocessedImage> images = preprocessReceiptWithCenteredContent();

        assertThat(Files.exists(images.get(1).imageFile())).isTrue();
    }

    @Test
    void readsBinaryPpmRenderedByPdfToPpm() throws Exception {
        assertThat(preprocessBinaryPpm())
                .singleElement()
                .returns(2, from(PreprocessedImage::imageWidth))
                .returns(1, from(PreprocessedImage::imageHeight));
    }

    @Test
    void writesPreprocessedImageForBinaryPpm() throws Exception {
        List<PreprocessedImage> images = preprocessBinaryPpm();

        assertThat(Files.exists(images.getFirst().imageFile())).isTrue();
    }

    @Test
    void preprocessesSemanticRegionFromOriginalPage() throws Exception {
        assertThat(preprocessQuantityRegion())
                .returns(true, from(PreprocessedImage::cropped))
                .returns(1000, from(PreprocessedImage::originalWidth))
                .returns(2000, from(PreprocessedImage::originalHeight))
                .returns(390, from(PreprocessedImage::cropLeft))
                .returns(470, from(PreprocessedImage::cropTop))
                .returns(100, from(PreprocessedImage::cropWidth))
                .returns(100, from(PreprocessedImage::cropHeight));
    }

    @Test
    void preprocessesSemanticRegionWithScale() throws Exception {
        assertThat(preprocessQuantityRegion())
                .returns(200, from(PreprocessedImage::imageWidth))
                .returns(200, from(PreprocessedImage::imageHeight));
    }

    @Test
    void preprocessesSemanticRegionWithTransformToOriginalPage() throws Exception {
        PreprocessedImage crop = preprocessQuantityRegion();

        assertThat(new double[]{crop.toOriginalX(0.0), crop.toOriginalY(0.0), crop.toOriginalWidth(1.0)})
                .containsExactly(new double[]{0.39, 0.235, 0.10}, within(0.0001));
    }

    @Test
    void preprocessesSemanticRegionIntoImageFile() throws Exception {
        PreprocessedImage crop = preprocessQuantityRegion();

        assertThat(Files.exists(crop.imageFile())).isTrue();
    }

    private List<PreprocessedImage> preprocessReceiptWithCenteredContent() throws IOException {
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

        return preprocessor.preprocess(
                imageFile,
                List.of(OcrPreprocessingStrategy.ORIGINAL, OcrPreprocessingStrategy.GRAYSCALE),
                tempDir.resolve("out"),
                20
        );
    }

    private List<PreprocessedImage> preprocessBinaryPpm() throws IOException {
        Path imageFile = tempDir.resolve("page.ppm");
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        output.write("P6\n2 1\n255\n".getBytes(StandardCharsets.US_ASCII));
        output.write(new byte[]{0, 0, 0, (byte) 255, (byte) 255, (byte) 255});
        Files.write(imageFile, output.toByteArray());

        return preprocessor.preprocess(
                imageFile,
                List.of(OcrPreprocessingStrategy.GRAYSCALE),
                tempDir.resolve("ppm-out"),
                0
        );
    }

    private PreprocessedImage preprocessQuantityRegion() throws IOException {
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

        return images.getFirst();
    }

    private org.assertj.core.data.Offset<Double> within(double value) {
        return org.assertj.core.data.Offset.offset(value);
    }
}
