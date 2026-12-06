package pt.finances.management.demo;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import pt.finances.management.entity.User;

import java.util.List;

/**
 * Deletes everything in one account (#96), for the demo reset: every row whose account owner is the given user, and
 * the people who joined that account. Only {@link DemoAccountService} calls it, after checking it is the demo account.
 *
 * <p>The order follows the foreign keys. Purchase invoice lines and expense attachments go with their invoice and
 * expense ({@code ON DELETE CASCADE}); the change history has no foreign keys.</p>
 */
@Component
public class DemoDataEraser {

    private static final List<String> DELETES = List.of(
            "delete from ChangeLogEntry c where c.accountOwner = :owner",
            "delete from Expense e where e.user = :owner",
            "delete from Profit p where p.user = :owner",
            "delete from InvoiceProductDocument d where d.user = :owner",
            "delete from Product p where p.user = :owner",
            "delete from Vendor v where v.user = :owner",
            "delete from FinanceCategory c where c.user = :owner and c.parentCategory is not null",
            "delete from FinanceCategory c where c.user = :owner",
            "delete from FinanceUnit u where u.user = :owner",
            "delete from AccountInvite i where i.accountOwner = :owner",
            "delete from User u where u.accountOwner = :owner"
    );

    @PersistenceContext
    private EntityManager entityManager;

    @Transactional
    public void erase(User owner) {
        entityManager.flush();
        for (String delete : DELETES) {
            entityManager.createQuery(delete).setParameter("owner", owner).executeUpdate();
        }
        entityManager.clear();
    }
}
