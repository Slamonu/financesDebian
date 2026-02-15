package pt.finances.management.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;
import pt.finances.management.enums.FinanceTypeEnum;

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
    private double amount;
    private LocalDateTime date;

    @Column(name = "TYPE_ID")
    private FinanceTypeEnum type; // EXPENSE or INCOME

    public Finance(String description, double amount, LocalDateTime  date, FinanceTypeEnum type) {
        this.description = description;
        this.amount = amount;
        this.date = date;
        this.type = type;
    }
}
