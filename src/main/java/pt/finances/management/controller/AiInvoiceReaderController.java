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
import pt.finances.management.dto.AiInvoiceReaderResponseDTO;
import pt.finances.management.dto.ErrorResponseDTO;
import pt.finances.management.exception.InvoiceReaderException;
import pt.finances.management.service.ai.AiInvoiceReaderService;

import java.time.Instant;

@RestController
@RequestMapping("/api/ai/invoice-reader")
public class AiInvoiceReaderController {

    private final AiInvoiceReaderService invoiceReaderService;

    public AiInvoiceReaderController(AiInvoiceReaderService invoiceReaderService) {
        this.invoiceReaderService = invoiceReaderService;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public AiInvoiceReaderResponseDTO analyzeInvoice(@RequestPart(value = "file", required = false) MultipartFile file,
                                                     @RequestPart(value = "image", required = false) MultipartFile legacyImage) {
        return invoiceReaderService.analyze(file == null ? legacyImage : file);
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
