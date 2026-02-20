package pt.finances.management.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import pt.finances.management.entity.Finance;

import java.util.List;

public interface FinanceRepository extends JpaRepository<Finance, Long> {

    @Query("SELECT f FROM Finance f ORDER BY f.date ASC")
    List<Finance> findAllFinanceByDateAsc();
}
