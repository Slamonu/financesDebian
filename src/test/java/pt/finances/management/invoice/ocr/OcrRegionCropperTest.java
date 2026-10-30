package pt.finances.management.invoice.ocr;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.from;

class OcrRegionCropperTest {

    private final OcrRegionCropper cropper = new OcrRegionCropper();

    @Test
    void mapsNormalizedSemanticRegionToOriginalPagePixelsWithPadding() {
        PageImage page = new PageImage(1, Path.of("page.png"), 1000, 2000, 500);
        OcrRegion region = new OcrRegion(
                "row-0011-block",
                1,
                0.10,
                0.20,
                0.30,
                0.10,
                RegionPurpose.ITEM_ROW,
                List.of("row-0011"),
                "itemRow"
        );

        OcrRegionCropper.RegionPixelBounds bounds = cropper.bounds(page, region, 20);

        assertThat(bounds)
                .returns(80, from(OcrRegionCropper.RegionPixelBounds::left))
                .returns(380, from(OcrRegionCropper.RegionPixelBounds::top))
                .returns(340, from(OcrRegionCropper.RegionPixelBounds::width))
                .returns(240, from(OcrRegionCropper.RegionPixelBounds::height));
    }

    @Test
    void cropPaddingIsClampedToImageBounds() {
        PageImage page = new PageImage(1, Path.of("page.png"), 1000, 2000, 500);
        OcrRegion region = new OcrRegion(
                "edge-total",
                1,
                0.96,
                0.98,
                0.10,
                0.10,
                RegionPurpose.TOTAL_ROW,
                List.of("row-0099"),
                "total"
        );

        OcrRegionCropper.RegionPixelBounds bounds = cropper.bounds(page, region, 80);

        assertThat(bounds)
                .returns(880, from(OcrRegionCropper.RegionPixelBounds::left))
                .returns(1880, from(OcrRegionCropper.RegionPixelBounds::top))
                .returns(1000, from(clamped -> clamped.left() + clamped.width()))
                .returns(2000, from(clamped -> clamped.top() + clamped.height()));
    }
}
