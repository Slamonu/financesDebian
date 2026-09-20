package pt.finances.management.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import pt.finances.management.entity.FinanceUnit;

import java.util.List;
import java.util.Optional;

public interface FinanceUnitRepository extends JpaRepository<FinanceUnit, Long> {

    List<FinanceUnit> findAllByUserIdOrderByNameAsc(Long userId);

    Optional<FinanceUnit> findByIdAndUserId(Long id, Long userId);

    Optional<FinanceUnit> findByUserIdAndNameIgnoreCase(Long userId, String name);
}
