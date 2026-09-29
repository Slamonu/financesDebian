package pt.finances.management.invoice.processing;

import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.MultiFormatReader;
import com.google.zxing.NotFoundException;
import com.google.zxing.Result;
import com.google.zxing.client.j2se.BufferedImageLuminanceSource;
import com.google.zxing.common.HybridBinarizer;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.ArrayList;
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

    private final int qrPdfMaxPages;
    private final int qrPdfDpi;

    public FiscalDataExtractionService(@Value("${invoice.processing.qr.pdf-max-pages:${invoice.ocr.pdf-max-pages:3}}") int qrPdfMaxPages,
                                       @Value("${invoice.processing.qr.pdf-dpi:220}") int qrPdfDpi) {
        this.qrPdfMaxPages = Math.max(1, qrPdfMaxPages);
        this.qrPdfDpi = Math.max(120, qrPdfDpi);
    }

    public FiscalExtractionResult extract(MultipartFile file, String text) {
        List<String> warnings = new ArrayList<>();
        String qrText = null;
        try {
            qrText = decodeQr(file);
        } catch (IOException exception) {
            warnings.add("QR decoding skipped: " + exception.getMessage());
        }

        Map<String, String> fields = parsePortugueseFiscalQr(qrText);
        String combinedText = String.join("\n", nullToBlank(qrText), nullToBlank(text));
        String atcud = firstNonBlank(fields.get("H"), fields.get("ATCUD"), extractAtcud(combinedText));

        BigDecimal total = firstMoney(fields, "O", "Q", "R", "Total");
        BigDecimal vatTotal = firstMoney(fields, "N", "IVA", "VatTotal");

        return new FiscalExtractionResult(
                qrText,
                qrText == null || qrText.isBlank() ? "NOT_FOUND" : "DECODED",
                firstNonBlank(fields.get("A"), fields.get("NIF_EMITENTE")),
                firstNonBlank(fields.get("B"), fields.get("NIF_ADQUIRENTE")),
                firstNonBlank(fields.get("G"), fields.get("DOC")),
                firstNonBlank(fields.get("F"), fields.get("DATE")),
                atcud,
                total,
                vatTotal,
                fields,
                warnings
        );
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
        String name = file.getOriginalFilename();
        String contentType = file.getContentType();
        byte[] data = file.getBytes();
        if (isPdf(name, contentType)) {
            try (PDDocument document = Loader.loadPDF(data)) {
                PDFRenderer renderer = new PDFRenderer(document);
                int pages = Math.min(document.getNumberOfPages(), qrPdfMaxPages);
                for (int page = 0; page < pages; page++) {
                    String decoded = decodeQr(renderer.renderImageWithDPI(page, qrPdfDpi, ImageType.RGB));
                    if (decoded != null) {
                        return decoded;
                    }
                }
            }
            return null;
        }

        BufferedImage image = ImageIO.read(new ByteArrayInputStream(data));
        return image == null ? null : decodeQr(image);
    }

    private String decodeQr(BufferedImage image) {
        if (image == null) {
            return null;
        }
        try {
            BinaryBitmap bitmap = new BinaryBitmap(new HybridBinarizer(new BufferedImageLuminanceSource(image)));
            Map<DecodeHintType, Object> hints = new EnumMap<>(DecodeHintType.class);
            hints.put(DecodeHintType.TRY_HARDER, Boolean.TRUE);
            Result result = new MultiFormatReader().decode(bitmap, hints);
            return result == null ? null : result.getText();
        } catch (NotFoundException exception) {
            return null;
        }
    }

    private boolean isPdf(String name, String contentType) {
        return "application/pdf".equalsIgnoreCase(contentType)
                || (name != null && name.toLowerCase(Locale.ROOT).endsWith(".pdf"));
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
