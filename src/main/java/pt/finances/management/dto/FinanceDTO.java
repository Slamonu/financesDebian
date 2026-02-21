package pt.finances.management.dto;

import lombok.Builder;
import lombok.Getter;
import pt.finances.management.enums.FinanceTypeEnum;
import pt.finances.management.enums.PaymentMethodEnum;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Getter
@Builder
public class FinanceDTO {

    private String description;
    private BigDecimal amount;
    private FinanceTypeEnum type; // EXPENSE or INCOME
    private PaymentMethodEnum paymentMethod; //CASH, DEBIT CARD, MEAL CARD
    private LocalDateTime date;
}
