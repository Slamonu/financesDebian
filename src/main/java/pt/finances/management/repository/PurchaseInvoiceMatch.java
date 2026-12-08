package pt.finances.management.repository;

import java.time.LocalDate;

/** A saved purchase invoice that matches a new one (same file or ATCUD, #17), without its file or lines. */
public record PurchaseInvoiceMatch(Long documentId, String vendorName, LocalDate purchaseDate) {
}
