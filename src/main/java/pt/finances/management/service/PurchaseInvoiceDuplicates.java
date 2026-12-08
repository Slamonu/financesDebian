package pt.finances.management.service;

import org.springframework.stereotype.Service;
import pt.finances.management.dto.DuplicatePurchaseInvoiceDTO;
import pt.finances.management.exception.ConflictException;
import pt.finances.management.repository.InvoiceProductDocumentRepository;
import pt.finances.management.repository.PurchaseInvoiceMatch;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Finds the saved purchase invoice of an account that a new one duplicates: the same file (INV-PUR-8) or the same
 * ATCUD (INV-PUR-9), #17. The database's unique constraints back this up.
 */
@Service
public class PurchaseInvoiceDuplicates {

    public static final String SAME_FILE = "SAME_FILE";
    public static final String SAME_ATCUD = "SAME_ATCUD";

    private final InvoiceProductDocumentRepository documentRepository;

    public PurchaseInvoiceDuplicates(InvoiceProductDocumentRepository documentRepository) {
        this.documentRepository = documentRepository;
    }

    /**
     * The account's saved purchase invoice with the same file or, failing that, the same ATCUD. Either may be null.
     */
    public Optional<DuplicatePurchaseInvoiceDTO> find(Long userId, String fileSha256, String atcud) {
        if (fileSha256 != null) {
            Optional<DuplicatePurchaseInvoiceDTO> sameFile = first(documentRepository.findSavedWithFile(userId, fileSha256), SAME_FILE);
            if (sameFile.isPresent()) {
                return sameFile;
            }
        }
        if (atcud != null) {
            return first(documentRepository.findSavedWithAtcud(userId, atcud), SAME_ATCUD);
        }
        return Optional.empty();
    }

    /** @throws ConflictException naming the saved purchase invoice, when the new one duplicates it */
    public void rejectDuplicate(Long userId, String fileSha256, String atcud) {
        find(userId, fileSha256, atcud).ifPresent(duplicate -> {
            throw new ConflictException(SAME_FILE.equals(duplicate.reason())
                    ? "This file was already saved as a purchase invoice (" + describe(duplicate) + ")"
                    : "A purchase invoice with ATCUD " + atcud + " was already saved (" + describe(duplicate) + ")");
        });
    }

    private static Optional<DuplicatePurchaseInvoiceDTO> first(List<PurchaseInvoiceMatch> matches, String reason) {
        return matches.stream()
                .findFirst()
                .map(match -> new DuplicatePurchaseInvoiceDTO(match.documentId(), match.vendorName(), match.purchaseDate(), reason));
    }

    /** "Vendor, date", whichever of the two is known, or "#id" when neither is. */
    private static String describe(DuplicatePurchaseInvoiceDTO duplicate) {
        String known = Stream.<Object>of(duplicate.vendorName(), duplicate.purchaseDate())
                .filter(Objects::nonNull)
                .map(Object::toString)
                .collect(Collectors.joining(", "));
        return known.isEmpty() ? "#" + duplicate.documentId() : known;
    }
}
