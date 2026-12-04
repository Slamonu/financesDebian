package pt.finances.management.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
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
import pt.finances.management.enums.CategoryType;

@Entity
@Table(
        name = "FINANCE_CATEGORY",
        uniqueConstraints = @UniqueConstraint(
                name = "UK_FINANCE_CATEGORY_USER_TYPE_NAME",
                columnNames = {"USER_ID", "TYPE", "PARENT_CATEGORY_ID", "NAME"}
        ),
        indexes = @Index(
                name = "IDX_FINANCE_CATEGORY_USER_TYPE_NAME",
                columnList = "USER_ID, TYPE, PARENT_CATEGORY_ID, NAME"
        )
)
@Getter
@Setter
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
public class FinanceCategory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 100)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private CategoryType type;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "USER_ID", nullable = false)
    private User user;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "PARENT_CATEGORY_ID")
    private FinanceCategory parentCategory;

    /** Its records (and its subcategories') are not drawn in the dashboard charts; they still count in the totals. */
    @Column(nullable = false)
    private boolean excludedFromCharts;
}
