package pt.finances.management.service.ai;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import pt.finances.management.dto.AiInvoiceLineItemDTO;
import pt.finances.management.dto.AiInvoiceReaderResponseDTO;
import pt.finances.management.exception.InvoiceReaderException;

import javax.imageio.ImageIO;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

@Service
public class AiInvoiceReaderService {

    private static final List<String> SUPPORTED_TYPES = List.of("image/jpeg", "image/png", "image/webp");

    private final InvoiceAnalyzer invoiceAnalyzer;
    private final long maxImageSizeBytes;

    public AiInvoiceReaderService(InvoiceAnalyzer invoiceAnalyzer,
                                  @Value("${ai.invoice.max-image-size-bytes:10485760}") long maxImageSizeBytes) {
        this.invoiceAnalyzer = invoiceAnalyzer;
        this.maxImageSizeBytes = maxImageSizeBytes;
    }

    public AiInvoiceReaderResponseDTO analyze(MultipartFile image) {
        InvoiceImagePayload payload = readAndValidateImage(image);
        AiInvoiceReaderResponseDTO result = invoiceAnalyzer.analyze(payload);
        return new AiInvoiceReaderResponseDTO(normalizeItems(result.items()));
    }

    private InvoiceImagePayload readAndValidateImage(MultipartFile image) {
        if (image == null || image.isEmpty()) {
            throw new InvoiceReaderException(HttpStatus.BAD_REQUEST, "Choose an invoice image to analyze");
        }
        if (image.getSize() > maxImageSizeBytes) {
            throw new InvoiceReaderException(HttpStatus.PAYLOAD_TOO_LARGE, "Invoice image must be 10 MB or smaller");
        }

        byte[] data;
        try {
            data = image.getBytes();
        } catch (IOException exception) {
            throw new InvoiceReaderException(HttpStatus.BAD_REQUEST, "Could not read the uploaded image", exception);
        }

        String detectedContentType = detectContentType(data);
        if (!SUPPORTED_TYPES.contains(detectedContentType)) {
            throw new InvoiceReaderException(HttpStatus.BAD_REQUEST, "Only JPEG, PNG, and WebP invoice images are supported");
        }
        validateImageData(data, detectedContentType);

        return new InvoiceImagePayload(normalizeFilename(image.getOriginalFilename()), detectedContentType, data);
    }

    private String detectContentType(byte[] data) {
        if (data == null || data.length < 12) {
            return "";
        }
        if ((data[0] & 0xff) == 0xff && (data[1] & 0xff) == 0xd8 && (data[2] & 0xff) == 0xff) {
            return "image/jpeg";
        }
        if ((data[0] & 0xff) == 0x89
                && data[1] == 0x50
                && data[2] == 0x4e
                && data[3] == 0x47
                && data[4] == 0x0d
                && data[5] == 0x0a
                && data[6] == 0x1a
                && data[7] == 0x0a) {
            return "image/png";
        }
        if (data[0] == 0x52
                && data[1] == 0x49
                && data[2] == 0x46
                && data[3] == 0x46
                && data[8] == 0x57
                && data[9] == 0x45
                && data[10] == 0x42
                && data[11] == 0x50) {
            return "image/webp";
        }
        return "";
    }

    private void validateImageData(byte[] data, String contentType) {
        if ("image/webp".equals(contentType)) {
            return;
        }
        try {
            if (ImageIO.read(new ByteArrayInputStream(data)) == null) {
                throw new InvoiceReaderException(HttpStatus.BAD_REQUEST, "The uploaded image appears to be invalid or corrupt");
            }
        } catch (IOException exception) {
            throw new InvoiceReaderException(HttpStatus.BAD_REQUEST, "The uploaded image appears to be invalid or corrupt", exception);
        }
    }

    private List<AiInvoiceLineItemDTO> normalizeItems(List<AiInvoiceLineItemDTO> items) {
        return items.stream()
                .map(this::normalizeItem)
                .toList();
    }

    private AiInvoiceLineItemDTO normalizeItem(AiInvoiceLineItemDTO item) {
        if (item == null) {
            return null;
        }
        BigDecimal calculatedLineTotal = calculateLineTotal(item);
        return new AiInvoiceLineItemDTO(
                normalizeOptionalText(item.description()),
                normalizeAmount(item.quantity(), 4),
                normalizeAmount(item.unitPrice(), 4),
                item.lineTotal() == null ? calculatedLineTotal : normalizeAmount(item.lineTotal(), 2),
                normalizeAmount(item.vatRate(), 2),
                normalizeAmount(item.discount(), 2),
                normalizeOptionalText(item.productCode()),
                clampConfidence(item.confidence())
        );
    }

    private BigDecimal calculateLineTotal(AiInvoiceLineItemDTO item) {
        if (item.quantity() == null || item.unitPrice() == null) {
            return null;
        }
        return item.quantity().multiply(item.unitPrice()).setScale(2, RoundingMode.HALF_UP);
    }

    private BigDecimal normalizeAmount(BigDecimal value, int scale) {
        if (value == null) {
            return null;
        }
        return value.setScale(scale, RoundingMode.HALF_UP).stripTrailingZeros();
    }

    private BigDecimal clampConfidence(BigDecimal value) {
        if (value == null) {
            return BigDecimal.ZERO;
        }
        if (value.compareTo(BigDecimal.ZERO) < 0) {
            return BigDecimal.ZERO;
        }
        if (value.compareTo(BigDecimal.ONE) > 0) {
            return BigDecimal.ONE;
        }
        return normalizeAmount(value, 4);
    }

    private String normalizeOptionalText(String value) {
        if (value == null) {
            return null;
        }
        String normalized = value.trim();
        return normalized.isBlank() ? null : normalized;
    }

    private String normalizeFilename(String filename) {
        if (filename == null || filename.isBlank()) {
            return "invoice-image";
        }
        return filename.replaceAll("[\\\\/]+", "_").trim();
    }
}
