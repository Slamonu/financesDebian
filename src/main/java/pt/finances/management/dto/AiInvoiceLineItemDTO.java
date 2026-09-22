package pt.finances.management.dto;

import java.math.BigDecimal;

public record AiInvoiceLineItemDTO(
        String description,
        BigDecimal quantity,
        BigDecimal unitPrice,
        BigDecimal lineTotal,
        BigDecimal vatRate,
        BigDecimal discount,
        String productCode,
        BigDecimal confidence
) {
}
