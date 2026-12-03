package pt.finances.management.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import pt.finances.management.entity.InvoiceProduct;

import java.util.Collection;
import java.util.List;

public interface InvoiceProductRepository extends JpaRepository<InvoiceProduct, Long> {

    /**
     * Purchase lines of the user that are linked to a catalog product, newest purchase first.
     * Each row: productId, vendorId, vendorName, purchaseDate, uploadedAt, quantity, unit, unitPrice, totalPrice, discountAmount.
     */
    @Query("""
            select l.product.id, v.id, v.name, d.purchaseDate, d.uploadedAt,
                   l.quantity, l.unit, l.unitPrice, l.totalPrice, l.discountAmount
            from InvoiceProduct l
            join l.document d
            left join d.vendor v
            where d.user.id = :userId and l.product is not null
            order by d.purchaseDate desc nulls last, d.uploadedAt desc, l.id desc
            """)
    List<Object[]> findLinkedPurchaseRows(@Param("userId") Long userId);

    /**
     * Lines of the user's purchase invoices, in invoice line order.
     * Each row: documentId, lineId, productId, name, quantity, unit, unitPrice, discountAmount, totalPrice, notes,
     * then the linked product's categoryId, parentCategoryId, categoryName and parentCategoryName (null when unlinked).
     */
    @Query("""
            select d.id, l.id, p.id, l.name, l.quantity, l.unit, l.unitPrice, l.discountAmount, l.totalPrice, l.notes,
                   c.id, pc.id, c.name, pc.name
            from InvoiceProduct l
            join l.document d
            left join l.product p
            left join p.category c
            left join c.parentCategory pc
            where d.user.id = :userId and d.id in :documentIds
            order by d.id, l.lineNumber
            """)
    List<Object[]> findLinesOfDocuments(@Param("userId") Long userId, @Param("documentIds") Collection<Long> documentIds);
}
