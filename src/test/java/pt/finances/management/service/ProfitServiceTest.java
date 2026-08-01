package pt.finances.management.service;

import org.junit.jupiter.api.Test;
import pt.finances.management.dto.CreateProfitRequestDTO;
import pt.finances.management.dto.ProfitResponseDTO;
import pt.finances.management.entity.FinanceCategory;
import pt.finances.management.entity.Profit;
import pt.finances.management.entity.User;
import pt.finances.management.enums.CategoryType;
import pt.finances.management.exception.ResourceNotFoundException;
import pt.finances.management.mapper.ProfitMapper;
import pt.finances.management.repository.ProfitRepository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ProfitServiceTest {

    private final CurrentUserService currentUserService = mock(CurrentUserService.class);
    private final ProfitRepository profitRepository = mock(ProfitRepository.class);
    private final CategoryService categoryService = mock(CategoryService.class);
    private final ProfitService profitService = new ProfitService(
            currentUserService,
            profitRepository,
            new ProfitMapper(),
            categoryService
    );

    @Test
    void getCurrentUserProfitsUsesAuthenticatedUserIdAndMapsResponses() {
        User user = user();
        when(currentUserService.getCurrentUser()).thenReturn(user);
        when(profitRepository.findAllByUserIdOrderByDateDescIdDesc(user.getId()))
                .thenReturn(List.of(profit(user)));

        assertThat(profitService.getCurrentUserProfits())
                .singleElement()
                .satisfies(response -> {
                    assertThat(response.amount()).isEqualByComparingTo("2500.00");
                    assertThat(response.category()).isEqualTo("Salary");
                    assertThat(response.description()).isEqualTo("Monthly salary");
                });

        verify(profitRepository).findAllByUserIdOrderByDateDescIdDesc(user.getId());
    }

    @Test
    void createProfitUsesAuthenticatedUserAndMapsSavedResponse() {
        User user = user();
        CreateProfitRequestDTO request = new CreateProfitRequestDTO();
        request.setAmount(new BigDecimal("2500.00"));
        request.setDate(LocalDate.of(2026, 7, 1));
        request.setCategory("Salary");
        request.setDescription("Monthly salary");

        when(currentUserService.getCurrentUser()).thenReturn(user);
        when(categoryService.resolveCategoryForTransaction(user, CategoryType.INCOME, null, "Salary"))
                .thenReturn(category(user, "Salary", CategoryType.INCOME));
        when(profitRepository.save(org.mockito.ArgumentMatchers.any(Profit.class)))
                .thenAnswer(invocation -> {
                    Profit profit = invocation.getArgument(0);
                    profit.setId(10L);
                    return profit;
                });

        assertThat(profitService.createProfitForCurrentUser(request))
                .satisfies(response -> {
                    assertThat(response.id()).isEqualTo(10L);
                    assertThat(response.amount()).isEqualByComparingTo("2500.00");
                    assertThat(response.category()).isEqualTo("Salary");
                    assertThat(response.description()).isEqualTo("Monthly salary");
                });

        verify(profitRepository).save(org.mockito.ArgumentMatchers.argThat(profit ->
                profit.getUser() == user
                        && profit.getAmount().compareTo(new BigDecimal("2500.00")) == 0
                        && profit.getDate().equals(LocalDate.of(2026, 7, 1))
                        && profit.getCategory().equals("Salary")
                        && profit.getDescription().equals("Monthly salary")
                        && profit.getFinanceCategory().getName().equals("Salary")
        ));
        verifyNoMoreInteractions(profitRepository);
    }

    @Test
    void getCurrentUserProfitByIdUsesOwnedLookup() {
        User user = user();
        when(currentUserService.getCurrentUser()).thenReturn(user);
        when(profitRepository.findByIdAndUserId(10L, user.getId())).thenReturn(Optional.of(profit(user)));

        assertThat(profitService.getCurrentUserProfitById(10L).category()).isEqualTo("Salary");

        verify(profitRepository).findByIdAndUserId(10L, user.getId());
    }

    @Test
    void getCurrentUserProfitByIdThrowsNotFoundWhenOwnedLookupMisses() {
        User user = user();
        when(currentUserService.getCurrentUser()).thenReturn(user);
        when(profitRepository.findByIdAndUserId(10L, user.getId())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> profitService.getCurrentUserProfitById(10L))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void updateProfitUsesOwnedLookupAndUpdatesFields() {
        User user = user();
        Profit profit = profit(user);
        FinanceCategory category = category(user, "Bonus", CategoryType.INCOME);
        category.setId(4L);
        CreateProfitRequestDTO request = request("300.00", LocalDate.of(2026, 7, 2), "Bonus", category.getId());

        when(currentUserService.getCurrentUser()).thenReturn(user);
        when(profitRepository.findByIdAndUserId(10L, user.getId())).thenReturn(Optional.of(profit));
        when(categoryService.resolveCategoryForTransaction(user, CategoryType.INCOME, category.getId(), "Bonus"))
                .thenReturn(category);

        ProfitResponseDTO response = profitService.updateProfitForCurrentUser(10L, request);

        assertThat(response.amount()).isEqualByComparingTo("300.00");
        assertThat(response.date()).isEqualTo(LocalDate.of(2026, 7, 2));
        assertThat(response.category()).isEqualTo("Bonus");
        assertThat(response.description()).isEqualTo("Referral bonus");
        assertThat(response.categoryId()).isEqualTo(category.getId());
        assertThat(profit.getDescription()).isEqualTo("Referral bonus");
        assertThat(profit.getFinanceCategory()).isEqualTo(category);
        verify(profitRepository).findByIdAndUserId(10L, user.getId());
    }

    @Test
    void updateProfitThrowsNotFoundWhenOwnedLookupMisses() {
        User user = user();
        when(currentUserService.getCurrentUser()).thenReturn(user);
        when(profitRepository.findByIdAndUserId(10L, user.getId())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> profitService.updateProfitForCurrentUser(10L, request()))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void deleteProfitUsesOwnedLookup() {
        User user = user();
        Profit profit = profit(user);
        when(currentUserService.getCurrentUser()).thenReturn(user);
        when(profitRepository.findByIdAndUserId(10L, user.getId())).thenReturn(Optional.of(profit));

        profitService.deleteProfitForCurrentUser(10L);

        verify(profitRepository).findByIdAndUserId(10L, user.getId());
        verify(profitRepository).delete(profit);
    }

    @Test
    void deleteProfitThrowsNotFoundWhenOwnedLookupMisses() {
        User user = user();
        when(currentUserService.getCurrentUser()).thenReturn(user);
        when(profitRepository.findByIdAndUserId(10L, user.getId())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> profitService.deleteProfitForCurrentUser(10L))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    private User user() {
        return User.builder()
                .id(1L)
                .email("current@example.com")
                .password("{noop}password")
                .build();
    }

    private FinanceCategory category(User user, String name, CategoryType type) {
        return FinanceCategory.builder()
                .name(name)
                .type(type)
                .user(user)
                .build();
    }

    private Profit profit(User user) {
        return Profit.builder()
                .id(10L)
                .amount(new BigDecimal("2500.00"))
                .date(LocalDate.of(2026, 7, 1))
                .category("Salary")
                .description("Monthly salary")
                .user(user)
                .build();
    }

    private CreateProfitRequestDTO request() {
        return request("2500.00", LocalDate.of(2026, 7, 1), "Salary", null);
    }

    private CreateProfitRequestDTO request(String amount, LocalDate date, String category, Long categoryId) {
        CreateProfitRequestDTO request = new CreateProfitRequestDTO();
        request.setAmount(new BigDecimal(amount));
        request.setDate(date);
        request.setCategory(category);
        request.setDescription(category.equals("Bonus") ? " Referral bonus " : "Monthly salary");
        request.setCategoryId(categoryId);
        return request;
    }
}
