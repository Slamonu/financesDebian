package pt.finances.management.dto;

import java.math.BigDecimal;

public record InvoiceProductLineResponseDTO(
        Long id,
        String name,
        BigDecimal quantity,
        String unit,
        BigDecimal unitPrice,
        BigDecimal totalPrice,
        String notes
) {
}
