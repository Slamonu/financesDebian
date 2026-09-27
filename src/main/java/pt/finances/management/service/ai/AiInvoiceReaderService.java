package pt.finances.management.service.ai;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import pt.finances.management.dto.AiInvoiceLineItemDTO;
import pt.finances.management.dto.AiInvoiceReaderResponseDTO;
import pt.finances.management.exception.InvoiceReaderException;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

@Service
public class AiInvoiceReaderService {

    private static final List<String> SUPPORTED_TYPES = List.of(
            "application/pdf",
            "image/jpeg",
            "image/png",
            "image/webp"
    );

    private final InvoiceAnalyzer invoiceAnalyzer;
    private final long maxFileSizeBytes;

    public AiInvoiceReaderService(InvoiceAnalyzer invoiceAnalyzer,
                                  @Value("${ai.invoice.max-file-size-bytes:${ai.invoice.max-image-size-bytes:10485760}}")
                                  long maxFileSizeBytes) {
        this.invoiceAnalyzer = invoiceAnalyzer;
        this.maxFileSizeBytes = maxFileSizeBytes;
    }

    public AiInvoiceReaderResponseDTO analyze(MultipartFile file) {
        InvoiceFilePayload payload = readAndValidateFile(file);
        AiInvoiceReaderResponseDTO result = invoiceAnalyzer.analyze(payload);
        return new AiInvoiceReaderResponseDTO(normalizeItems(result.items()));
    }

    private InvoiceFilePayload readAndValidateFile(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new InvoiceReaderException(HttpStatus.BAD_REQUEST, "Choose an invoice file to analyze");
        }
        if (file.getSize() > maxFileSizeBytes) {
            throw new InvoiceReaderException(HttpStatus.PAYLOAD_TOO_LARGE, "Invoice file must be 10 MB or smaller");
        }

        byte[] data;
        try {
            data = file.getBytes();
        } catch (IOException exception) {
            throw new InvoiceReaderException(HttpStatus.BAD_REQUEST, "Could not read the uploaded file", exception);
        }

        String detectedContentType = detectContentType(data);
        if (!SUPPORTED_TYPES.contains(detectedContentType)) {
            throw new InvoiceReaderException(HttpStatus.BAD_REQUEST, "Only PDF, JPEG, PNG, and WebP invoice files are supported");
        }

        return new InvoiceFilePayload(normalizeFilename(file.getOriginalFilename(), detectedContentType), detectedContentType, data);
    }

    private String detectContentType(byte[] data) {
        if (data == null || data.length < 12) {
            return "";
        }
        if (data[0] == 0x25
                && data[1] == 0x50
                && data[2] == 0x44
                && data[3] == 0x46
                && data[4] == 0x2d) {
            return "application/pdf";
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

    private String normalizeFilename(String filename, String contentType) {
        if (filename == null || filename.isBlank()) {
            return "invoice" + extensionFor(contentType);
        }
        return filename.replaceAll("[\\\\/]+", "_").trim();
    }

    private String extensionFor(String contentType) {
        return switch (contentType) {
            case "application/pdf" -> ".pdf";
            case "image/jpeg" -> ".jpg";
            case "image/png" -> ".png";
            case "image/webp" -> ".webp";
            default -> "";
        };
    }
}
