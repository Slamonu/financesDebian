package pt.finances.management.entity;

import jakarta.persistence.Basic;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "INVOICE_PRODUCT_DOCUMENT")
@Getter
@Setter
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
public class InvoiceProductDocument {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "USER_ID", nullable = false)
    private User user;

    /**
     * Where the products were bought. Required for new documents; nullable for documents saved before vendors existed.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "VENDOR_ID")
    private Vendor vendor;

    /**
     * The date printed on the receipt (not the upload time).
     */
    @Column(name = "PURCHASE_DATE")
    private LocalDate purchaseDate;

    @Column(name = "ORIGINAL_FILENAME", nullable = false, length = 255)
    private String originalFilename;

    @Column(name = "CONTENT_TYPE", nullable = false, length = 100)
    private String contentType;

    @Column(name = "SIZE_BYTES", nullable = false)
    private long sizeBytes;

    @Column(name = "UPLOADED_AT", nullable = false)
    private Instant uploadedAt;

    /** Lower-case hex SHA-256 of {@link #data}; unique per account, so the same file isn't saved twice (#17). */
    @Column(name = "FILE_SHA256", length = 64)
    private String fileSha256;

    /** The invoice's ATCUD, normalised, when known; unique per account (#17). */
    @Column(name = "ATCUD", length = 100)
    private String atcud;

    /** The total printed on the invoice, when known; its lines add up to it unless a difference was confirmed (#110). */
    @Column(name = "INVOICE_TOTAL", precision = 12, scale = 2)
    private BigDecimal invoiceTotal;

    /** Why the lines don't add up to {@link #invoiceTotal}, when the owner confirmed that they don't (#110). */
    @Column(name = "TOTAL_MISMATCH_NOTE", length = 500)
    private String totalMismatchNote;

    /** The VAT total printed on the invoice, when known: at least 0, at most the invoice total (#117). */
    @Column(name = "VAT_TOTAL", precision = 12, scale = 2)
    private BigDecimal vatTotal;

    /** Up to the 20 MB upload limit; only shapes the table Hibernate creates in tests (prod: Flyway BYTEA). */
    @Basic(fetch = FetchType.LAZY)
    @Column(name = "DATA", nullable = false, length = 20 * 1024 * 1024)
    private byte[] data;

    @OrderBy("lineNumber ASC")
    @Builder.Default
    @OneToMany(mappedBy = "document", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<InvoiceProduct> products = new ArrayList<>();
}
