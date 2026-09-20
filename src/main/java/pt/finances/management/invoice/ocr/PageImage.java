package pt.finances.management.invoice.ocr;

import java.nio.file.Path;

public record PageImage(
        int page,
        Path imageFile,
        int width,
        int height,
        Integer dpi
) {
    public PageImage {
        page = Math.max(1, page);
        width = Math.max(1, width);
        height = Math.max(1, height);
        dpi = dpi == null || dpi <= 0 ? null : dpi;
    }
}
