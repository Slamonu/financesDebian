package pt.finances.management.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;
import org.springframework.format.annotation.DateTimeFormat;
import pt.finances.management.enums.FinanceTypeEnum;
import pt.finances.management.enums.PaymentMethodEnum;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Getter
@Setter
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
public class Finance {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String description;
    @Column(name = "AMMOUNT")
    private BigDecimal amount;

    @DateTimeFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss")
    private LocalDateTime date;

    @Column(name = "TYPE_ID")
    private FinanceTypeEnum type; // EXPENSE or INCOME
    @Column(name = "PAYMENT_METHOD")
    private PaymentMethodEnum paymentMethod; //CASH, DEBIT CARD, MEAL CARD

    public Finance(String description, BigDecimal amount, LocalDateTime  date, FinanceTypeEnum type, PaymentMethodEnum paymentMethod) {
        this.description = description;
        this.amount = amount;
        this.date = date;
        this.type = type;
        this.paymentMethod = paymentMethod;
    }
}
