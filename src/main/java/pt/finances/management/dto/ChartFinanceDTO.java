package pt.finances.management.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.math.BigDecimal;
import java.time.LocalDate;

@Getter
@AllArgsConstructor
public class ChartFinanceDTO {

    private BigDecimal amount;
    private LocalDate date;
}
