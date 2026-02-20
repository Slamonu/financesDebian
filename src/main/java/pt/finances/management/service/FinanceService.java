package pt.finances.management.service;

import org.springframework.stereotype.Service;
import pt.finances.management.exception.ChartFinanceMapperException;
import pt.finances.management.exception.FinanceMapperException;
import pt.finances.management.exception.FinanceRepositoryException;
import pt.finances.management.mapper.ChartFinanceMapper;
import pt.finances.management.dto.ChartFinanceDTO;
import pt.finances.management.dto.RegisterRequestDTO;
import pt.finances.management.entity.Finance;
import pt.finances.management.mapper.FinanceMapper;
import pt.finances.management.repository.FinanceRepository;

import java.util.ArrayList;
import java.util.List;

@Service
public class FinanceService {

    private final FinanceRepository repository;

    public FinanceService(FinanceRepository repository) {
        this.repository = repository;
    }

    private List<Finance> getAllFinanceByDateAsc() {
        return repository.findAllFinanceByDateAsc();
    }

    public List<ChartFinanceDTO> getMainChartDTO() {
        try {
            List<ChartFinanceDTO> chartFinanceDTOs = new ArrayList<>();
            for (Finance finance : getAllFinanceByDateAsc()) {
                chartFinanceDTOs.add(ChartFinanceMapper.financeToDTO(finance));
            }
            return chartFinanceDTOs;
        } catch (ChartFinanceMapperException e) {
            throw new RuntimeException(e.getMessage(), e.getCause());
        }
    }

    public void registerFinance(RegisterRequestDTO registerRequestDTO) throws FinanceMapperException, FinanceRepositoryException {
        //TODO: PROPER LOGGING
        try {
            Finance finance = FinanceMapper.dtoToEntity(registerRequestDTO);
            repository.save(finance);
        } catch (FinanceMapperException e) {
            throw e;
        } catch (Exception e) {
            throw new FinanceRepositoryException(e.getMessage(), e.getCause());
        }
    }
}
