package pt.finances.management.service;

import org.springframework.stereotype.Service;
import pt.finances.management.exception.FinanceMapperException;
import pt.finances.management.exception.FinanceRepositoryException;
import pt.finances.management.mapper.ChartFinanceMapper;
import pt.finances.management.dto.ChartFinanceDTO;
import pt.finances.management.dto.RegisterRequestDTO;
import pt.finances.management.entity.Finance;
import pt.finances.management.mapper.FinanceMapper;
import pt.finances.management.repository.FinanceRepository;

import java.util.List;

@Service
public class FinanceService {

    private final FinanceRepository repository;
    private final FinanceMapper mapper;

    public FinanceService(FinanceRepository repository, FinanceMapper mapper) {
        this.repository = repository;
        this.mapper = mapper;
    }

    private List<Finance> getAll() {
        return repository.findAll();
    }

    public List<ChartFinanceDTO> getMainChartDTO() {
        return getAll().stream().map(ChartFinanceMapper::financeToDTO).toList();
    }

    public void registerFinance(RegisterRequestDTO registerRequestDTO) throws FinanceMapperException, FinanceRepositoryException {
        //TODO: PROPER LOGGING
        try {
            Finance finance = mapper.dtoToEntity(registerRequestDTO);
            repository.save(finance);
        } catch (FinanceMapperException e) {
            throw e;
        }catch (Exception e) {
            throw new FinanceRepositoryException(e.getMessage(), e.getCause());
        }
    }
}
