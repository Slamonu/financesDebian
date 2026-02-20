package pt.finances.management.mapper;

import pt.finances.management.dto.ChartFinanceDTO;
import pt.finances.management.entity.Finance;
import pt.finances.management.exception.ChartFinanceMapperException;

public class ChartFinanceMapper {

    public static ChartFinanceDTO financeToDTO(Finance finance) throws ChartFinanceMapperException {
        try {
            return new ChartFinanceDTO(finance.getAmount().doubleValue(),
                    finance.getDate().toLocalDate(),
                    finance.getType()
            );
        } catch (Exception e) {
            throw new ChartFinanceMapperException(e.getMessage(), e.getCause());
        }
    }
}
