package pt.finances.management.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import pt.finances.management.dto.CreateExpenseRequestDTO;
import pt.finances.management.dto.ExpenseInvoiceDTO;
import pt.finances.management.dto.ExpenseResponseDTO;
import pt.finances.management.dto.InvoiceAttachmentDTO;
import pt.finances.management.entity.Expense;
import pt.finances.management.entity.ExpenseInvoiceAttachment;
import pt.finances.management.entity.FinanceCategory;
import pt.finances.management.entity.InvoiceProductDocument;
import pt.finances.management.entity.User;
import pt.finances.management.enums.CategoryType;
import pt.finances.management.exception.ConflictException;
import pt.finances.management.exception.ResourceNotFoundException;
import pt.finances.management.mapper.ExpenseMapper;
import pt.finances.management.repository.ExpenseInvoiceAttachmentRepository;
import pt.finances.management.repository.ExpenseRepository;
import pt.finances.management.repository.InvoiceProductDocumentRepository;

import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class ExpenseService {

    private static final long MAX_INVOICE_ATTACHMENT_BYTES = 20 * 1024 * 1024;
    private static final List<String> SUPPORTED_INVOICE_ATTACHMENT_TYPES = List.of(
            "application/pdf",
            "image/jpeg",
            "image/png",
            "image/webp"
    );

    private final CurrentUserService currentUserService;
    private final ExpenseRepository expenseRepository;
    private final ExpenseInvoiceAttachmentRepository attachmentRepository;
    private final ExpenseMapper expenseMapper;
    private final CategoryService categoryService;
    private final InvoiceProductDocumentRepository documentRepository;
    private final PurchaseInvoiceDetails purchaseInvoiceDetails;

    public ExpenseService(CurrentUserService currentUserService,
                          ExpenseRepository expenseRepository,
                          ExpenseInvoiceAttachmentRepository attachmentRepository,
                          ExpenseMapper expenseMapper,
                          CategoryService categoryService,
                          InvoiceProductDocumentRepository documentRepository,
                          PurchaseInvoiceDetails purchaseInvoiceDetails) {
        this.currentUserService = currentUserService;
        this.expenseRepository = expenseRepository;
        this.attachmentRepository = attachmentRepository;
        this.expenseMapper = expenseMapper;
        this.categoryService = categoryService;
        this.documentRepository = documentRepository;
        this.purchaseInvoiceDetails = purchaseInvoiceDetails;
    }

    @Transactional(readOnly = true)
    public List<ExpenseResponseDTO> getCurrentUserExpenses() {
        User user = currentUserService.getCurrentUser();
        List<Expense> expenses = expenseRepository.findAllByUserIdOrderByDateDescIdDesc(user.getId());
        // A method reference to a Lombok getter (Expense::getInvoiceProductDocument) fails to compile here, so use our helper.
        Set<Long> documentIds = expenses.stream()
                .map(ExpenseService::linkedDocumentId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, ExpenseInvoiceDTO> invoices = purchaseInvoiceDetails.load(user.getId(), documentIds);
        return expenses.stream()
                .map(expense -> {
                    Long documentId = linkedDocumentId(expense);
                    return expenseMapper.toResponseDTO(expense, documentId == null ? null : invoices.get(documentId));
                })
                .toList();
    }

    @Transactional
    public ExpenseResponseDTO createExpenseForCurrentUser(CreateExpenseRequestDTO request) {
        User user = currentUserService.getCurrentUser();
        Long documentId = request.getInvoiceProductDocumentId();
        ExpenseInvoiceDTO invoice = documentId == null ? null : requireUnlinkedInvoice(user, documentId);
        if (invoice != null) {
            request.setAmount(invoice.total());
        }
        FinanceCategory category = categoryService.resolveCategoryForTransaction(
                user,
                CategoryType.EXPENSE,
                request.getCategoryId(),
                request.getCategory()
        );
        request.setCategory(category.getName());
        request.setDescription(normalizeDescription(request.getDescription()));
        request.setInvoiceReviewMetadata(normalizeReviewMetadata(request.getInvoiceReviewMetadata()));
        Expense expense = expenseMapper.toEntity(request, user);
        expense.setFinanceCategory(category);
        if (invoice != null) {
            expense.setInvoiceProductDocument(documentRepository.getReferenceById(documentId));
        }
        return expenseMapper.toResponseDTO(expenseRepository.save(expense), invoice);
    }

    @Transactional(readOnly = true)
    public ExpenseResponseDTO getCurrentUserExpenseById(Long expenseId) {
        User user = currentUserService.getCurrentUser();
        Expense expense = expenseRepository.findByIdAndUserId(expenseId, user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Expense not found"));
        return expenseMapper.toResponseDTO(expense, linkedInvoice(user, expense));
    }

    @Transactional
    public ExpenseResponseDTO updateExpenseForCurrentUser(Long expenseId, CreateExpenseRequestDTO request) {
        User user = currentUserService.getCurrentUser();
        Expense expense = expenseRepository.findByIdAndUserId(expenseId, user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Expense not found"));
        FinanceCategory category = categoryService.resolveCategoryForTransaction(
                user,
                CategoryType.EXPENSE,
                request.getCategoryId(),
                request.getCategory()
        );

        expense.setAmount(request.getAmount());
        expense.setDate(request.getDate());
        expense.setCategory(category.getName());
        expense.setDescription(normalizeDescription(request.getDescription()));
        expense.setInvoiceReviewMetadata(normalizeReviewMetadata(request.getInvoiceReviewMetadata()));
        expense.setFinanceCategory(category);

        ExpenseInvoiceDTO invoice = linkedInvoice(user, expense);
        if (invoice != null) {
            // The amount of an expense created from a purchase invoice always equals the invoice total.
            expense.setAmount(invoice.total());
        }
        return expenseMapper.toResponseDTO(expense, invoice);
    }

    @Transactional
    public void deleteExpenseForCurrentUser(Long expenseId) {
        User user = currentUserService.getCurrentUser();
        Expense expense = expenseRepository.findByIdAndUserId(expenseId, user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Expense not found"));
        expenseRepository.delete(expense);
    }

    @Transactional
    public ExpenseResponseDTO saveInvoiceAttachmentForCurrentUser(Long expenseId, MultipartFile file) {
        validateInvoiceAttachment(file);
        User user = currentUserService.getCurrentUser();
        Expense expense = expenseRepository.findByIdAndUserId(expenseId, user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Expense not found"));
        ExpenseInvoiceAttachment attachment = attachmentRepository.findByExpenseIdAndExpenseUserId(expenseId, user.getId())
                .orElseGet(() -> ExpenseInvoiceAttachment.builder()
                        .expense(expense)
                        .build());
        try {
            attachment.setOriginalFilename(normalizeAttachmentFilename(file.getOriginalFilename()));
            attachment.setContentType(file.getContentType());
            attachment.setSizeBytes(file.getSize());
            attachment.setUploadedAt(Instant.now());
            attachment.setData(file.getBytes());
            ExpenseInvoiceAttachment savedAttachment = attachmentRepository.save(attachment);
            expense.setInvoiceAttachment(savedAttachment);
            return expenseMapper.toResponseDTO(expense, linkedInvoice(user, expense));
        } catch (IOException exception) {
            throw new IllegalStateException("Could not store invoice attachment", exception);
        }
    }

    @Transactional(readOnly = true)
    public InvoiceAttachmentDTO getInvoiceAttachmentForCurrentUser(Long expenseId) {
        User user = currentUserService.getCurrentUser();
        ExpenseInvoiceAttachment attachment = attachmentRepository.findByExpenseIdAndExpenseUserId(expenseId, user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Invoice attachment not found"));
        return new InvoiceAttachmentDTO(
                attachment.getOriginalFilename(),
                attachment.getContentType(),
                attachment.getSizeBytes(),
                attachment.getData()
        );
    }

    /**
     * The user's purchase invoice with the given id, which must not back another expense yet.
     */
    private ExpenseInvoiceDTO requireUnlinkedInvoice(User user, Long documentId) {
        ExpenseInvoiceDTO invoice = purchaseInvoiceDetails.load(user.getId(), List.of(documentId)).get(documentId);
        if (invoice == null) {
            throw new ResourceNotFoundException("Purchase invoice not found");
        }
        if (expenseRepository.existsByInvoiceProductDocumentId(documentId)) {
            throw new ConflictException("This purchase invoice already has an expense");
        }
        return invoice;
    }

    /** The purchase invoice the expense was created from, or null for a plain expense. */
    private ExpenseInvoiceDTO linkedInvoice(User user, Expense expense) {
        Long documentId = linkedDocumentId(expense);
        if (documentId == null) {
            return null;
        }
        return purchaseInvoiceDetails.load(user.getId(), List.of(documentId)).get(documentId);
    }

    private static Long linkedDocumentId(Expense expense) {
        InvoiceProductDocument document = expense.getInvoiceProductDocument();
        return document == null ? null : document.getId();
    }

    private String normalizeDescription(String description) {
        if (description == null) {
            return null;
        }
        String normalizedDescription = description.trim();
        return normalizedDescription.isBlank() ? null : normalizedDescription;
    }

    private String normalizeReviewMetadata(String invoiceReviewMetadata) {
        if (invoiceReviewMetadata == null) {
            return null;
        }
        String normalized = invoiceReviewMetadata.trim();
        return normalized.isBlank() ? null : normalized;
    }

    private void validateInvoiceAttachment(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Choose an invoice file to attach");
        }
        if (file.getSize() > MAX_INVOICE_ATTACHMENT_BYTES) {
            throw new IllegalArgumentException("Invoice attachment must be 20 MB or smaller");
        }
        if (!SUPPORTED_INVOICE_ATTACHMENT_TYPES.contains(file.getContentType())) {
            throw new IllegalArgumentException("Only PDF, JPEG, PNG, and WebP invoice attachments are supported");
        }
    }

    private String normalizeAttachmentFilename(String filename) {
        if (filename == null || filename.isBlank()) {
            return "invoice";
        }
        return filename.replaceAll("[\\\\/]+", "_").trim();
    }
}
