package pt.finances.management.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

import java.time.Instant;

/**
 * "This line text, at this vendor, is that catalog product" (#111, INV-PUR-11): remembered when a purchase invoice is
 * saved, and only ever offered as a suggestion on the next import draft from the same vendor.
 */
@Entity
@Table(
        name = "PRODUCT_LINK",
        uniqueConstraints = @UniqueConstraint(
                name = "UK_PRODUCT_LINK_USER_VENDOR_SOURCE",
                columnNames = {"USER_ID", "VENDOR_ID", "SOURCE_KEY"}
        )
)
@Getter
@Setter
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
public class ProductLink {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "USER_ID", nullable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private User user;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "VENDOR_ID", nullable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private Vendor vendor;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "PRODUCT_ID", nullable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private Product product;

    /** The line text as {@code ProductLinkKeys} normalises it. */
    @Column(name = "SOURCE_KEY", nullable = false, length = 255)
    private String sourceKey;

    @Column(name = "UPDATED_AT", nullable = false)
    private Instant updatedAt;
}
