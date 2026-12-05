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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Unit tests for categories that are left out of the dashboard charts (e.g. a balance adjustment).
 */
class CategoryServiceTest {

    private static final long USER_ID = 1L;
    private static final long ADJUSTMENT_ID = 96L;

    private final CurrentUserService currentUserService = mock(CurrentUserService.class);
    private final FinanceCategoryRepository categoryRepository = mock(FinanceCategoryRepository.class);
    private final ExpenseRepository expenseRepository = mock(ExpenseRepository.class);
    private final ProfitRepository profitRepository = mock(ProfitRepository.class);
    private final ProductRepository productRepository = mock(ProductRepository.class);
    private final CategoryService service = new CategoryService(
            currentUserService, categoryRepository, expenseRepository, profitRepository, productRepository,
            new CategoryMapper());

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
        when(currentUserService.getCurrentUser()).thenReturn(user);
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
}
