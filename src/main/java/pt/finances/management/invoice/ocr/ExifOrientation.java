package pt.finances.management.invoice.ocr;

/**
 * The EXIF orientation of a JPEG photo (#113). Phones store a photo the way the sensor saw it and record in the EXIF
 * block how to turn it for display; Java's image reader ignores that, so a photo taken upright can reach OCR sideways.
 * <p>
 * Only the orientation tag of the first EXIF block is read. Anything else (no EXIF, a PNG, a damaged block) counts as
 * upright, so a photo is never refused because of its metadata.
 */
public final class ExifOrientation {

    /** Shown as stored. */
    public static final int UPRIGHT = 1;

    private static final int ORIENTATION_TAG = 0x0112;
    private static final int SHORT_TYPE = 3;

    private ExifOrientation() {
    }

    /** The EXIF orientation (1 to 8) of the image file, or {@link #UPRIGHT} when it has none. */
    public static int read(byte[] image) {
        try {
            return orientationOf(image);
        } catch (RuntimeException damaged) {
            return UPRIGHT;
        }
    }

    private static int orientationOf(byte[] jpeg) {
        if (jpeg == null || jpeg.length < 4 || (jpeg[0] & 0xFF) != 0xFF || (jpeg[1] & 0xFF) != 0xD8) {
            return UPRIGHT;
        }
        int position = 2;
        while (position + 4 <= jpeg.length) {
            if ((jpeg[position] & 0xFF) != 0xFF) {
                return UPRIGHT;
            }
            int marker = jpeg[position + 1] & 0xFF;
            if (marker == 0xFF) {
                position++;
                continue;
            }
            if (marker == 0xDA || marker == 0xD9) {
                return UPRIGHT; // the image data starts: no EXIF block came before it
            }
            int length = unsigned16(jpeg, position + 2, false);
            int end = position + 2 + length;
            if (length < 2 || end > jpeg.length) {
                return UPRIGHT;
            }
            if (marker == 0xE1 && isExifBlock(jpeg, position + 4, end)) {
                return orientationInTiff(jpeg, position + 10, end);
            }
            position = end;
        }
        return UPRIGHT;
    }

    private static boolean isExifBlock(byte[] jpeg, int start, int end) {
        return start + 6 <= end && jpeg[start] == 'E' && jpeg[start + 1] == 'x' && jpeg[start + 2] == 'i'
                && jpeg[start + 3] == 'f' && jpeg[start + 4] == 0 && jpeg[start + 5] == 0;
    }

    private static int orientationInTiff(byte[] jpeg, int tiff, int end) {
        if (tiff + 8 > end) {
            return UPRIGHT;
        }
        boolean littleEndian;
        if (jpeg[tiff] == 'I' && jpeg[tiff + 1] == 'I') {
            littleEndian = true;
        } else if (jpeg[tiff] == 'M' && jpeg[tiff + 1] == 'M') {
            littleEndian = false;
        } else {
            return UPRIGHT;
        }
        if (unsigned16(jpeg, tiff + 2, littleEndian) != 42) {
            return UPRIGHT;
        }
        long firstDirectory = unsigned32(jpeg, tiff + 4, littleEndian);
        if (firstDirectory < 8 || tiff + firstDirectory + 2 > end) {
            return UPRIGHT;
        }
        int directory = (int) (tiff + firstDirectory);
        int entries = unsigned16(jpeg, directory, littleEndian);
        for (int index = 0; index < entries; index++) {
            int entry = directory + 2 + index * 12;
            if (entry + 12 > end) {
                return UPRIGHT;
            }
            if (unsigned16(jpeg, entry, littleEndian) == ORIENTATION_TAG) {
                int value = unsigned16(jpeg, entry + 8, littleEndian);
                boolean valid = unsigned16(jpeg, entry + 2, littleEndian) == SHORT_TYPE && value >= 1 && value <= 8;
                return valid ? value : UPRIGHT;
            }
        }
        return UPRIGHT;
    }

    /** The image turned (and, for orientations 2, 4, 5 and 7, mirrored) the way the EXIF orientation says to show it. */
    static GrayImage upright(GrayImage stored, int orientation) {
        if (orientation < 2 || orientation > 8) {
            return stored;
        }
        int w = stored.width();
        int h = stored.height();
        boolean swapped = orientation >= 5;
        GrayImage shown = new GrayImage(swapped ? h : w, swapped ? w : h);
        for (int y = 0; y < shown.height(); y++) {
            for (int x = 0; x < shown.width(); x++) {
                int value = switch (orientation) {
                    case 2 -> stored.get(w - 1 - x, y);
                    case 3 -> stored.get(w - 1 - x, h - 1 - y);
                    case 4 -> stored.get(x, h - 1 - y);
                    case 5 -> stored.get(y, x);
                    case 6 -> stored.get(y, h - 1 - x);
                    case 7 -> stored.get(w - 1 - y, h - 1 - x);
                    default -> stored.get(w - 1 - y, x);
                };
                shown.set(x, y, value);
            }
        }
        return shown;
    }

    private static int unsigned16(byte[] bytes, int at, boolean littleEndian) {
        int first = bytes[at] & 0xFF;
        int second = bytes[at + 1] & 0xFF;
        return littleEndian ? first | second << 8 : first << 8 | second;
    }

    private static long unsigned32(byte[] bytes, int at, boolean littleEndian) {
        long first = unsigned16(bytes, at, littleEndian);
        long second = unsigned16(bytes, at + 2, littleEndian);
        return littleEndian ? first | second << 16 : first << 16 | second;
    }
}
