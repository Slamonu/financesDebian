package pt.finances.management.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Getter;
import lombok.Setter;
import pt.finances.management.enums.FinanceTypeEnum;
import pt.finances.management.enums.PaymentMethodEnum;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Getter
@Setter
public class RegisterRequestDTO {

    private FinanceTypeEnum type;
    private BigDecimal amount;
    @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss")
    private LocalDateTime date;
    private PaymentMethodEnum paymentMethod;
    private String note;
}
