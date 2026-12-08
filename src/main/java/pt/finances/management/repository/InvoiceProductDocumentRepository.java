package pt.finances.management.repository;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import pt.finances.management.entity.InvoiceProductDocument;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface InvoiceProductDocumentRepository extends JpaRepository<InvoiceProductDocument, Long> {

    @EntityGraph(attributePaths = {"products", "vendor"})
    List<InvoiceProductDocument> findAllByUserIdOrderByUploadedAtDescIdDesc(Long userId);

    @EntityGraph(attributePaths = {"products", "vendor"})
    Optional<InvoiceProductDocument> findByIdAndUserId(Long documentId, Long userId);

    long countByVendorId(Long vendorId);

    /**
     * Header fields of the user's purchase invoices, without loading the stored file.
     * Each row: documentId, vendorName, purchaseDate, originalFilename.
     */
    @Query("""
            select d.id, v.name, d.purchaseDate, d.originalFilename
            from InvoiceProductDocument d
            left join d.vendor v
            where d.user.id = :userId and d.id in :documentIds
            """)
    List<Object[]> findHeaders(@Param("userId") Long userId, @Param("documentIds") Collection<Long> documentIds);

    /** The user's purchase invoices saved from a file with this SHA-256 (#17), oldest first, without their files. */
    @Query("""
            select new pt.finances.management.repository.PurchaseInvoiceMatch(d.id, v.name, d.purchaseDate)
            from InvoiceProductDocument d
            left join d.vendor v
            where d.user.id = :userId and d.fileSha256 = :fileSha256
            order by d.id
            """)
    List<PurchaseInvoiceMatch> findSavedWithFile(@Param("userId") Long userId, @Param("fileSha256") String fileSha256);

    /** The user's purchase invoices with this ATCUD (#17), oldest first, without their files. */
    @Query("""
            select new pt.finances.management.repository.PurchaseInvoiceMatch(d.id, v.name, d.purchaseDate)
            from InvoiceProductDocument d
            left join d.vendor v
            where d.user.id = :userId and d.atcud = :atcud
            order by d.id
            """)
    List<PurchaseInvoiceMatch> findSavedWithAtcud(@Param("userId") Long userId, @Param("atcud") String atcud);

    @Query("select d.vendor.id, count(d) from InvoiceProductDocument d where d.user.id = :userId and d.vendor is not null group by d.vendor.id")
    List<Object[]> countDocumentsByVendor(@Param("userId") Long userId);
}
