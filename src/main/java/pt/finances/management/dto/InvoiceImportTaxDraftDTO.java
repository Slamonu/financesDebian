package pt.finances.management.dto;

import java.math.BigDecimal;

public record InvoiceImportTaxDraftDTO(
        String label,
        BigDecimal rate,
        BigDecimal taxableBase,
        BigDecimal taxAmount,
        double confidence
) {
}
