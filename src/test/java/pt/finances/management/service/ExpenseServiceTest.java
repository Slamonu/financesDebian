package pt.finances.management.service;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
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

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.from;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ExpenseServiceTest {

    private final CurrentUserService currentUserService = mock(CurrentUserService.class);
    private final ExpenseRepository expenseRepository = mock(ExpenseRepository.class);
    private final ExpenseInvoiceAttachmentRepository attachmentRepository = mock(ExpenseInvoiceAttachmentRepository.class);
    private final CategoryService categoryService = mock(CategoryService.class);
    private final ExpenseService expenseService = new ExpenseService(
            currentUserService,
            expenseRepository,
            attachmentRepository,
            new ExpenseMapper(),
            categoryService
    );

    @Test
    void getCurrentUserExpensesMapsResponses() {
        givenExpensesOf(user());

        assertThat(expenseService.getCurrentUserExpenses())
                .singleElement()
                .usingComparatorForType(BigDecimal::compareTo, BigDecimal.class)
                .returns(new BigDecimal("45.90"), from(ExpenseResponseDTO::amount))
                .returns("Groceries", from(ExpenseResponseDTO::category))
                .returns("Weekly shop", from(ExpenseResponseDTO::description));
    }

    @Test
    void getCurrentUserExpensesUsesAuthenticatedUserId() {
        User user = user();
        givenExpensesOf(user);

        expenseService.getCurrentUserExpenses();

        verify(expenseRepository).findAllByUserIdOrderByDateDescIdDesc(user.getId());
    }

    @Test
    void createExpenseAssignsAuthenticatedUserBeforeSaving() {
        User user = user();
        when(currentUserService.getCurrentUser()).thenReturn(user);
        when(categoryService.resolveCategoryForTransaction(user, CategoryType.EXPENSE, null, "Groceries"))
                .thenReturn(category(user, "Groceries", CategoryType.EXPENSE));
        when(expenseRepository.save(any(Expense.class))).thenAnswer(invocation -> {
            Expense expense = invocation.getArgument(0);
            expense.setId(10L);
            return expense;
        });

        expenseService.createExpenseForCurrentUser(request());

        verify(expenseRepository).save(org.mockito.ArgumentMatchers.argThat(expense ->
                expense.getUser().getId().equals(user.getId())
                        && expense.getAmount().compareTo(new BigDecimal("45.90")) == 0
                        && expense.getCategory().equals("Groceries")
                        && expense.getDescription().equals("Weekly shop")
                        && expense.getFinanceCategory().getName().equals("Groceries")
        ));
    }

    @Test
    void createExpenseReturnsTrimmedReviewedInvoiceMetadataWithManualLineItems() {
        ExpenseResponseDTO response = createExpenseWithManualLineItemReview();

        assertThat(response.invoiceReviewMetadata())
                .contains("\"reviewedLineItems\"", "\"MANUALLY_ENTERED\"", "\"extractedLineItemId\": null")
                .doesNotStartWith(" ");
    }

    @Test
    void createExpensePersistsReviewedInvoiceMetadataWithManualLineItems() {
        createExpenseWithManualLineItemReview();

        verify(expenseRepository).save(org.mockito.ArgumentMatchers.argThat(expense ->
                expense.getInvoiceReviewMetadata().contains("\"extractedLineItems\": []")
                        && expense.getInvoiceReviewMetadata().contains("\"confidence\": null")
        ));
    }

    @Test
    void updateExpenseReturnsReviewedInvoiceWithZeroLineItems() {
        User user = user();

        ExpenseResponseDTO response = updateExpenseWithZeroLineItemsReview(user, expense(user));

        assertThat(response.invoiceReviewMetadata())
                .contains("\"lineItemsReviewState\": \"UNREVIEWED\"", "\"reviewedLineItems\": []");
    }

    @Test
    void updateExpenseStoresReviewedInvoiceWithZeroLineItemsOnOwnedExpense() {
        User user = user();
        Expense expense = expense(user);

        updateExpenseWithZeroLineItemsReview(user, expense);

        assertThat(expense.getInvoiceReviewMetadata())
                .contains("\"extractedLineItems\": []");
    }

    @Test
    void saveInvoiceAttachmentForCurrentUserReturnsAttachmentDetails() {
        User user = user();

        ExpenseResponseDTO response = saveInvoiceAttachment(user, expense(user), receiptPng());

        assertThat(response)
                .returns(true, from(ExpenseResponseDTO::hasInvoiceAttachment))
                .returns("receipt.png", from(ExpenseResponseDTO::invoiceAttachmentFilename))
                .returns("image/png", from(ExpenseResponseDTO::invoiceAttachmentContentType));
    }

    @Test
    void saveInvoiceAttachmentForCurrentUserStoresFileAgainstOwnedExpense() {
        User user = user();
        Expense expense = expense(user);
        MockMultipartFile file = receiptPng();

        saveInvoiceAttachment(user, expense, file);

        verify(attachmentRepository).save(org.mockito.ArgumentMatchers.argThat(attachment ->
                attachment.getExpense() == expense
                        && attachment.getOriginalFilename().equals("receipt.png")
                        && attachment.getContentType().equals("image/png")
                        && attachment.getSizeBytes() == file.getSize()
                        && new String(attachment.getData(), StandardCharsets.UTF_8).equals("image-bytes")
        ));
    }

    @Test
    void getInvoiceAttachmentForCurrentUserReturnsStoredFile() {
        User user = user();
        Expense expense = expense(user);
        ExpenseInvoiceAttachment attachment = ExpenseInvoiceAttachment.builder()
                .expense(expense)
                .originalFilename("receipt.pdf")
                .contentType("application/pdf")
                .sizeBytes(4L)
                .uploadedAt(Instant.now())
                .data("test".getBytes(StandardCharsets.UTF_8))
                .build();

        when(currentUserService.getCurrentUser()).thenReturn(user);
        when(attachmentRepository.findByExpenseIdAndExpenseUserId(10L, user.getId())).thenReturn(Optional.of(attachment));

        InvoiceAttachmentDTO response = expenseService.getInvoiceAttachmentForCurrentUser(10L);

        assertThat(response)
                .returns("receipt.pdf", from(InvoiceAttachmentDTO::filename))
                .returns("application/pdf", from(InvoiceAttachmentDTO::contentType))
                .returns("test", from(stored -> new String(stored.data(), StandardCharsets.UTF_8)));
    }

    @Test
    void getCurrentUserExpenseByIdReturnsOwnedExpense() {
        User user = user();
        givenOwnedExpense(user, expense(user));

        assertThat(expenseService.getCurrentUserExpenseById(10L).category()).isEqualTo("Groceries");
    }

    @Test
    void getCurrentUserExpenseByIdUsesOwnedLookup() {
        User user = user();
        givenOwnedExpense(user, expense(user));

        expenseService.getCurrentUserExpenseById(10L);

        verify(expenseRepository).findByIdAndUserId(10L, user.getId());
    }

    @Test
    void getCurrentUserExpenseByIdThrowsNotFoundWhenOwnedLookupMisses() {
        User user = user();
        when(currentUserService.getCurrentUser()).thenReturn(user);
        when(expenseRepository.findByIdAndUserId(10L, user.getId())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> expenseService.getCurrentUserExpenseById(10L))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void updateExpenseReturnsUpdatedFields() {
        User user = user();
        FinanceCategory category = transportCategory(user);

        ExpenseResponseDTO response = updateExpenseToBusTicket(user, expense(user), category);

        assertThat(response)
                .usingComparatorForType(BigDecimal::compareTo, BigDecimal.class)
                .returns(new BigDecimal("12.30"), from(ExpenseResponseDTO::amount))
                .returns(LocalDate.of(2026, 7, 24), from(ExpenseResponseDTO::date))
                .returns("Transport", from(ExpenseResponseDTO::category))
                .returns("Bus ticket", from(ExpenseResponseDTO::description))
                .returns(category.getId(), from(ExpenseResponseDTO::categoryId));
    }

    @Test
    void updateExpenseUpdatesOwnedExpenseFields() {
        User user = user();
        Expense expense = expense(user);
        FinanceCategory category = transportCategory(user);

        updateExpenseToBusTicket(user, expense, category);

        assertThat(expense)
                .returns("Bus ticket", from(Expense::getDescription))
                .returns(category, from(Expense::getFinanceCategory));
    }

    @Test
    void updateExpenseUsesOwnedLookup() {
        User user = user();

        updateExpenseToBusTicket(user, expense(user), transportCategory(user));

        verify(expenseRepository).findByIdAndUserId(10L, user.getId());
    }

    @Test
    void updateExpenseThrowsNotFoundWhenOwnedLookupMisses() {
        User user = user();
        when(currentUserService.getCurrentUser()).thenReturn(user);
        when(expenseRepository.findByIdAndUserId(10L, user.getId())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> expenseService.updateExpenseForCurrentUser(10L, request()))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void deleteExpenseUsesOwnedLookup() {
        User user = user();
        givenOwnedExpense(user, expense(user));

        expenseService.deleteExpenseForCurrentUser(10L);

        verify(expenseRepository).findByIdAndUserId(10L, user.getId());
    }

    @Test
    void deleteExpenseDeletesOwnedExpense() {
        User user = user();
        Expense expense = expense(user);
        givenOwnedExpense(user, expense);

        expenseService.deleteExpenseForCurrentUser(10L);

        verify(expenseRepository).delete(expense);
    }

    @Test
    void deleteExpenseThrowsNotFoundWhenOwnedLookupMisses() {
        User user = user();
        when(currentUserService.getCurrentUser()).thenReturn(user);
        when(expenseRepository.findByIdAndUserId(10L, user.getId())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> expenseService.deleteExpenseForCurrentUser(10L))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    private void givenExpensesOf(User user) {
        when(currentUserService.getCurrentUser()).thenReturn(user);
        when(expenseRepository.findAllByUserIdOrderByDateDescIdDesc(user.getId()))
                .thenReturn(List.of(expense(user)));
    }

    private void givenOwnedExpense(User user, Expense expense) {
        when(currentUserService.getCurrentUser()).thenReturn(user);
        when(expenseRepository.findByIdAndUserId(10L, user.getId())).thenReturn(Optional.of(expense));
    }

    private ExpenseResponseDTO createExpenseWithManualLineItemReview() {
        User user = user();
        String metadata = """
                {
                  "reviewedInvoice": {
                    "lineItemsReviewState": "CONFIRMED",
                    "reviewedLineItems": [
                      {
                        "id": "review-item-1",
                        "description": "Leite Mimosa",
                        "quantity": "2",
                        "unitPrice": "1.89",
                        "finalAmount": "3.78",
                        "source": "MANUALLY_ENTERED",
                        "extractedLineItemId": null,
                        "confidence": null
                      }
                    ]
                  },
                  "extractionRun": {
                    "immutable": true,
                    "extractedLineItems": []
                  }
                }
                """;
        CreateExpenseRequestDTO request = request();
        request.setInvoiceReviewMetadata("  " + metadata + "  ");

        when(currentUserService.getCurrentUser()).thenReturn(user);
        when(categoryService.resolveCategoryForTransaction(user, CategoryType.EXPENSE, null, "Groceries"))
                .thenReturn(category(user, "Groceries", CategoryType.EXPENSE));
        when(expenseRepository.save(any(Expense.class))).thenAnswer(invocation -> invocation.getArgument(0));

        return expenseService.createExpenseForCurrentUser(request);
    }

    private ExpenseResponseDTO updateExpenseWithZeroLineItemsReview(User user, Expense expense) {
        FinanceCategory category = category(user, "Groceries", CategoryType.EXPENSE);
        CreateExpenseRequestDTO request = request();
        request.setInvoiceReviewMetadata("""
                {
                  "documentReviewState": "CONFIRMED",
                  "lineItemsReviewState": "UNREVIEWED",
                  "reviewedInvoice": {
                    "reviewedLineItems": []
                  },
                  "extractionRun": {
                    "immutable": true,
                    "extractedLineItems": []
                  }
                }
                """);

        givenOwnedExpense(user, expense);
        when(categoryService.resolveCategoryForTransaction(user, CategoryType.EXPENSE, null, "Groceries"))
                .thenReturn(category);

        return expenseService.updateExpenseForCurrentUser(10L, request);
    }

    private ExpenseResponseDTO saveInvoiceAttachment(User user, Expense expense, MockMultipartFile file) {
        givenOwnedExpense(user, expense);
        when(attachmentRepository.findByExpenseIdAndExpenseUserId(10L, user.getId())).thenReturn(Optional.empty());
        when(attachmentRepository.save(any(ExpenseInvoiceAttachment.class))).thenAnswer(invocation -> invocation.getArgument(0));

        return expenseService.saveInvoiceAttachmentForCurrentUser(10L, file);
    }

    private ExpenseResponseDTO updateExpenseToBusTicket(User user, Expense expense, FinanceCategory category) {
        CreateExpenseRequestDTO request = request("12.30", LocalDate.of(2026, 7, 24), "Transport", category.getId());

        givenOwnedExpense(user, expense);
        when(categoryService.resolveCategoryForTransaction(user, CategoryType.EXPENSE, category.getId(), "Transport"))
                .thenReturn(category);

        return expenseService.updateExpenseForCurrentUser(10L, request);
    }

    private MockMultipartFile receiptPng() {
        return new MockMultipartFile(
                "file",
                "receipt.png",
                "image/png",
                "image-bytes".getBytes(StandardCharsets.UTF_8)
        );
    }

    private User user() {
        return User.builder()
                .id(1L)
                .email("current@example.com")
                .password("{noop}password")
                .build();
    }

    private Expense expense(User user) {
        return Expense.builder()
                .id(1L)
                .amount(new BigDecimal("45.90"))
                .date(LocalDate.of(2026, 7, 23))
                .category("Groceries")
                .description("Weekly shop")
                .user(user)
                .build();
    }

    private FinanceCategory category(User user, String name, CategoryType type) {
        return FinanceCategory.builder()
                .name(name)
                .type(type)
                .user(user)
                .build();
    }

    private FinanceCategory transportCategory(User user) {
        FinanceCategory category = category(user, "Transport", CategoryType.EXPENSE);
        category.setId(3L);
        return category;
    }

    private CreateExpenseRequestDTO request() {
        return request("45.90", LocalDate.of(2026, 7, 23), "Groceries", null);
    }

    private CreateExpenseRequestDTO request(String amount, LocalDate date, String category, Long categoryId) {
        CreateExpenseRequestDTO request = new CreateExpenseRequestDTO();
        request.setAmount(new BigDecimal(amount));
        request.setDate(date);
        request.setCategory(category);
        request.setDescription(category.equals("Transport") ? " Bus ticket " : "Weekly shop");
        request.setCategoryId(categoryId);
        return request;
    }
}
