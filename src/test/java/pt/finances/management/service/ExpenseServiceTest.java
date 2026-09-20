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
    void getCurrentUserExpensesUsesAuthenticatedUserIdAndMapsResponses() {
        User user = user();
        when(currentUserService.getCurrentUser()).thenReturn(user);
        when(expenseRepository.findAllByUserIdOrderByDateDescIdDesc(user.getId()))
                .thenReturn(List.of(expense(user)));

        assertThat(expenseService.getCurrentUserExpenses())
                .singleElement()
                .satisfies(response -> {
                    assertThat(response.amount()).isEqualByComparingTo("45.90");
                    assertThat(response.category()).isEqualTo("Groceries");
                    assertThat(response.description()).isEqualTo("Weekly shop");
                });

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
    void createExpensePersistsReviewedInvoiceMetadataWithManualLineItems() {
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

        ExpenseResponseDTO response = expenseService.createExpenseForCurrentUser(request);

        assertThat(response.invoiceReviewMetadata())
                .contains("\"reviewedLineItems\"", "\"MANUALLY_ENTERED\"", "\"extractedLineItemId\": null")
                .doesNotStartWith(" ");
        verify(expenseRepository).save(org.mockito.ArgumentMatchers.argThat(expense ->
                expense.getInvoiceReviewMetadata().contains("\"extractedLineItems\": []")
                        && expense.getInvoiceReviewMetadata().contains("\"confidence\": null")
        ));
    }

    @Test
    void updateExpenseAllowsReviewedInvoiceWithZeroLineItems() {
        User user = user();
        Expense expense = expense(user);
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

        when(currentUserService.getCurrentUser()).thenReturn(user);
        when(expenseRepository.findByIdAndUserId(10L, user.getId())).thenReturn(Optional.of(expense));
        when(categoryService.resolveCategoryForTransaction(user, CategoryType.EXPENSE, null, "Groceries"))
                .thenReturn(category);

        ExpenseResponseDTO response = expenseService.updateExpenseForCurrentUser(10L, request);

        assertThat(response.invoiceReviewMetadata())
                .contains("\"lineItemsReviewState\": \"UNREVIEWED\"", "\"reviewedLineItems\": []");
        assertThat(expense.getInvoiceReviewMetadata())
                .contains("\"extractedLineItems\": []");
    }

    @Test
    void saveInvoiceAttachmentForCurrentUserStoresFileAgainstOwnedExpense() {
        User user = user();
        Expense expense = expense(user);
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "receipt.png",
                "image/png",
                "image-bytes".getBytes(StandardCharsets.UTF_8)
        );

        when(currentUserService.getCurrentUser()).thenReturn(user);
        when(expenseRepository.findByIdAndUserId(10L, user.getId())).thenReturn(Optional.of(expense));
        when(attachmentRepository.findByExpenseIdAndExpenseUserId(10L, user.getId())).thenReturn(Optional.empty());
        when(attachmentRepository.save(any(ExpenseInvoiceAttachment.class))).thenAnswer(invocation -> invocation.getArgument(0));

        ExpenseResponseDTO response = expenseService.saveInvoiceAttachmentForCurrentUser(10L, file);

        assertThat(response.hasInvoiceAttachment()).isTrue();
        assertThat(response.invoiceAttachmentFilename()).isEqualTo("receipt.png");
        assertThat(response.invoiceAttachmentContentType()).isEqualTo("image/png");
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

        assertThat(response.filename()).isEqualTo("receipt.pdf");
        assertThat(response.contentType()).isEqualTo("application/pdf");
        assertThat(response.data()).asString(StandardCharsets.UTF_8).isEqualTo("test");
    }

    @Test
    void getCurrentUserExpenseByIdUsesOwnedLookup() {
        User user = user();
        when(currentUserService.getCurrentUser()).thenReturn(user);
        when(expenseRepository.findByIdAndUserId(10L, user.getId())).thenReturn(Optional.of(expense(user)));

        assertThat(expenseService.getCurrentUserExpenseById(10L).category()).isEqualTo("Groceries");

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
    void updateExpenseUsesOwnedLookupAndUpdatesFields() {
        User user = user();
        Expense expense = expense(user);
        FinanceCategory category = category(user, "Transport", CategoryType.EXPENSE);
        category.setId(3L);
        CreateExpenseRequestDTO request = request("12.30", LocalDate.of(2026, 7, 24), "Transport", category.getId());

        when(currentUserService.getCurrentUser()).thenReturn(user);
        when(expenseRepository.findByIdAndUserId(10L, user.getId())).thenReturn(Optional.of(expense));
        when(categoryService.resolveCategoryForTransaction(user, CategoryType.EXPENSE, category.getId(), "Transport"))
                .thenReturn(category);

        ExpenseResponseDTO response = expenseService.updateExpenseForCurrentUser(10L, request);

        assertThat(response.amount()).isEqualByComparingTo("12.30");
        assertThat(response.date()).isEqualTo(LocalDate.of(2026, 7, 24));
        assertThat(response.category()).isEqualTo("Transport");
        assertThat(response.description()).isEqualTo("Bus ticket");
        assertThat(response.categoryId()).isEqualTo(category.getId());
        assertThat(expense.getDescription()).isEqualTo("Bus ticket");
        assertThat(expense.getFinanceCategory()).isEqualTo(category);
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
        Expense expense = expense(user);
        when(currentUserService.getCurrentUser()).thenReturn(user);
        when(expenseRepository.findByIdAndUserId(10L, user.getId())).thenReturn(Optional.of(expense));

        expenseService.deleteExpenseForCurrentUser(10L);

        verify(expenseRepository).findByIdAndUserId(10L, user.getId());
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
