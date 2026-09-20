package pt.finances.management.dto;

public record InvoiceAttachmentDTO(
        String filename,
        String contentType,
        long sizeBytes,
        byte[] data
) {
}
