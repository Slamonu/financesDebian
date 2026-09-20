package pt.finances.management.invoice.ocr;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;

public class OcrRegionCropper {

    public RegionPixelBounds bounds(PageImage pageImage, OcrRegion region, int paddingPixels) {
        int imageWidth = pageImage == null ? 1 : pageImage.width();
        int imageHeight = pageImage == null ? 1 : pageImage.height();
        int padding = Math.max(0, paddingPixels);

        int left = (int) Math.floor(region.x() * imageWidth) - padding;
        int top = (int) Math.floor(region.y() * imageHeight) - padding;
        int right = (int) Math.ceil((Math.min(1.0, region.x() + region.width()) * imageWidth) - 1e-9) + padding;
        int bottom = (int) Math.ceil((Math.min(1.0, region.y() + region.height()) * imageHeight) - 1e-9) + padding;

        left = Math.max(0, Math.min(imageWidth - 1, left));
        top = Math.max(0, Math.min(imageHeight - 1, top));
        right = Math.max(left + 1, Math.min(imageWidth, right));
        bottom = Math.max(top + 1, Math.min(imageHeight, bottom));

        return new RegionPixelBounds(left, top, right - left, bottom - top);
    }

    public BufferedImage crop(BufferedImage image, RegionPixelBounds bounds) {
        BufferedImage source = image.getSubimage(bounds.left(), bounds.top(), bounds.width(), bounds.height());
        BufferedImage copy = new BufferedImage(source.getWidth(), source.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = copy.createGraphics();
        try {
            graphics.drawImage(source, 0, 0, null);
        } finally {
            graphics.dispose();
        }
        return copy;
    }

    public record RegionPixelBounds(int left, int top, int width, int height) {
        public RegionPixelBounds {
            left = Math.max(0, left);
            top = Math.max(0, top);
            width = Math.max(1, width);
            height = Math.max(1, height);
        }
    }
}
