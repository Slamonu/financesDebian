package pt.finances.management.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import pt.finances.management.dto.CreateExpenseRequestDTO;
import pt.finances.management.dto.ExpenseResponseDTO;
import pt.finances.management.dto.InvoiceAttachmentDTO;
import pt.finances.management.entity.Expense;
import pt.finances.management.entity.ExpenseInvoiceAttachment;
import pt.finances.management.entity.FinanceCategory;
import pt.finances.management.entity.User;
import pt.finances.management.enums.CategoryType;
import pt.finances.management.exception.ResourceNotFoundException;
import pt.finances.management.mapper.ExpenseMapper;
import pt.finances.management.repository.ExpenseInvoiceAttachmentRepository;
import pt.finances.management.repository.ExpenseRepository;

import java.io.IOException;
import java.util.List;
import java.time.Instant;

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

    public ExpenseService(CurrentUserService currentUserService,
                          ExpenseRepository expenseRepository,
                          ExpenseInvoiceAttachmentRepository attachmentRepository,
                          ExpenseMapper expenseMapper,
                          CategoryService categoryService) {
        this.currentUserService = currentUserService;
        this.expenseRepository = expenseRepository;
        this.attachmentRepository = attachmentRepository;
        this.expenseMapper = expenseMapper;
        this.categoryService = categoryService;
    }

    @Transactional(readOnly = true)
    public List<ExpenseResponseDTO> getCurrentUserExpenses() {
        User user = currentUserService.getCurrentUser();
        return expenseMapper.toResponseDTOs(expenseRepository.findAllByUserIdOrderByDateDescIdDesc(user.getId()));
    }

    @Transactional
    public ExpenseResponseDTO createExpenseForCurrentUser(CreateExpenseRequestDTO request) {
        User user = currentUserService.getCurrentUser();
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
        return expenseMapper.toResponseDTO(expenseRepository.save(expense));
    }

    @Transactional(readOnly = true)
    public ExpenseResponseDTO getCurrentUserExpenseById(Long expenseId) {
        User user = currentUserService.getCurrentUser();
        return expenseRepository.findByIdAndUserId(expenseId, user.getId())
                .map(expenseMapper::toResponseDTO)
                .orElseThrow(() -> new ResourceNotFoundException("Expense not found"));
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

        return expenseMapper.toResponseDTO(expense);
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
            return expenseMapper.toResponseDTO(expense);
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
