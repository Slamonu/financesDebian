package pt.finances.management.dto;

import java.math.BigDecimal;

public record InvoiceProductLineResponseDTO(
        Long id,
        Long productId,
        String name,
        BigDecimal quantity,
        String unit,
        BigDecimal unitPrice,
        BigDecimal discountAmount,
        BigDecimal totalPrice,
        String notes
) {
}
