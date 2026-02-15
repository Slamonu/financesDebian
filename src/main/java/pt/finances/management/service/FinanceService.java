package pt.finances.management.service;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import pt.finances.management.ChartFinanceMapper;
import pt.finances.management.dto.ChartFinanceDTO;
import pt.finances.management.entity.Finance;
import pt.finances.management.repository.FinanceRepository;

import java.util.List;

@Service
public class FinanceService {

    private final FinanceRepository repository;

    public FinanceService(FinanceRepository repository) {
        this.repository = repository;
    }

    private List<Finance> getAll() {
        return repository.findAll();
    }

    public List<ChartFinanceDTO> getMainChartDTO() {
        return getAll().stream().map(ChartFinanceMapper::financeToDTO).toList();
    }
}
