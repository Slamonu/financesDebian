package pt.finances.management.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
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

    boolean existsByUserIdAndCategoryIgnoreCase(Long userId, String category);

    boolean existsByUserIdAndFinanceCategoryId(Long userId, Long categoryId);

    @Modifying
    @Query("""
            update Profit profit
            set profit.category = :nextCategory
            where profit.user.id = :userId
              and lower(profit.category) = lower(:previousCategory)
            """)
    int updateCategoryByUserId(Long userId, String previousCategory, String nextCategory);

    @Modifying
    @Query("""
            update Profit profit
            set profit.category = :nextCategory
            where profit.user.id = :userId
              and profit.financeCategory.id = :categoryId
            """)
    int updateCategoryByUserIdAndCategoryId(Long userId, Long categoryId, String nextCategory);
}
