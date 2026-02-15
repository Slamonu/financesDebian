package pt.finances.management.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import pt.finances.management.entity.Finance;

public interface FinanceRepository extends JpaRepository<Finance, Long> {
}
