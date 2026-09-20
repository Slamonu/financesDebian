package pt.finances.management.invoice.ocr;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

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

        assertThat(bounds.left()).isEqualTo(80);
        assertThat(bounds.top()).isEqualTo(380);
        assertThat(bounds.width()).isEqualTo(340);
        assertThat(bounds.height()).isEqualTo(240);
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

        assertThat(bounds.left()).isEqualTo(880);
        assertThat(bounds.top()).isEqualTo(1880);
        assertThat(bounds.left() + bounds.width()).isEqualTo(1000);
        assertThat(bounds.top() + bounds.height()).isEqualTo(2000);
    }
}
