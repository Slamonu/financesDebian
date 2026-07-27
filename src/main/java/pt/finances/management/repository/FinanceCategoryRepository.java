package pt.finances.management.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.EntityGraph;
import pt.finances.management.entity.FinanceCategory;
import pt.finances.management.enums.CategoryType;

import java.util.List;
import java.util.Optional;

public interface FinanceCategoryRepository extends JpaRepository<FinanceCategory, Long> {

    @EntityGraph(attributePaths = "parentCategory")
    List<FinanceCategory> findAllByUserIdOrderByTypeAscParentCategoryIdAscNameAsc(Long userId);

    @EntityGraph(attributePaths = "parentCategory")
    List<FinanceCategory> findAllByUserIdAndTypeOrderByParentCategoryIdAscNameAsc(Long userId, CategoryType type);

    List<FinanceCategory> findAllByUserIdAndTypeAndParentCategoryIsNullOrderByNameAsc(Long userId, CategoryType type);

    Optional<FinanceCategory> findByIdAndUserId(Long id, Long userId);

    Optional<FinanceCategory> findByUserIdAndTypeAndParentCategoryIsNullAndNameIgnoreCase(
            Long userId,
            CategoryType type,
            String name
    );

    Optional<FinanceCategory> findByUserIdAndTypeAndParentCategoryIdAndNameIgnoreCase(
            Long userId,
            CategoryType type,
            Long parentCategoryId,
            String name
    );

    boolean existsByParentCategoryId(Long parentCategoryId);
}
