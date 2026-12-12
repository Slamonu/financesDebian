package pt.finances.management.controller;

import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import pt.finances.management.dto.InvoiceProductDocumentFileDTO;
import pt.finances.management.dto.InvoiceProductDocumentResponseDTO;
import pt.finances.management.dto.InvoiceProductLineRequestDTO;
import pt.finances.management.service.InvoiceProductDocumentService;
import pt.finances.management.service.InvoiceThumbnails;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.util.List;

@RestController
@RequestMapping("/api/invoice-products")
public class InvoiceProductDocumentController {

    private static final TypeReference<List<InvoiceProductLineRequestDTO>> PRODUCT_LIST_TYPE = new TypeReference<>() {
    };

    /** A saved invoice's file never changes, so its thumbnail can be kept for a day, by this browser only (#106). */
    private static final CacheControl THUMBNAIL_CACHE = CacheControl.maxAge(Duration.ofDays(1)).cachePrivate();

    private final InvoiceProductDocumentService documentService;
    private final InvoiceThumbnails invoiceThumbnails;
    private final ObjectMapper objectMapper;

    public InvoiceProductDocumentController(InvoiceProductDocumentService documentService,
                                            InvoiceThumbnails invoiceThumbnails,
                                            ObjectMapper objectMapper) {
        this.documentService = documentService;
        this.invoiceThumbnails = invoiceThumbnails;
        this.objectMapper = objectMapper;
    }

    @GetMapping
    public List<InvoiceProductDocumentResponseDTO> getDocuments() {
        return documentService.getCurrentUserDocuments();
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public InvoiceProductDocumentResponseDTO createDocument(@RequestPart("file") MultipartFile file,
                                                            @RequestPart("products") String productsJson,
                                                            @RequestParam(value = "vendorId", required = false) String vendorId,
                                                            @RequestParam(value = "purchaseDate", required = false) String purchaseDate,
                                                            @RequestParam(value = "atcud", required = false) String atcud,
                                                            @RequestParam(value = "invoiceTotal", required = false) String invoiceTotal,
                                                            @RequestParam(value = "acceptTotalMismatch", defaultValue = "false") boolean acceptTotalMismatch,
                                                            @RequestParam(value = "totalMismatchNote", required = false) String totalMismatchNote,
                                                            @RequestParam(value = "vatTotal", required = false) String vatTotal) {
        return documentService.createDocumentForCurrentUser(file, readProducts(productsJson), parseVendorId(vendorId),
                purchaseDate, atcud, invoiceTotal, acceptTotalMismatch, totalMismatchNote, vatTotal);
    }

    @GetMapping("/{documentId}/file")
    public ResponseEntity<byte[]> getDocumentFile(@PathVariable Long documentId) {
        InvoiceProductDocumentFileDTO file = documentService.getDocumentFileForCurrentUser(documentId);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(file.contentType()))
                .contentLength(file.sizeBytes())
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline()
                        .filename(file.filename())
                        .build()
                        .toString())
                .body(file.data());
    }

    /** A small JPEG of the invoice (#106); 204 when none can be made, 404 for another account's document. */
    @GetMapping("/{documentId}/thumbnail")
    public ResponseEntity<byte[]> getDocumentThumbnail(@PathVariable Long documentId) {
        InvoiceProductDocumentFileDTO file = documentService.getDocumentFileForCurrentUser(documentId);
        return invoiceThumbnails.thumbnail(file.data(), file.contentType())
                .map(thumbnail -> ResponseEntity.ok()
                        .contentType(MediaType.IMAGE_JPEG)
                        .cacheControl(THUMBNAIL_CACHE)
                        .body(thumbnail))
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @DeleteMapping("/{documentId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteDocument(@PathVariable Long documentId) {
        documentService.deleteDocumentForCurrentUser(documentId);
    }

    private Long parseVendorId(String vendorId) {
        if (vendorId == null || vendorId.isBlank()) {
            return null;
        }
        try {
            return Long.valueOf(vendorId.trim());
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("Vendor is required");
        }
    }

    private List<InvoiceProductLineRequestDTO> readProducts(String productsJson) {
        try {
            return objectMapper.readValue(productsJson, PRODUCT_LIST_TYPE);
        } catch (Exception exception) {
            throw new IllegalArgumentException("Products must be a valid JSON array");
        }
    }
}
