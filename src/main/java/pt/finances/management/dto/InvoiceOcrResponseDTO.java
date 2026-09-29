package pt.finances.management.dto;

public record InvoiceOcrResponseDTO(
        String text
) {
    public InvoiceOcrResponseDTO {
        text = text == null ? "" : text;
    }
}
