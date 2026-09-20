package pt.finances.management.controller;

import jakarta.validation.Valid;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import pt.finances.management.dto.CreateExpenseRequestDTO;
import pt.finances.management.dto.ExpenseResponseDTO;
import pt.finances.management.dto.InvoiceAttachmentDTO;
import pt.finances.management.service.ExpenseService;

import java.util.List;

@RestController
@RequestMapping("/api/expenses")
public class ExpenseController {

    private final ExpenseService expenseService;

    public ExpenseController(ExpenseService expenseService) {
        this.expenseService = expenseService;
    }

    @GetMapping
    public List<ExpenseResponseDTO> getExpenses() {
        return expenseService.getCurrentUserExpenses();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ExpenseResponseDTO createExpense(@Valid @RequestBody CreateExpenseRequestDTO request) {
        return expenseService.createExpenseForCurrentUser(request);
    }

    @GetMapping("/{expenseId}")
    public ExpenseResponseDTO getExpense(@PathVariable Long expenseId) {
        return expenseService.getCurrentUserExpenseById(expenseId);
    }

    @PutMapping("/{expenseId}")
    public ExpenseResponseDTO updateExpense(@PathVariable Long expenseId,
                                            @Valid @RequestBody CreateExpenseRequestDTO request) {
        return expenseService.updateExpenseForCurrentUser(expenseId, request);
    }

    @PostMapping(value = "/{expenseId}/invoice-attachment", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ExpenseResponseDTO uploadInvoiceAttachment(@PathVariable Long expenseId,
                                                      @RequestPart("file") MultipartFile file) {
        return expenseService.saveInvoiceAttachmentForCurrentUser(expenseId, file);
    }

    @GetMapping("/{expenseId}/invoice-attachment")
    public ResponseEntity<byte[]> getInvoiceAttachment(@PathVariable Long expenseId) {
        InvoiceAttachmentDTO attachment = expenseService.getInvoiceAttachmentForCurrentUser(expenseId);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(attachment.contentType()))
                .contentLength(attachment.sizeBytes())
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline()
                        .filename(attachment.filename())
                        .build()
                        .toString())
                .body(attachment.data());
    }

    @DeleteMapping("/{expenseId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteExpense(@PathVariable Long expenseId) {
        expenseService.deleteExpenseForCurrentUser(expenseId);
    }
}
