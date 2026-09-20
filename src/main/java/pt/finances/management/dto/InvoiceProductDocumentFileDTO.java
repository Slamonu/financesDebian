package pt.finances.management.dto;

public record InvoiceProductDocumentFileDTO(
        String filename,
        String contentType,
        long sizeBytes,
        byte[] data
) {
}
