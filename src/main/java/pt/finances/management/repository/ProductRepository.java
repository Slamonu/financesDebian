package pt.finances.management.repository;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import pt.finances.management.entity.Product;

import java.util.List;
import java.util.Optional;

public interface ProductRepository extends JpaRepository<Product, Long> {

    @EntityGraph(attributePaths = {"category", "category.parentCategory", "unit"})
    List<Product> findAllByUserIdOrderByNameAsc(Long userId);

    @EntityGraph(attributePaths = {"category", "category.parentCategory", "unit"})
    Optional<Product> findByIdAndUserId(Long id, Long userId);

    Optional<Product> findByUserIdAndNameIgnoreCase(Long userId, String name);

    boolean existsByUserIdAndCategoryId(Long userId, Long categoryId);

    boolean existsByUserIdAndUnitId(Long userId, Long unitId);
}
