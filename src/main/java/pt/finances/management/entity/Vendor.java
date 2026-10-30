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

/**
 * A shop, supermarket, restaurant or other seller the user buys from.
 * Purchase invoices reference a vendor so prices can later be compared per vendor.
 */
@Entity
@Table(
        name = "VENDOR",
        uniqueConstraints = @UniqueConstraint(
                name = "UK_VENDOR_USER_NAME",
                columnNames = {"USER_ID", "NAME"}
        ),
        indexes = @Index(name = "IDX_VENDOR_USER_NAME", columnList = "USER_ID, NAME")
)
@Getter
@Setter
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
public class Vendor {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 255)
    private String name;

    @Column(length = 9)
    private String nif;

    @Column(length = 255)
    private String location;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "USER_ID", nullable = false)
    private User user;
}
