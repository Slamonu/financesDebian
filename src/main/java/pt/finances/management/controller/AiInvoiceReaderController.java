package pt.finances.management.controller;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import pt.finances.management.dto.ErrorResponseDTO;
import pt.finances.management.dto.InvoiceOcrResponseDTO;
import pt.finances.management.exception.InvoiceReaderException;
import pt.finances.management.service.ocr.InvoiceOcrService;

import java.time.Instant;

@RestController
@RequestMapping("/api/ai/invoice-reader")
public class AiInvoiceReaderController {

    private final InvoiceOcrService invoiceOcrService;

    public AiInvoiceReaderController(InvoiceOcrService invoiceOcrService) {
        this.invoiceOcrService = invoiceOcrService;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public InvoiceOcrResponseDTO extractInvoiceText(@RequestPart(value = "file", required = false) MultipartFile file) {
        return invoiceOcrService.extractText(file);
    }

    @ExceptionHandler(InvoiceReaderException.class)
    public ResponseEntity<ErrorResponseDTO> handleInvoiceReaderException(InvoiceReaderException exception,
                                                                         HttpServletRequest request) {
        return ResponseEntity.status(exception.getStatus())
                .body(new ErrorResponseDTO(
                        Instant.now(),
                        exception.getStatus().value(),
                        exception.getStatus().getReasonPhrase(),
                        exception.getMessage(),
                        request.getRequestURI()
                ));
    }
}
