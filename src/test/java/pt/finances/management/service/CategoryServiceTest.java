package pt.finances.management.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import pt.finances.management.dto.CategoryRequestDTO;
import pt.finances.management.entity.FinanceCategory;
import pt.finances.management.entity.User;
import pt.finances.management.enums.CategoryType;
import pt.finances.management.mapper.CategoryMapper;
import pt.finances.management.repository.ExpenseRepository;
import pt.finances.management.repository.FinanceCategoryRepository;
import pt.finances.management.repository.ProductRepository;
import pt.finances.management.repository.ProfitRepository;

import java.util.Optional;

import pt.finances.management.enums.ChangeEntityType;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for categories that are left out of the dashboard charts (e.g. a balance adjustment).
 */
class CategoryServiceTest {

    private static final long USER_ID = 1L;
    private static final long ADJUSTMENT_ID = 96L;

    private final CurrentUserService currentUserService = mock(CurrentUserService.class);
    private final ChangeHistoryService changeHistoryService = mock(ChangeHistoryService.class);
    private final FinanceCategoryRepository categoryRepository = mock(FinanceCategoryRepository.class);
    private final ExpenseRepository expenseRepository = mock(ExpenseRepository.class);
    private final ProfitRepository profitRepository = mock(ProfitRepository.class);
    private final ProductRepository productRepository = mock(ProductRepository.class);
    private final CategoryService service = new CategoryService(
            currentUserService, categoryRepository, expenseRepository, profitRepository, productRepository,
            new CategoryMapper(), changeHistoryService);

    private FinanceCategory adjustment;

    @BeforeEach
    void setUp() {
        User user = new User();
        user.setId(USER_ID);
        adjustment = new FinanceCategory();
        adjustment.setId(ADJUSTMENT_ID);
        adjustment.setName("Ajuste de saldo");
        adjustment.setType(CategoryType.EXPENSE);
        adjustment.setUser(user);
        when(currentUserService.getAccountOwner()).thenReturn(user);
        when(categoryRepository.findByIdAndUserId(ADJUSTMENT_ID, USER_ID)).thenReturn(Optional.of(adjustment));
        when(categoryRepository.save(any(FinanceCategory.class))).thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    void aNewCategoryIsInTheChartsByDefault() {
        assertThat(service.createCategoryForCurrentUser(request("Bebidas", null)).excludedFromCharts()).isFalse();
    }

    @Test
    void aNewCategoryCanBeLeftOutOfTheCharts() {
        assertThat(service.createCategoryForCurrentUser(request("Ajuste", true)).excludedFromCharts()).isTrue();
    }

    @Test
    void editingCanLeaveACategoryOutOfTheCharts() {
        service.updateCategoryForCurrentUser(ADJUSTMENT_ID, request("Ajuste de saldo", true));

        assertThat(adjustment.isExcludedFromCharts()).isTrue();
    }

    @Test
    void editingCanPutACategoryBackInTheCharts() {
        adjustment.setExcludedFromCharts(true);

        service.updateCategoryForCurrentUser(ADJUSTMENT_ID, request("Ajuste de saldo", false));

        assertThat(adjustment.isExcludedFromCharts()).isFalse();
    }

    @Test
    void editingWithoutTheFlagKeepsIt() {
        adjustment.setExcludedFromCharts(true);

        service.updateCategoryForCurrentUser(ADJUSTMENT_ID, request("Acerto de saldo", null));

        assertThat(adjustment.isExcludedFromCharts()).isTrue();
    }

    private static CategoryRequestDTO request(String name, Boolean excludedFromCharts) {
        CategoryRequestDTO request = new CategoryRequestDTO();
        request.setName(name);
        request.setType(CategoryType.EXPENSE);
        request.setExcludedFromCharts(excludedFromCharts);
        return request;
    }

    @Test
    void aCategoryUsedByACatalogProductCannotBeDeleted() {
        when(productRepository.existsByUserIdAndCategoryId(USER_ID, ADJUSTMENT_ID)).thenReturn(true);

        assertThatThrownBy(() -> service.deleteCategoryForCurrentUser(ADJUSTMENT_ID))
                .hasMessage("Category is used by catalog products");
    }

    // ---- #52: transactions reference their category by id only

    @Test
    void aTransactionWithoutACategoryIdIsRefused() {
        assertThatThrownBy(() -> service.resolveCategoryForTransaction(adjustment.getUser(), CategoryType.EXPENSE, null))
                .hasMessage("Choose a category");
    }

    @Test
    void aTransactionWithoutACategoryIdCreatesNoCategory() {
        catchThrowable(() -> service.resolveCategoryForTransaction(adjustment.getUser(), CategoryType.EXPENSE, null));

        verify(categoryRepository, never()).save(any(FinanceCategory.class));
    }

    @Test
    void renamingACategoryRewritesNoTransaction() {
        service.updateCategoryForCurrentUser(ADJUSTMENT_ID, request("Acerto de saldo", null));

        verifyNoInteractions(expenseRepository, profitRepository);
    }

    @Test
    void aNewCategoryIsInTheHistory() {
        service.createCategoryForCurrentUser(request("Bebidas", null));

        org.mockito.Mockito.verify(changeHistoryService).recordCreated(org.mockito.ArgumentMatchers.eq(ChangeEntityType.CATEGORY),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.eq("Bebidas"),
                org.mockito.ArgumentMatchers.argThat(fields -> "Bebidas".equals(fields.get("name"))));
    }

    @Test
    void aRenamedCategoryIsInTheHistoryWithItsOldAndNewName() {
        service.updateCategoryForCurrentUser(ADJUSTMENT_ID, request("Acerto de saldo", null));

        org.mockito.Mockito.verify(changeHistoryService).recordUpdated(org.mockito.ArgumentMatchers.eq(ChangeEntityType.CATEGORY),
                org.mockito.ArgumentMatchers.eq(ADJUSTMENT_ID), org.mockito.ArgumentMatchers.eq("Acerto de saldo"),
                org.mockito.ArgumentMatchers.argThat(before -> "Ajuste de saldo".equals(before.get("name"))),
                org.mockito.ArgumentMatchers.argThat(after -> "Acerto de saldo".equals(after.get("name"))));
    }

    @Test
    void aDeletedCategoryIsInTheHistory() {
        service.deleteCategoryForCurrentUser(ADJUSTMENT_ID);

        org.mockito.Mockito.verify(changeHistoryService).recordDeleted(org.mockito.ArgumentMatchers.eq(ChangeEntityType.CATEGORY),
                org.mockito.ArgumentMatchers.eq(ADJUSTMENT_ID), org.mockito.ArgumentMatchers.eq("Ajuste de saldo"),
                org.mockito.ArgumentMatchers.anyMap());
    }
}
