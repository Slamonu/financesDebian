package pt.finances.management.controller;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import pt.finances.management.dto.ErrorResponseDTO;
import pt.finances.management.dto.InvoiceImportDraftDTO;
import pt.finances.management.invoice.model.InvoiceExtractionResult;
import pt.finances.management.invoice.processing.InvoiceProcessingResult;
import pt.finances.management.invoice.processing.InvoiceProcessingService;
import pt.finances.management.service.InvoiceImportDraftService;
import pt.finances.management.service.InvoiceProductListingService;

import java.time.Instant;

@RestController
@RequestMapping("/api/invoices")
public class InvoiceController {

    private final InvoiceProductListingService invoiceProductListingService;
    private final InvoiceImportDraftService invoiceImportDraftService;
    private final InvoiceProcessingService invoiceProcessingService;

    public InvoiceController(InvoiceProductListingService invoiceProductListingService,
                             InvoiceImportDraftService invoiceImportDraftService,
                             InvoiceProcessingService invoiceProcessingService) {
        this.invoiceProductListingService = invoiceProductListingService;
        this.invoiceImportDraftService = invoiceImportDraftService;
        this.invoiceProcessingService = invoiceProcessingService;
    }

    @PostMapping(value = "/product-listing", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public InvoiceExtractionResult extractProductListing(@RequestPart("image") MultipartFile image) {
        return invoiceProductListingService.extractProductListing(image);
    }

    @PostMapping(value = "/import-draft", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public InvoiceImportDraftDTO createImportDraft(@RequestPart("file") MultipartFile file) {
        return invoiceImportDraftService.createDraft(file);
    }

    @PostMapping(value = "/process", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public InvoiceProcessingResult processInvoice(@RequestPart("file") MultipartFile file) {
        return invoiceProcessingService.process(file);
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<ErrorResponseDTO> handleInvoiceInterpretationError(IllegalStateException ex,
                                                                             HttpServletRequest request) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(new ErrorResponseDTO(
                        Instant.now(),
                        HttpStatus.SERVICE_UNAVAILABLE.value(),
                        HttpStatus.SERVICE_UNAVAILABLE.getReasonPhrase(),
                        ex.getMessage(),
                        request.getRequestURI()
                ));
    }
}
