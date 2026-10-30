package pt.finances.management.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import pt.finances.management.entity.Vendor;

import java.util.List;
import java.util.Optional;

public interface VendorRepository extends JpaRepository<Vendor, Long> {

    List<Vendor> findAllByUserIdOrderByNameAsc(Long userId);

    Optional<Vendor> findByIdAndUserId(Long id, Long userId);

    Optional<Vendor> findByUserIdAndNameIgnoreCase(Long userId, String name);
}
