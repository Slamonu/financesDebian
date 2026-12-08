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
import java.time.Instant;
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

    /** The account member this record is for; defaults to whoever records it (#94, INV-LED-20). */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "PERSON_ID", nullable = false)
    private User person;

    /** The member who recorded it (#94, INV-LED-21). */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "CREATED_BY_USER_ID", nullable = false)
    private User createdBy;

    /** When it was recorded; null for records from before #94. */
    private Instant createdAt;

    /** The member who last changed it, or null if it was never changed. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "UPDATED_BY_USER_ID")
    private User updatedBy;

    private Instant updatedAt;

    /** The UUID the client made for the create, in lower case; unique per account (#101, INV-LED-23). */
    @Column(name = "CLIENT_REQUEST_ID", length = 36)
    private String clientRequestId;
}
