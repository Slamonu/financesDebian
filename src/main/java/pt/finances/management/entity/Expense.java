package pt.finances.management.entity;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToOne;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;

import java.math.BigDecimal;
import java.time.LocalDate;

@Entity
@Getter
@Setter
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
public class Expense {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal amount;

    @Column(nullable = false)
    private LocalDate date;

    /** Null for an expense created from a purchase invoice: its items carry the categories (issue #88). */
    @Column(length = 100)
    private String category;

    @Column(length = 255)
    private String description;

    @Column(columnDefinition = "TEXT")
    private String invoiceReviewMetadata;

    @OneToOne(mappedBy = "expense", fetch = FetchType.LAZY, cascade = CascadeType.REMOVE, orphanRemoval = true)
    private ExpenseInvoiceAttachment invoiceAttachment;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "CATEGORY_ID")
    private FinanceCategory financeCategory;

    /** The purchase invoice this expense was created from, if any; its total sets the amount (issue #87). */
    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "INVOICE_PRODUCT_DOCUMENT_ID", unique = true)
    private InvoiceProductDocument invoiceProductDocument;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "USER_ID", nullable = false)
    private User user;
}
