package pt.finances.management.invoice.ocr;

import java.util.List;

public record OcrRegion(
        String id,
        int page,
        double x,
        double y,
        double width,
        double height,
        RegionPurpose purpose,
        List<String> evidenceIds,
        String semanticColumn
) {
    public OcrRegion {
        id = id == null || id.isBlank() ? "region-p%02d".formatted(Math.max(1, page)) : id;
        page = Math.max(1, page);
        x = clamp(x);
        y = clamp(y);
        width = clamp(width);
        height = clamp(height);
        if (x + width > 1.0) {
            width = Math.max(0.0, 1.0 - x);
        }
        if (y + height > 1.0) {
            height = Math.max(0.0, 1.0 - y);
        }
        purpose = purpose == null ? RegionPurpose.ITEM_ROW : purpose;
        evidenceIds = evidenceIds == null ? List.of() : List.copyOf(evidenceIds);
        semanticColumn = semanticColumn == null || semanticColumn.isBlank() ? purpose.name() : semanticColumn;
    }

    private static double clamp(double value) {
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            return 0.0;
        }
        return Math.max(0.0, Math.min(1.0, value));
    }
}
