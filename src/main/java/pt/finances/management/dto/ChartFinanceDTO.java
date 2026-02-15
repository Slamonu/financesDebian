package pt.finances.management.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.time.LocalDate;

@Getter
@AllArgsConstructor
public class ChartFinanceDTO {

    private double amount;
    private LocalDate date;
}
