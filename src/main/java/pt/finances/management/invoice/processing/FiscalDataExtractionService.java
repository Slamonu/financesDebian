package pt.finances.management.invoice.processing;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.ReaderException;
import com.google.zxing.Result;
import com.google.zxing.client.j2se.BufferedImageLuminanceSource;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.multi.qrcode.QRCodeMultiReader;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import pt.finances.management.invoice.ocr.ExifOrientation;
import pt.finances.management.invoice.ocr.ReceiptPhotoNormalizer;
import pt.finances.management.service.UploadedFileTypes;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.awt.image.ConvolveOp;
import java.awt.image.Kernel;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class FiscalDataExtractionService {

    private static final Pattern ATCUD_PATTERN = Pattern.compile("\\bATCUD\\s*[:\\-]?\\s*([A-Z0-9]{2,30}-[0-9]{1,30}|[A-Z0-9\\-]{6,60})\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern MONEY_PATTERN = Pattern.compile("-?\\d{1,9}(?:[.,]\\d{2})");
    /*
     * An AT fiscal QR code starts with the issuer's NIF (field A), which some software writes with its country
     * prefix ("A:PT503646776"); any other QR code on the page is ignored.
     */
    private static final Pattern FISCAL_QR_PATTERN = Pattern.compile("^A:(?:[A-Z]{2})?\\d{9}\\*");
    private static final Pattern PREFIXED_NIF_PATTERN = Pattern.compile("^[A-Z]{2}(\\d{9})$");
    private static final int DEFAULT_QR_PDF_DPI = 220;
    /* Below 72 DPI a page is too coarse for any QR code; above 400 one A4 page takes too much memory on the Pi. */
    private static final int MIN_QR_PDF_DPI = 72;
    private static final int MAX_QR_PDF_DPI = 400;

    private final int qrPdfMaxPages;
    private final List<Integer> qrPdfDpis;
    private final ReceiptPhotoNormalizer photoNormalizer = new ReceiptPhotoNormalizer();

    /**
     * @param qrPdfDpis the resolutions tried, in order, to find the QR code on each PDF page (#109): a scan whose
     *                  QR code can't be read at one resolution often can at another
     */
    public FiscalDataExtractionService(@Value("${invoice.processing.qr.pdf-max-pages:${invoice.ocr.pdf-max-pages:3}}") int qrPdfMaxPages,
                                       @Value("${invoice.processing.qr.pdf-dpis:220,300,150}") String qrPdfDpis) {
        this.qrPdfMaxPages = Math.max(1, qrPdfMaxPages);
        this.qrPdfDpis = parseDpis(qrPdfDpis);
    }

    public FiscalExtractionResult extract(MultipartFile file, String text) {
        List<String> warnings = new ArrayList<>();
        String qrText = null;
        try {
            qrText = decodeQr(file);
        } catch (IOException | RuntimeException exception) {
            // A file the QR decoder can't open must not stop the draft; OCR still has its say.
            warnings.add("QR decoding skipped: " + exception.getMessage());
        }
        return fromQrText(qrText, text, warnings);
    }

    /** The fiscal data in the QR code's text (null when no QR code was read), with the document text as fallback for the ATCUD. */
    public FiscalExtractionResult fromQrText(String qrText, String text) {
        return fromQrText(qrText, text, List.of());
    }

    private FiscalExtractionResult fromQrText(String qrText, String text, List<String> warnings) {
        Map<String, String> fields = parsePortugueseFiscalQr(qrText);
        String combinedText = String.join("\n", nullToBlank(qrText), nullToBlank(text));
        String atcud = firstNonBlank(fields.get("H"), fields.get("ATCUD"), extractAtcud(combinedText));

        // O is the total and N the VAT total. Q (the hash) and R (the certificate number) are never amounts.
        BigDecimal total = firstMoney(fields, "O", "Total");
        BigDecimal vatTotal = firstMoney(fields, "N", "IVA", "VatTotal");

        return new FiscalExtractionResult(
                qrText,
                qrText == null || qrText.isBlank() ? "NOT_FOUND" : "DECODED",
                withoutCountryPrefix(firstNonBlank(fields.get("A"), fields.get("NIF_EMITENTE"))),
                withoutCountryPrefix(firstNonBlank(fields.get("B"), fields.get("NIF_ADQUIRENTE"))),
                firstNonBlank(fields.get("G"), fields.get("DOC")),
                isoDate(firstNonBlank(fields.get("F"), fields.get("DATE"))),
                atcud,
                total,
                vatTotal,
                fields,
                warnings
        );
    }

    List<Integer> qrPdfDpis() {
        return qrPdfDpis;
    }

    private static List<Integer> parseDpis(String value) {
        List<Integer> dpis = new ArrayList<>();
        if (value != null) {
            for (String part : value.split(",")) {
                try {
                    int dpi = Integer.parseInt(part.trim());
                    if (dpi >= MIN_QR_PDF_DPI && dpi <= MAX_QR_PDF_DPI && !dpis.contains(dpi)) {
                        dpis.add(dpi);
                    }
                } catch (NumberFormatException ignored) {
                    // Not a resolution; skip it.
                }
            }
        }
        return dpis.isEmpty() ? List.of(DEFAULT_QR_PDF_DPI) : List.copyOf(dpis);
    }

    /* "PT503646776" is the NIF 503646776; the rest of the app keeps NIFs as their 9 digits. */
    private static String withoutCountryPrefix(String nif) {
        if (nif == null) {
            return null;
        }
        Matcher matcher = PREFIXED_NIF_PATTERN.matcher(nif);
        return matcher.matches() ? matcher.group(1) : nif;
    }

    /* The QR code gives the date as yyyyMMdd; the rest of the app uses ISO dates. */
    private static String isoDate(String value) {
        if (value == null || !value.matches("\\d{8}")) {
            return value;
        }
        try {
            return LocalDate.parse(value, DateTimeFormatter.BASIC_ISO_DATE).toString();
        } catch (DateTimeParseException exception) {
            return value;
        }
    }

    String extractAtcud(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        Matcher matcher = ATCUD_PATTERN.matcher(text);
        return matcher.find() ? matcher.group(1).toUpperCase(Locale.ROOT) : null;
    }

    Map<String, String> parsePortugueseFiscalQr(String rawText) {
        if (rawText == null || rawText.isBlank()) {
            return Map.of();
        }
        Map<String, String> fields = new LinkedHashMap<>();
        String[] parts = rawText.split("[*\\n\\r]+");
        for (String part : parts) {
            int separator = part.indexOf(':');
            if (separator <= 0 || separator >= part.length() - 1) {
                continue;
            }
            String key = part.substring(0, separator).trim();
            String value = part.substring(separator + 1).trim();
            if (!key.isBlank() && !value.isBlank()) {
                fields.put(key, value);
            }
        }
        String atcud = extractAtcud(rawText);
        if (atcud != null) {
            fields.putIfAbsent("ATCUD", atcud);
        }
        return fields;
    }

    private String decodeQr(MultipartFile file) throws IOException {
        byte[] data = file.getBytes();
        // The content decides (#15), not the declared type or the filename.
        if (UploadedFileTypes.detect(data).filter(UploadedFileTypes.PDF::equals).isPresent()) {
            try (PDDocument document = Loader.loadPDF(data)) {
                PDFRenderer renderer = new PDFRenderer(document);
                // A phone photo saved as a PDF can hold a 100+ megapixel image; decoding it in full for every
                // resolution tried takes seconds, while a subsampled one is plenty for a QR code.
                renderer.setSubsamplingAllowed(true);
                int pages = Math.min(document.getNumberOfPages(), qrPdfMaxPages);
                for (int page = 0; page < pages; page++) {
                    for (int dpi : qrPdfDpis) {
                        String decoded = decodeFiscalQr(renderer.renderImageWithDPI(page, dpi, ImageType.GRAY));
                        if (decoded != null) {
                            return decoded;
                        }
                    }
                }
            }
            return null;
        }

        BufferedImage image = ImageIO.read(new ByteArrayInputStream(data));
        if (image == null) {
            return null;
        }
        String decoded = decodeFiscalQr(image);
        if (decoded != null) {
            return decoded;
        }
        // A photo taken at an angle or in uneven light often reads once the receipt is straightened and evened out (#113).
        return decodeFiscalQr(photoNormalizer.normalize(image, ExifOrientation.read(data)).image());
    }

    /**
     * The text of the AT fiscal QR code in the image, or null. Other QR codes (promotions, links) are skipped.
     * <p>
     * Receipts are mostly scanned as 1-bit images, whose speckle hides the QR code's finder patterns from the
     * decoder; a light blur smooths it away. So the image is tried as it is, then smoothed (#109).
     */
    String decodeFiscalQr(BufferedImage image) {
        if (image == null) {
            return null;
        }
        String decoded = decodeFiscalQrOnce(image);
        return decoded != null ? decoded : decodeFiscalQrOnce(smoothed(image));
    }

    private String decodeFiscalQrOnce(BufferedImage image) {
        BinaryBitmap bitmap = new BinaryBitmap(new HybridBinarizer(new BufferedImageLuminanceSource(image)));
        Map<DecodeHintType, Object> hints = new EnumMap<>(DecodeHintType.class);
        hints.put(DecodeHintType.TRY_HARDER, Boolean.TRUE);
        hints.put(DecodeHintType.POSSIBLE_FORMATS, List.of(BarcodeFormat.QR_CODE));
        try {
            for (Result result : new QRCodeMultiReader().decodeMultiple(bitmap, hints)) {
                String text = result.getText();
                if (text != null && FISCAL_QR_PATTERN.matcher(text.trim()).find()) {
                    return text.trim();
                }
            }
        } catch (ReaderException exception) {
            return null;
        }
        return null;
    }

    /* The image in grey, each pixel averaged with its 8 neighbours. */
    private static BufferedImage smoothed(BufferedImage image) {
        BufferedImage gray = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_BYTE_GRAY);
        Graphics2D graphics = gray.createGraphics();
        graphics.drawImage(image, 0, 0, null);
        graphics.dispose();
        float[] average = new float[9];
        Arrays.fill(average, 1f / 9);
        return new ConvolveOp(new Kernel(3, 3, average), ConvolveOp.EDGE_NO_OP, null).filter(gray, null);
    }

    private BigDecimal firstMoney(Map<String, String> fields, String... keys) {
        for (String key : keys) {
            BigDecimal parsed = parseMoney(fields.get(key));
            if (parsed != null) {
                return parsed;
            }
        }
        return null;
    }

    private BigDecimal parseMoney(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        Matcher matcher = MONEY_PATTERN.matcher(value.replace(" ", ""));
        if (!matcher.find()) {
            return null;
        }
        try {
            return new BigDecimal(matcher.group().replace(',', '.'));
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    private String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value.trim();
            }
        }
        return null;
    }

    private String nullToBlank(String value) {
        return value == null ? "" : value;
    }
}
