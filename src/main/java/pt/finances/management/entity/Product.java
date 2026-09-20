package pt.finances.management.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;

import java.math.BigDecimal;

@Entity
@Table(
        name = "PRODUCT",
        uniqueConstraints = @UniqueConstraint(
                name = "UK_PRODUCT_USER_NAME",
                columnNames = {"USER_ID", "NAME"}
        ),
        indexes = {
                @Index(name = "IDX_PRODUCT_USER_NAME", columnList = "USER_ID, NAME"),
                @Index(name = "IDX_PRODUCT_USER_CATEGORY", columnList = "USER_ID, CATEGORY_ID"),
                @Index(name = "IDX_PRODUCT_USER_UNIT", columnList = "USER_ID, UNIT_ID")
        }
)
@Getter
@Setter
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
public class Product {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 255)
    private String name;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "CATEGORY_ID", nullable = false)
    private FinanceCategory category;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "UNIT_ID", nullable = false)
    private FinanceUnit unit;

    @Column(name = "DEFAULT_UNIT_PRICE", precision = 19, scale = 4)
    private BigDecimal defaultUnitPrice;

    @Column(length = 255)
    private String notes;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "USER_ID", nullable = false)
    private User user;
}
