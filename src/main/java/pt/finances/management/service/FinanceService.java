package pt.finances.management.service;

import org.springframework.stereotype.Service;
import pt.finances.management.dto.FinanceDTO;
import pt.finances.management.mapper.ChartFinanceMapper;
import pt.finances.management.dto.ChartFinanceDTO;
import pt.finances.management.dto.RegisterRequestDTO;
import pt.finances.management.entity.Finance;
import pt.finances.management.mapper.FinanceMapper;
import pt.finances.management.repository.FinanceRepository;

import java.util.List;

@Service
public class FinanceService {

    private final FinanceRepository financeRepository;

    public FinanceService(FinanceRepository repository) {
        this.financeRepository = repository;
    }

    private List<Finance> getAllFinanceByDateAsc() {
        return financeRepository.findAllFinanceByDateAsc();
    }

    public List<ChartFinanceDTO> getMainChartDTO() {
        return getAllFinanceByDateAsc().stream().map(ChartFinanceMapper::financeToDTO).toList();
    }

    public void registerFinance(RegisterRequestDTO registerRequestDTO) {
        Finance finance = FinanceMapper.dtoToEntity(registerRequestDTO);
        financeRepository.save(finance);
    }

    public List<FinanceDTO> getFinances() {
        return financeRepository.findAllFinanceByDateAsc()
                .stream().map(FinanceMapper::entityToDTO)
                .toList();
    }
}
