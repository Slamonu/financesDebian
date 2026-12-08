package pt.finances.management.repository;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import pt.finances.management.entity.Expense;
import pt.finances.management.entity.FinanceCategory;
import pt.finances.management.entity.Profit;
import pt.finances.management.entity.User;
import pt.finances.management.enums.CategoryType;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest(properties = "spring.datasource.url=jdbc:h2:mem:repository-tests")
class ExpenseProfitRepositoryTests {

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private ExpenseRepository expenseRepository;

    @Autowired
    private ProfitRepository profitRepository;

    @Autowired
    private FinanceCategoryRepository categoryRepository;

    @Test
    void expenseQueryIsScopedToUserAndOrderedByDateThenIdDescending() {
        User user = userRepository.save(user("repository-current@example.com"));
        User otherUser = userRepository.save(user("repository-other@example.com"));

        Expense older = expenseRepository.save(expense("Older", "10.00", LocalDate.of(2026, 7, 1), user));
        Expense newer = expenseRepository.save(expense("Newer", "20.00", LocalDate.of(2026, 7, 2), user));
        expenseRepository.save(expense("Other", "30.00", LocalDate.of(2026, 7, 3), otherUser));

        assertThat(expenseRepository.findAllByUserIdOrderByDateDescIdDesc(user.getId()))
                .extracting(Expense::getId)
                .containsExactly(newer.getId(), older.getId());
        assertThat(expenseRepository.findByIdAndUserId(newer.getId(), user.getId())).isPresent();
        assertThat(expenseRepository.findByIdAndUserId(newer.getId(), otherUser.getId())).isEmpty();
    }

    @Test
    void profitQueriesAreScopedToUser() {
        User user = userRepository.save(user("profit-current@example.com"));
        User otherUser = userRepository.save(user("profit-other@example.com"));

        Profit owned = profitRepository.save(profit("Salary", "2500.00", LocalDate.of(2026, 7, 1), user));
        Profit other = profitRepository.save(profit("Bonus", "100.00", LocalDate.of(2026, 7, 2), otherUser));

        assertThat(profitRepository.findAllByUserIdOrderByDateDescIdDesc(user.getId()))
                .extracting(Profit::getId)
                .containsExactly(owned.getId());
        assertThat(profitRepository.findByIdAndUserId(owned.getId(), user.getId())).isPresent();
        assertThat(profitRepository.findByIdAndUserId(other.getId(), user.getId())).isEmpty();
    }

    private User user(String email) {
        return User.builder()
                .email(email)
                .password("{noop}password")
                .name(email)
                .build();
    }

    private Expense expense(String category, String amount, LocalDate date, User user) {
        return Expense.builder()
                .amount(new BigDecimal(amount))
                .date(date)
                .financeCategory(category(category, CategoryType.EXPENSE, user))
                .user(user)
                .person(user)
                .createdBy(user)
                .build();
    }

    private Profit profit(String category, String amount, LocalDate date, User user) {
        return Profit.builder()
                .amount(new BigDecimal(amount))
                .date(date)
                .financeCategory(category(category, CategoryType.INCOME, user))
                .user(user)
                .person(user)
                .createdBy(user)
                .build();
    }

    /** Transactions reference their category by id (#52). */
    private FinanceCategory category(String name, CategoryType type, User user) {
        return categoryRepository.save(FinanceCategory.builder().name(name).type(type).user(user).build());
    }
}
