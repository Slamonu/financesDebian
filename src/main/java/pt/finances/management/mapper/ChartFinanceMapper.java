package pt.finances.management.mapper;

import pt.finances.management.dto.ChartFinanceDTO;
import pt.finances.management.entity.Finance;

public class ChartFinanceMapper {

    public static ChartFinanceDTO financeToDTO(Finance finance) {
            return new ChartFinanceDTO(finance.getAmount().doubleValue(),
                    finance.getDate().toLocalDate(),
                    finance.getType()
            );
    }
}
