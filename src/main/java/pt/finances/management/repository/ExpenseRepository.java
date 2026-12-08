package pt.finances.management.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import pt.finances.management.entity.Expense;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface ExpenseRepository extends JpaRepository<Expense, Long> {

    @EntityGraph(attributePaths = {"financeCategory", "financeCategory.parentCategory", "invoiceAttachment", "person", "createdBy", "updatedBy"})
    List<Expense> findAllByUserIdOrderByDateDescIdDesc(Long userId);

    @EntityGraph(attributePaths = {"financeCategory", "financeCategory.parentCategory", "invoiceAttachment", "person", "createdBy", "updatedBy"})
    Optional<Expense> findByIdAndUserId(Long expenseId, Long userId);

    /** The account's expense created by the request with this client request id (#101). */
    @EntityGraph(attributePaths = {"financeCategory", "financeCategory.parentCategory", "invoiceAttachment", "person", "createdBy", "updatedBy"})
    Optional<Expense> findByUserIdAndClientRequestId(Long userId, String clientRequestId);

    boolean existsByUserIdAndCategoryIgnoreCase(Long userId, String category);

    boolean existsByInvoiceProductDocumentId(Long documentId);

    /** Whether the account already has an expense for this person, date and amount (#100, INV-LED-22). */
    boolean existsByUserIdAndPersonIdAndDateAndAmount(Long userId, Long personId, LocalDate date, BigDecimal amount);

    /**
     * The user's expenses that were created from a purchase invoice. Each row: documentId, expenseId.
     */
    @Query("""
            select expense.invoiceProductDocument.id, expense.id
            from Expense expense
            where expense.user.id = :userId and expense.invoiceProductDocument is not null
            """)
    List<Object[]> findInvoiceDocumentLinks(@Param("userId") Long userId);

    boolean existsByUserIdAndFinanceCategoryId(Long userId, Long categoryId);

    @Modifying
    @Query("""
            update Expense expense
            set expense.category = :nextCategory
            where expense.user.id = :userId
              and lower(expense.category) = lower(:previousCategory)
            """)
    int updateCategoryByUserId(Long userId, String previousCategory, String nextCategory);

    @Modifying
    @Query("""
            update Expense expense
            set expense.category = :nextCategory
            where expense.user.id = :userId
              and expense.financeCategory.id = :categoryId
            """)
    int updateCategoryByUserIdAndCategoryId(Long userId, Long categoryId, String nextCategory);
}
