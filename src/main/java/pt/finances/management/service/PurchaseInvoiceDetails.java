package pt.finances.management.service;

import org.springframework.stereotype.Component;
import pt.finances.management.dto.ExpenseInvoiceDTO;
import pt.finances.management.dto.InvoiceProductLineResponseDTO;
import pt.finances.management.repository.InvoiceProductDocumentRepository;
import pt.finances.management.repository.InvoiceProductRepository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Reads the header and lines of a user's purchase invoices for display on expenses (issue #87).
 * Uses projections, so the stored invoice file is never loaded.
 */
@Component
public class PurchaseInvoiceDetails {

    private final InvoiceProductDocumentRepository documentRepository;
    private final InvoiceProductRepository lineRepository;

    public PurchaseInvoiceDetails(InvoiceProductDocumentRepository documentRepository,
                                  InvoiceProductRepository lineRepository) {
        this.documentRepository = documentRepository;
        this.lineRepository = lineRepository;
    }

    /**
     * Detail of each of the given purchase invoices that belongs to the user, keyed by document id.
     * Ids of other users' invoices, or of invoices that don't exist, are simply absent from the result.
     */
    public Map<Long, ExpenseInvoiceDTO> load(Long userId, Collection<Long> documentIds) {
        if (documentIds == null || documentIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, List<InvoiceProductLineResponseDTO>> linesByDocument = new HashMap<>();
        for (Object[] row : lineRepository.findLinesOfDocuments(userId, documentIds)) {
            linesByDocument.computeIfAbsent((Long) row[0], id -> new ArrayList<>()).add(new InvoiceProductLineResponseDTO(
                    (Long) row[1],
                    (Long) row[2],
                    (String) row[3],
                    (BigDecimal) row[4],
                    (String) row[5],
                    (BigDecimal) row[6],
                    (BigDecimal) row[7],
                    (BigDecimal) row[8],
                    (String) row[9]
            ));
        }
        Map<Long, ExpenseInvoiceDTO> invoices = new HashMap<>();
        for (Object[] row : documentRepository.findHeaders(userId, documentIds)) {
            Long documentId = (Long) row[0];
            List<InvoiceProductLineResponseDTO> lines = List.copyOf(linesByDocument.getOrDefault(documentId, List.of()));
            invoices.put(documentId, new ExpenseInvoiceDTO(
                    documentId,
                    (String) row[1],
                    (LocalDate) row[2],
                    (String) row[3],
                    total(lines),
                    lines
            ));
        }
        return invoices;
    }

    /** Sum of the line totals, to the cent. */
    static BigDecimal total(List<InvoiceProductLineResponseDTO> lines) {
        return lines.stream()
                .map(InvoiceProductLineResponseDTO::totalPrice)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2, RoundingMode.HALF_UP);
    }
}
