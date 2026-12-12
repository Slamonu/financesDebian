package pt.finances.management.service;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * The VAT total printed on a purchase invoice (#117, INV-PUR-12): optional, at least 0 (VAT-exempt sales have none),
 * with at most 2 decimals, and never more than the invoice total. Read from the receipt (the fiscal QR code's, when it
 * was read) or typed in when the receipt didn't give it.
 */
final class PurchaseInvoiceVatTotal {

    private PurchaseInvoiceVatTotal() {
    }

    /**
     * @param vatTotal     the VAT total as sent (blank: none)
     * @param invoiceTotal the invoice total already checked, or null when there is none
     * @return the VAT total with 2 decimals, or null when none was sent
     * @throws IllegalArgumentException when it isn't an amount, is negative, has more than 2 decimals or is more than
     *                                  the invoice total (a 400 saying so)
     */
    static BigDecimal parse(String vatTotal, BigDecimal invoiceTotal) {
        if (vatTotal == null || vatTotal.isBlank()) {
            return null;
        }
        BigDecimal vat;
        try {
            vat = new BigDecimal(vatTotal.trim().replace(',', '.'));
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("VAT total must be an amount such as 4.08");
        }
        if (vat.signum() < 0) {
            throw new IllegalArgumentException("VAT total can't be negative");
        }
        if (vat.stripTrailingZeros().scale() > 2) {
            throw new IllegalArgumentException("VAT total can have at most 2 decimal places");
        }
        BigDecimal rounded = vat.setScale(2, RoundingMode.UNNECESSARY);
        if (invoiceTotal != null && rounded.compareTo(invoiceTotal) > 0) {
            throw new IllegalArgumentException("VAT total can't be more than the invoice total (%s)"
                    .formatted(invoiceTotal.setScale(2, RoundingMode.HALF_UP).toPlainString()));
        }
        return rounded;
    }
}
