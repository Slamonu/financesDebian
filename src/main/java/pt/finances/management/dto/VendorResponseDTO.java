package pt.finances.management.dto;

public record VendorResponseDTO(
        Long id,
        String name,
        String nif,
        String location,
        long purchaseInvoiceCount
) {
}
