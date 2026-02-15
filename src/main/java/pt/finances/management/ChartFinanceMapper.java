package pt.finances.management;

import pt.finances.management.dto.ChartFinanceDTO;
import pt.finances.management.entity.Finance;

public class ChartFinanceMapper {

    public static ChartFinanceDTO financeToDTO(Finance finance) {
        return new ChartFinanceDTO(finance.getAmount(), finance.getDate().toLocalDate());
    }
}
