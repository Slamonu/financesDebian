package pt.finances.management.service;

import org.junit.jupiter.api.Test;
import pt.finances.management.dto.CreateProfitRequestDTO;
import pt.finances.management.dto.ProfitResponseDTO;
import pt.finances.management.entity.FinanceCategory;
import pt.finances.management.entity.Profit;
import pt.finances.management.entity.User;
import pt.finances.management.enums.CategoryType;
import pt.finances.management.enums.ChangeEntityType;
import pt.finances.management.exception.ResourceNotFoundException;
import pt.finances.management.mapper.ProfitMapper;
import pt.finances.management.repository.ProfitRepository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.from;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.only;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ProfitServiceTest {

    private final CurrentUserService currentUserService = mock(CurrentUserService.class);
    private final AccountService accountService = mock(AccountService.class);
    private final ChangeHistoryService changeHistoryService = mock(ChangeHistoryService.class);
    private final ProfitRepository profitRepository = mock(ProfitRepository.class);
    private final CategoryService categoryService = mock(CategoryService.class);
    private final ProfitService profitService = new ProfitService(
            currentUserService,
            profitRepository,
            new ProfitMapper(),
            categoryService,
            accountService,
            changeHistoryService
    );

    @Test
    void getCurrentUserProfitsMapsResponses() {
        givenProfitsOf(user());

        assertThat(profitService.getCurrentUserProfits())
                .singleElement()
                .usingComparatorForType(BigDecimal::compareTo, BigDecimal.class)
                .returns(new BigDecimal("2500.00"), from(ProfitResponseDTO::amount))
                .returns("Salary", from(ProfitResponseDTO::category))
                .returns("Monthly salary", from(ProfitResponseDTO::description));
    }

    @Test
    void getCurrentUserProfitsUsesAuthenticatedUserId() {
        User user = user();
        givenProfitsOf(user);

        profitService.getCurrentUserProfits();

        verify(profitRepository).findAllByUserIdOrderByDateDescIdDesc(user.getId());
    }

    @Test
    void createProfitMapsSavedResponse() {
        ProfitResponseDTO response = createSalaryProfit(user());

        assertThat(response)
                .usingComparatorForType(BigDecimal::compareTo, BigDecimal.class)
                .returns(10L, from(ProfitResponseDTO::id))
                .returns(new BigDecimal("2500.00"), from(ProfitResponseDTO::amount))
                .returns("Salary", from(ProfitResponseDTO::category))
                .returns("Monthly salary", from(ProfitResponseDTO::description));
    }

    @Test
    void createProfitSavesProfitForAuthenticatedUser() {
        User user = user();

        createSalaryProfit(user);

        verify(profitRepository).save(org.mockito.ArgumentMatchers.argThat(profit ->
                profit.getUser() == user
                        && profit.getAmount().compareTo(new BigDecimal("2500.00")) == 0
                        && profit.getDate().equals(LocalDate.of(2026, 7, 1))
                        && profit.getCategory().equals("Salary")
                        && profit.getDescription().equals("Monthly salary")
                        && profit.getFinanceCategory().getName().equals("Salary")
        ));
    }

    @Test
    void createProfitOnlySavesToRepository() {
        createSalaryProfit(user());

        verify(profitRepository, only()).save(org.mockito.ArgumentMatchers.any(Profit.class));
    }

    @Test
    void getCurrentUserProfitByIdReturnsOwnedProfit() {
        User user = user();
        givenOwnedProfit(user, profit(user));

        assertThat(profitService.getCurrentUserProfitById(10L).category()).isEqualTo("Salary");
    }

    @Test
    void getCurrentUserProfitByIdUsesOwnedLookup() {
        User user = user();
        givenOwnedProfit(user, profit(user));

        profitService.getCurrentUserProfitById(10L);

        verify(profitRepository).findByIdAndUserId(10L, user.getId());
    }

    @Test
    void getCurrentUserProfitByIdThrowsNotFoundWhenOwnedLookupMisses() {
        User user = user();
        givenSignedIn(user);
        when(profitRepository.findByIdAndUserId(10L, user.getId())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> profitService.getCurrentUserProfitById(10L))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void updateProfitReturnsUpdatedFields() {
        User user = user();
        FinanceCategory category = bonusCategory(user);

        ProfitResponseDTO response = updateProfitToReferralBonus(user, profit(user), category);

        assertThat(response)
                .usingComparatorForType(BigDecimal::compareTo, BigDecimal.class)
                .returns(new BigDecimal("300.00"), from(ProfitResponseDTO::amount))
                .returns(LocalDate.of(2026, 7, 2), from(ProfitResponseDTO::date))
                .returns("Bonus", from(ProfitResponseDTO::category))
                .returns("Referral bonus", from(ProfitResponseDTO::description))
                .returns(category.getId(), from(ProfitResponseDTO::categoryId));
    }

    @Test
    void updateProfitUpdatesOwnedProfitFields() {
        User user = user();
        Profit profit = profit(user);
        FinanceCategory category = bonusCategory(user);

        updateProfitToReferralBonus(user, profit, category);

        assertThat(profit)
                .returns("Referral bonus", from(Profit::getDescription))
                .returns(category, from(Profit::getFinanceCategory));
    }

    @Test
    void updateProfitUsesOwnedLookup() {
        User user = user();

        updateProfitToReferralBonus(user, profit(user), bonusCategory(user));

        verify(profitRepository).findByIdAndUserId(10L, user.getId());
    }

    @Test
    void updateProfitThrowsNotFoundWhenOwnedLookupMisses() {
        User user = user();
        givenSignedIn(user);
        when(profitRepository.findByIdAndUserId(10L, user.getId())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> profitService.updateProfitForCurrentUser(10L, request()))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void deleteProfitUsesOwnedLookup() {
        User user = user();
        givenOwnedProfit(user, profit(user));

        profitService.deleteProfitForCurrentUser(10L);

        verify(profitRepository).findByIdAndUserId(10L, user.getId());
    }

    @Test
    void deleteProfitDeletesOwnedProfit() {
        User user = user();
        Profit profit = profit(user);
        givenOwnedProfit(user, profit);

        profitService.deleteProfitForCurrentUser(10L);

        verify(profitRepository).delete(profit);
    }

    @Test
    void deleteProfitThrowsNotFoundWhenOwnedLookupMisses() {
        User user = user();
        givenSignedIn(user);
        when(profitRepository.findByIdAndUserId(10L, user.getId())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> profitService.deleteProfitForCurrentUser(10L))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    private void givenProfitsOf(User user) {
        givenSignedIn(user);
        when(profitRepository.findAllByUserIdOrderByDateDescIdDesc(user.getId()))
                .thenReturn(List.of(profit(user)));
    }

    private void givenOwnedProfit(User user, Profit profit) {
        givenSignedIn(user);
        when(profitRepository.findByIdAndUserId(10L, user.getId())).thenReturn(Optional.of(profit));
    }

    private ProfitResponseDTO createSalaryProfit(User user) {
        CreateProfitRequestDTO request = new CreateProfitRequestDTO();
        request.setAmount(new BigDecimal("2500.00"));
        request.setDate(LocalDate.of(2026, 7, 1));
        request.setCategory("Salary");
        request.setDescription("Monthly salary");

        givenSignedIn(user);
        when(categoryService.resolveCategoryForTransaction(user, CategoryType.INCOME, null, "Salary"))
                .thenReturn(category(user, "Salary", CategoryType.INCOME));
        when(profitRepository.save(org.mockito.ArgumentMatchers.any(Profit.class)))
                .thenAnswer(invocation -> {
                    Profit profit = invocation.getArgument(0);
                    profit.setId(10L);
                    return profit;
                });

        return profitService.createProfitForCurrentUser(request);
    }

    private ProfitResponseDTO updateProfitToReferralBonus(User user, Profit profit, FinanceCategory category) {
        CreateProfitRequestDTO request = request("300.00", LocalDate.of(2026, 7, 2), "Bonus", category.getId());

        givenOwnedProfit(user, profit);
        when(categoryService.resolveCategoryForTransaction(user, CategoryType.INCOME, category.getId(), "Bonus"))
                .thenReturn(category);

        return profitService.updateProfitForCurrentUser(10L, request);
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

    private FinanceCategory bonusCategory(User user) {
        FinanceCategory category = category(user, "Bonus", CategoryType.INCOME);
        category.setId(4L);
        return category;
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

    // ---- #94: Person, created/edited by, change history

    @Test
    void aNewIncomeIsForTheSignedInUserByDefault() {
        User user = user();

        createSalaryProfit(user);

        verify(profitRepository).save(org.mockito.ArgumentMatchers.argThat(profit ->
                profit.getPerson() == user && profit.getCreatedBy() == user && profit.getCreatedAt() != null));
    }

    @Test
    void aNewIncomeIsInTheHistory() {
        createSalaryProfit(user());

        verify(changeHistoryService).recordCreated(org.mockito.ArgumentMatchers.eq(ChangeEntityType.INCOME),
                org.mockito.ArgumentMatchers.eq(10L), org.mockito.ArgumentMatchers.eq("2026-07-01 · Monthly salary"),
                org.mockito.ArgumentMatchers.anyMap());
    }

    @Test
    void anIncomeEditCanChangeThePerson() {
        User user = user();
        User ana = User.builder().id(2L).name("Ana").accountOwner(user).build();
        when(accountService.requireMember(user, 2L)).thenReturn(ana);
        Profit profit = profit(user);
        FinanceCategory category = bonusCategory(user);
        CreateProfitRequestDTO request = request("300.00", LocalDate.of(2026, 7, 2), "Bonus", category.getId());
        request.setPersonId(2L);
        givenOwnedProfit(user, profit);
        when(categoryService.resolveCategoryForTransaction(user, CategoryType.INCOME, category.getId(), "Bonus"))
                .thenReturn(category);

        profitService.updateProfitForCurrentUser(10L, request);

        assertThat(profit.getPerson()).isSameAs(ana);
    }

    @Test
    void anIncomeEditSaysWhoChangedItAndWhen() {
        User user = user();
        Profit profit = profit(user);

        updateProfitToReferralBonus(user, profit, bonusCategory(user));

        assertThat(profit).matches(edited -> edited.getUpdatedBy() == user && edited.getUpdatedAt() != null);
    }

    @Test
    void anIncomeEditIsInTheHistory() {
        User user = user();

        updateProfitToReferralBonus(user, profit(user), bonusCategory(user));

        verify(changeHistoryService).recordUpdated(org.mockito.ArgumentMatchers.eq(ChangeEntityType.INCOME),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyMap(), org.mockito.ArgumentMatchers.anyMap());
    }

    @Test
    void aDeletedIncomeIsInTheHistory() {
        User user = user();
        givenOwnedProfit(user, profit(user));

        profitService.deleteProfitForCurrentUser(10L);

        verify(changeHistoryService).recordDeleted(org.mockito.ArgumentMatchers.eq(ChangeEntityType.INCOME),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyMap());
    }

    // ---- #101: a retried create returns the income it created (INV-LED-23)

    private static final String REQUEST_ID = "3f1c2a9e-8b7d-4c6e-9a5f-0e1d2c3b4a59";

    @Test
    void aRetriedCreateReturnsTheIncomeItCreated() {
        assertThat(retrySalary().id()).isEqualTo(10L);
    }

    @Test
    void aRetriedCreateSavesNothing() {
        retrySalary();

        verify(profitRepository, org.mockito.Mockito.never()).save(org.mockito.ArgumentMatchers.any(Profit.class));
    }

    @Test
    void aRetriedCreateIsNotLoggedAgain() {
        retrySalary();

        verify(changeHistoryService, org.mockito.Mockito.never()).recordCreated(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    void aNewIncomeKeepsItsClientRequestIdInLowerCase() {
        User user = user();
        givenSignedIn(user);
        when(categoryService.resolveCategoryForTransaction(user, CategoryType.INCOME, null, "Salary"))
                .thenReturn(category(user, "Salary", CategoryType.INCOME));
        when(profitRepository.save(org.mockito.ArgumentMatchers.any(Profit.class))).thenAnswer(invocation -> invocation.getArgument(0));
        CreateProfitRequestDTO request = request();
        request.setClientRequestId("3F1C2A9E-8B7D-4C6E-9A5F-0E1D2C3B4A59");

        profitService.createProfitForCurrentUser(request);

        verify(profitRepository).save(org.mockito.ArgumentMatchers.argThat(profit ->
                REQUEST_ID.equals(profit.getClientRequestId())));
    }

    /** Creates the salary again with a client request id the account already used for income 10. */
    private ProfitResponseDTO retrySalary() {
        User user = user();
        givenSignedIn(user);
        when(profitRepository.findByUserIdAndClientRequestId(1L, REQUEST_ID)).thenReturn(Optional.of(profit(user)));
        CreateProfitRequestDTO request = request();
        request.setClientRequestId(REQUEST_ID);
        return profitService.createProfitForCurrentUser(request);
    }

    /** The signed-in user owns the account, so they are both the data scope and the one making changes. */
    private void givenSignedIn(User user) {
        when(currentUserService.getAccountOwner()).thenReturn(user);
        when(currentUserService.getCurrentUser()).thenReturn(user);
    }
}
