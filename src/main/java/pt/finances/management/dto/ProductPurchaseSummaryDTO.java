package pt.finances.management.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Where and for how much a catalog product was last bought at one vendor.
 * {@code lastPricePaidPerUnit} is the line total (after discount) divided by the quantity.
 */
public record ProductPurchaseSummaryDTO(
        Long vendorId,
        String vendorName,
        long purchaseCount,
        LocalDate lastPurchaseDate,
        BigDecimal lastUnitPrice,
        BigDecimal lastPricePaidPerUnit,
        String unit
) {
}
