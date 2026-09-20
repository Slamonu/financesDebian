package pt.finances.management.repository;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import pt.finances.management.entity.InvoiceProductDocument;

import java.util.List;
import java.util.Optional;

public interface InvoiceProductDocumentRepository extends JpaRepository<InvoiceProductDocument, Long> {

    @EntityGraph(attributePaths = "products")
    List<InvoiceProductDocument> findAllByUserIdOrderByUploadedAtDescIdDesc(Long userId);

    @EntityGraph(attributePaths = "products")
    Optional<InvoiceProductDocument> findByIdAndUserId(Long documentId, Long userId);
}
