package pt.finances.management.dto;

import java.util.List;

public record AiInvoiceReaderResponseDTO(
        List<AiInvoiceLineItemDTO> items
) {
    public AiInvoiceReaderResponseDTO {
        items = items == null ? List.of() : List.copyOf(items);
    }
}
