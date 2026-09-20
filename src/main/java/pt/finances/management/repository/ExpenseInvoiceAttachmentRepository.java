package pt.finances.management.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import pt.finances.management.entity.ExpenseInvoiceAttachment;

import java.util.Optional;

public interface ExpenseInvoiceAttachmentRepository extends JpaRepository<ExpenseInvoiceAttachment, Long> {

    Optional<ExpenseInvoiceAttachment> findByExpenseIdAndExpenseUserId(Long expenseId, Long userId);

    boolean existsByExpenseIdAndExpenseUserId(Long expenseId, Long userId);
}
