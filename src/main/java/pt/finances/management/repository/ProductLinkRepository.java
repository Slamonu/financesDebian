package pt.finances.management.repository;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import pt.finances.management.entity.ProductLink;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ProductLinkRepository extends JpaRepository<ProductLink, Long> {

    Optional<ProductLink> findByUserIdAndVendorIdAndSourceKey(Long userId, Long vendorId, String sourceKey);

    @EntityGraph(attributePaths = "product")
    List<ProductLink> findByUserIdAndVendorIdAndSourceKeyIn(Long userId, Long vendorId, Collection<String> sourceKeys);
}
