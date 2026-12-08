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
import pt.finances.management.enums.ChangeEntityType;
import pt.finances.management.exception.ConflictException;
import pt.finances.management.exception.PossibleDuplicateExpenseException;
import pt.finances.management.exception.ResourceNotFoundException;
import pt.finances.management.mapper.ExpenseMapper;
import pt.finances.management.repository.ExpenseInvoiceAttachmentRepository;
import pt.finances.management.repository.ExpenseRepository;
import pt.finances.management.repository.InvoiceProductDocumentRepository;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class ExpenseService {

    private static final int MAX_REVIEW_RECORD_BYTES = 16 * 1024;
    private static final ObjectMapper REVIEW_RECORD_READER = JsonMapper.builder().build();
    private static final long MAX_INVOICE_ATTACHMENT_BYTES = 20 * 1024 * 1024;

    private final CurrentUserService currentUserService;
    private final ExpenseRepository expenseRepository;
    private final ExpenseInvoiceAttachmentRepository attachmentRepository;
    private final ExpenseMapper expenseMapper;
    private final CategoryService categoryService;
    private final InvoiceProductDocumentRepository documentRepository;
    private final PurchaseInvoiceDetails purchaseInvoiceDetails;
    private final AccountService accountService;
    private final ChangeHistoryService changeHistoryService;

    public ExpenseService(CurrentUserService currentUserService,
                          ExpenseRepository expenseRepository,
                          ExpenseInvoiceAttachmentRepository attachmentRepository,
                          ExpenseMapper expenseMapper,
                          CategoryService categoryService,
                          InvoiceProductDocumentRepository documentRepository,
                          PurchaseInvoiceDetails purchaseInvoiceDetails,
                          AccountService accountService,
                          ChangeHistoryService changeHistoryService) {
        this.currentUserService = currentUserService;
        this.expenseRepository = expenseRepository;
        this.attachmentRepository = attachmentRepository;
        this.expenseMapper = expenseMapper;
        this.categoryService = categoryService;
        this.documentRepository = documentRepository;
        this.purchaseInvoiceDetails = purchaseInvoiceDetails;
        this.accountService = accountService;
        this.changeHistoryService = changeHistoryService;
    }

    @Transactional(readOnly = true)
    public List<ExpenseResponseDTO> getCurrentUserExpenses() {
        User user = currentUserService.getAccountOwner();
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

    /**
     * Creates an expense. A request whose client request id the account already used is a retry: it returns the
     * expense that request created and saves nothing, before any other check (#101, INV-LED-23).
     */
    @Transactional
    public ExpenseResponseDTO createExpenseForCurrentUser(CreateExpenseRequestDTO request) {
        User user = currentUserService.getAccountOwner();
        String clientRequestId = ClientRequestIds.normalize(request.getClientRequestId());
        if (clientRequestId != null) {
            Optional<Expense> created = expenseRepository.findByUserIdAndClientRequestId(user.getId(), clientRequestId);
            if (created.isPresent()) {
                return expenseMapper.toResponseDTO(created.get(), linkedInvoice(user, created.get()));
            }
        }
        Long documentId = request.getInvoiceProductDocumentId();
        if (documentId != null) {
            return createExpenseFromInvoice(user, request, documentId);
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
        return expenseMapper.toResponseDTO(saveNew(user, expense, request));
    }

    /**
     * An expense created from a purchase invoice: its amount is the invoice total (INV-LED-17) and it has no
     * category of its own, because its items carry their catalog products' categories (INV-LED-18).
     */
    private ExpenseResponseDTO createExpenseFromInvoice(User user, CreateExpenseRequestDTO request, Long documentId) {
        ExpenseInvoiceDTO invoice = requireUsableInvoice(user, documentId);
        request.setAmount(invoice.total());
        request.setCategory(null);
        request.setDescription(normalizeDescription(request.getDescription()));
        request.setInvoiceReviewMetadata(normalizeReviewMetadata(request.getInvoiceReviewMetadata()));
        Expense expense = expenseMapper.toEntity(request, user);
        expense.setInvoiceProductDocument(documentRepository.getReferenceById(documentId));
        return expenseMapper.toResponseDTO(saveNew(user, expense, request), invoice);
    }

    /**
     * Saves a new expense for a member of the account (the signed-in user unless the request's {@code personId} names
     * another, INV-LED-20), stamped with who recorded it and when (INV-LED-21), and logs it in the change history.
     * One for the same person, date and amount as an expense already recorded is only saved when the request allows
     * it (INV-LED-22, #100).
     */
    private Expense saveNew(User accountOwner, Expense expense, CreateExpenseRequestDTO request) {
        User signedIn = currentUserService.getCurrentUser();
        Long personId = request.getPersonId();
        expense.setPerson(personId == null ? signedIn : accountService.requireMember(accountOwner, personId));
        if (!Boolean.TRUE.equals(request.getAllowDuplicate()) && expenseRepository.existsByUserIdAndPersonIdAndDateAndAmount(
                accountOwner.getId(), expense.getPerson().getId(), expense.getDate(), expense.getAmount())) {
            throw new PossibleDuplicateExpenseException();
        }
        expense.setClientRequestId(ClientRequestIds.normalize(request.getClientRequestId()));
        expense.setCreatedBy(signedIn);
        expense.setCreatedAt(Instant.now().truncatedTo(ChronoUnit.MILLIS));
        Expense saved = expenseRepository.save(expense);
        changeHistoryService.recordCreated(ChangeEntityType.EXPENSE, saved.getId(),
                ChangeSnapshots.expenseLabel(saved), ChangeSnapshots.expense(saved));
        return saved;
    }

    /** Stamps who changed the expense and when, and logs the change, if anything changed (INV-HIS-2). */
    private void recordUpdate(Expense expense, Map<String, String> before) {
        Map<String, String> after = ChangeSnapshots.expense(expense);
        if (before.equals(after)) {
            return;
        }
        expense.setUpdatedBy(currentUserService.getCurrentUser());
        expense.setUpdatedAt(Instant.now().truncatedTo(ChronoUnit.MILLIS));
        changeHistoryService.recordUpdated(ChangeEntityType.EXPENSE, expense.getId(),
                ChangeSnapshots.expenseLabel(expense), before, after);
    }

    @Transactional(readOnly = true)
    public ExpenseResponseDTO getCurrentUserExpenseById(Long expenseId) {
        User user = currentUserService.getAccountOwner();
        Expense expense = expenseRepository.findByIdAndUserId(expenseId, user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Expense not found"));
        return expenseMapper.toResponseDTO(expense, linkedInvoice(user, expense));
    }

    @Transactional
    public ExpenseResponseDTO updateExpenseForCurrentUser(Long expenseId, CreateExpenseRequestDTO request) {
        User user = currentUserService.getAccountOwner();
        Expense expense = expenseRepository.findByIdAndUserId(expenseId, user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Expense not found"));
        Map<String, String> before = ChangeSnapshots.expense(expense);
        if (request.getPersonId() != null) {
            expense.setPerson(accountService.requireMember(user, request.getPersonId()));
        }

        expense.setDate(request.getDate());
        expense.setDescription(normalizeDescription(request.getDescription()));
        expense.setInvoiceReviewMetadata(normalizeReviewMetadata(request.getInvoiceReviewMetadata()));

        if (linkedDocumentId(expense) != null) {
            // Created from a purchase invoice: the amount stays the invoice total (INV-LED-17) and a submitted
            // category is ignored, because the invoice items carry the categories (INV-LED-18).
            ExpenseInvoiceDTO invoice = linkedInvoice(user, expense);
            if (invoice != null) {
                expense.setAmount(invoice.total());
            }
            recordUpdate(expense, before);
            return expenseMapper.toResponseDTO(expense, invoice);
        }

        FinanceCategory category = categoryService.resolveCategoryForTransaction(
                user,
                CategoryType.EXPENSE,
                request.getCategoryId(),
                request.getCategory()
        );
        expense.setAmount(request.getAmount());
        expense.setCategory(category.getName());
        expense.setFinanceCategory(category);
        recordUpdate(expense, before);
        return expenseMapper.toResponseDTO(expense);
    }

    @Transactional
    public void deleteExpenseForCurrentUser(Long expenseId) {
        User user = currentUserService.getAccountOwner();
        Expense expense = expenseRepository.findByIdAndUserId(expenseId, user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Expense not found"));
        Map<String, String> before = ChangeSnapshots.expense(expense);
        String label = ChangeSnapshots.expenseLabel(expense);
        expenseRepository.delete(expense);
        changeHistoryService.recordDeleted(ChangeEntityType.EXPENSE, expense.getId(), label, before);
    }

    @Transactional
    public ExpenseResponseDTO saveInvoiceAttachmentForCurrentUser(Long expenseId, MultipartFile file) {
        String detectedContentType = validateInvoiceAttachment(file);
        User user = currentUserService.getAccountOwner();
        Expense expense = expenseRepository.findByIdAndUserId(expenseId, user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Expense not found"));
        Map<String, String> before = ChangeSnapshots.expense(expense);
        ExpenseInvoiceAttachment attachment = attachmentRepository.findByExpenseIdAndExpenseUserId(expenseId, user.getId())
                .orElseGet(() -> ExpenseInvoiceAttachment.builder()
                        .expense(expense)
                        .build());
        try {
            attachment.setOriginalFilename(normalizeAttachmentFilename(file.getOriginalFilename()));
            attachment.setContentType(detectedContentType);
            attachment.setSizeBytes(file.getSize());
            attachment.setUploadedAt(Instant.now());
            attachment.setData(file.getBytes());
            ExpenseInvoiceAttachment savedAttachment = attachmentRepository.save(attachment);
            expense.setInvoiceAttachment(savedAttachment);
            recordUpdate(expense, before);
            return expenseMapper.toResponseDTO(expense, linkedInvoice(user, expense));
        } catch (IOException exception) {
            throw new IllegalStateException("Could not store invoice attachment", exception);
        }
    }

    @Transactional(readOnly = true)
    public InvoiceAttachmentDTO getInvoiceAttachmentForCurrentUser(Long expenseId) {
        User user = currentUserService.getAccountOwner();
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
     * The user's purchase invoice with the given id. It must not back another expense yet (INV-LED-16), and every
     * line must be linked to a catalog product, so that every item has a category (INV-LED-19).
     */
    private ExpenseInvoiceDTO requireUsableInvoice(User user, Long documentId) {
        ExpenseInvoiceDTO invoice = purchaseInvoiceDetails.load(user.getId(), List.of(documentId)).get(documentId);
        if (invoice == null) {
            throw new ResourceNotFoundException("Purchase invoice not found");
        }
        if (expenseRepository.existsByInvoiceProductDocumentId(documentId)) {
            throw new ConflictException("This purchase invoice already has an expense");
        }
        if (invoice.lines().stream().anyMatch(line -> line.productId() == null)) {
            throw new ConflictException("Link every item on this purchase invoice to a product before creating its expense");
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

    /**
     * The invoice review record is kept as sent (trimmed), but only if it is a JSON object of at most 16 KB
     * (INV-LED-15, #59). Which fields it holds is not checked yet; that schema comes with the capture page (#62).
     */
    private String normalizeReviewMetadata(String invoiceReviewMetadata) {
        if (invoiceReviewMetadata == null) {
            return null;
        }
        String normalized = invoiceReviewMetadata.trim();
        if (normalized.isBlank()) {
            return null;
        }
        if (normalized.getBytes(StandardCharsets.UTF_8).length > MAX_REVIEW_RECORD_BYTES) {
            throw new IllegalArgumentException("Invoice review record must be 16 KB or smaller");
        }
        if (!isJsonObject(normalized)) {
            throw new IllegalArgumentException("Invoice review record must be a JSON object");
        }
        return normalized;
    }

    private static boolean isJsonObject(String value) {
        try {
            return REVIEW_RECORD_READER.readTree(value).isObject();
        } catch (JacksonException exception) {
            return false;
        }
    }

    /**
     * @return the type detected from the file's content (#15); the declared type and the name are not trusted
     */
    private String validateInvoiceAttachment(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Choose an invoice file to attach");
        }
        if (file.getSize() > MAX_INVOICE_ATTACHMENT_BYTES) {
            throw new IllegalArgumentException("Invoice attachment must be 20 MB or smaller");
        }
        return UploadedFileTypes.detect(file)
                .orElseThrow(() -> new IllegalArgumentException("Only PDF, JPEG, PNG, and WebP invoice attachments are supported"));
    }

    private String normalizeAttachmentFilename(String filename) {
        if (filename == null || filename.isBlank()) {
            return "invoice";
        }
        return filename.replaceAll("[\\\\/]+", "_").trim();
    }
}
