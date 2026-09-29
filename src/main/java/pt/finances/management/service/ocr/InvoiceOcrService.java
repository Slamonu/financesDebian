package pt.finances.management.service.ocr;

import org.springframework.web.multipart.MultipartFile;
import pt.finances.management.dto.InvoiceOcrResponseDTO;

public interface InvoiceOcrService {

    InvoiceOcrResponseDTO extractText(MultipartFile file);
}
