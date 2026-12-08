package pt.finances.management.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.EntityGraph;
import pt.finances.management.entity.Profit;

import java.util.List;
import java.util.Optional;

public interface ProfitRepository extends JpaRepository<Profit, Long> {

    @EntityGraph(attributePaths = {"financeCategory", "financeCategory.parentCategory", "person", "createdBy", "updatedBy"})
    List<Profit> findAllByUserIdOrderByDateDescIdDesc(Long userId);

    @EntityGraph(attributePaths = {"financeCategory", "financeCategory.parentCategory", "person", "createdBy", "updatedBy"})
    Optional<Profit> findByIdAndUserId(Long profitId, Long userId);

    /** The account's income created by the request with this client request id (#101). */
    @EntityGraph(attributePaths = {"financeCategory", "financeCategory.parentCategory", "person", "createdBy", "updatedBy"})
    Optional<Profit> findByUserIdAndClientRequestId(Long userId, String clientRequestId);

    boolean existsByUserIdAndFinanceCategoryId(Long userId, Long categoryId);
}
