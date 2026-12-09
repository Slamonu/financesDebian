package pt.finances.management.service;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * The lines of a purchase invoice add up to its invoice total (#110, INV-PUR-10).
 * <p>
 * OCR drops lines, misreads amounts and takes VAT summary rows for products; checked against the total printed on the
 * invoice (the fiscal QR code's, when it was read), none of that is saved unnoticed. A difference the owner knows
 * about (a bag charge not listed, a rounding quirk) can still be saved, but only confirmed and with a note saying why.
 */
final class PurchaseInvoiceTotalCheck {

    /** The invoice total to keep (null when none was given) and the note on a confirmed difference (or null). */
    record Result(BigDecimal invoiceTotal, String mismatchNote) {
    }

    static final int MAX_NOTE_LENGTH = 500;
    private static final BigDecimal TOLERANCE = new BigDecimal("0.01");

    private PurchaseInvoiceTotalCheck() {
    }

    /**
     * @param invoiceTotal   the total printed on the invoice, as sent (blank: none, nothing is checked)
     * @param acceptMismatch the owner confirmed that the lines don't add up to it
     * @param mismatchNote   why they don't
     * @param linesTotal     what the lines add up to
     * @throws IllegalArgumentException when the total is malformed, or the lines don't add up to it and the difference
     *                                  isn't confirmed with a note (a 400 saying so)
     */
    static Result check(String invoiceTotal, boolean acceptMismatch, String mismatchNote, BigDecimal linesTotal) {
        BigDecimal total = parse(invoiceTotal);
        if (total == null) {
            return new Result(null, null);
        }
        BigDecimal lines = linesTotal == null ? BigDecimal.ZERO : linesTotal;
        if (lines.subtract(total).abs().compareTo(TOLERANCE) <= 0) {
            return new Result(total, null);
        }
        if (!acceptMismatch) {
            throw new IllegalArgumentException(
                    "The lines add up to %s, but the invoice total is %s. Fix the lines, or confirm the difference and say why."
                            .formatted(plain(lines), plain(total)));
        }
        String note = mismatchNote == null ? "" : mismatchNote.trim();
        if (note.isEmpty()) {
            throw new IllegalArgumentException("Say why the lines don't add up to the invoice total");
        }
        if (note.length() > MAX_NOTE_LENGTH) {
            throw new IllegalArgumentException("The note on the difference must be at most %d characters".formatted(MAX_NOTE_LENGTH));
        }
        return new Result(total, note);
    }

    private static BigDecimal parse(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        BigDecimal total;
        try {
            total = new BigDecimal(value.trim().replace(',', '.'));
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("Invoice total must be an amount such as 19.54");
        }
        if (total.signum() <= 0) {
            throw new IllegalArgumentException("Invoice total must be greater than 0");
        }
        if (total.stripTrailingZeros().scale() > 2) {
            throw new IllegalArgumentException("Invoice total can have at most 2 decimal places");
        }
        return total.setScale(2, RoundingMode.UNNECESSARY);
    }

    private static String plain(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}
