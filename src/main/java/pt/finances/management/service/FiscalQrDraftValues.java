package pt.finances.management.service;

import pt.finances.management.dto.InvoiceImportDraftDTO;
import pt.finances.management.invoice.processing.FiscalExtractionResult;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Puts the values of the invoice's fiscal QR code into an import draft (#109, INV-CAP-14).
 * <p>
 * The QR code is written by the certified invoicing software, so its values are exact, while OCR misreads digits.
 * Whenever the QR code could be read, its issuer NIF, customer NIF, invoice number, date, ATCUD, VAT total and total
 * replace what OCR read, and every value where OCR read something else is reported as a warning. When it couldn't be
 * read, the draft says so: every header value then comes from OCR and needs checking.
 */
final class FiscalQrDraftValues {

    static final String TAKEN_FROM_QR = "Header values were taken from the invoice's fiscal QR code.";
    static final String NO_QR = "No fiscal QR code could be read: every header value comes from OCR, so check them against the invoice.";
    /* The NIF the AT uses for a final consumer who gave none; it says nothing about who the customer is. */
    private static final String FINAL_CONSUMER_NIF = "999999990";

    private FiscalQrDraftValues() {
    }

    /** The draft with the QR code's values; unchanged when the QR code wasn't looked for ({@code fiscal} null). */
    static InvoiceImportDraftDTO apply(InvoiceImportDraftDTO draft, FiscalExtractionResult fiscal) {
        if (fiscal == null) {
            return draft;
        }
        List<String> warnings = new ArrayList<>(draft.warnings());
        if (!"DECODED".equals(fiscal.qrStatus())) {
            warnings.add(NO_QR);
            return draft.withFiscalValues(draft.merchantNif(), draft.customerNif(), draft.invoiceNumber(),
                    draft.invoiceDate(), draft.subtotal(), draft.taxTotal(), draft.total(), draft.atcud(), warnings);
        }

        warnings.add(TAKEN_FROM_QR);
        String merchantNif = text("Merchant NIF", draft.merchantNif(), fiscal.merchantNif(), warnings);
        String customerNif = FINAL_CONSUMER_NIF.equals(trim(fiscal.customerNif()))
                ? draft.customerNif()
                : text("Customer NIF", draft.customerNif(), fiscal.customerNif(), warnings);
        String invoiceNumber = text("Invoice number", draft.invoiceNumber(), fiscal.documentNumber(), warnings);
        String invoiceDate = text("Invoice date", draft.invoiceDate(), fiscal.documentDate(), warnings);
        String atcud = text("ATCUD", draft.atcud(), PurchaseInvoiceFingerprints.atcudOrNull(fiscal.atcud()), warnings);
        BigDecimal qrSubtotal = fiscal.total() == null || fiscal.vatTotal() == null
                ? null
                : fiscal.total().subtract(fiscal.vatTotal());
        BigDecimal subtotal = money("Subtotal", draft.subtotal(), qrSubtotal, warnings);
        BigDecimal taxTotal = money("VAT", draft.taxTotal(), fiscal.vatTotal(), warnings);
        BigDecimal total = money("Total", draft.total(), fiscal.total(), warnings);
        return draft.withFiscalValues(merchantNif, customerNif, invoiceNumber, invoiceDate, subtotal, taxTotal, total,
                atcud, warnings);
    }

    private static String text(String label, String ocr, String qr, List<String> warnings) {
        String qrValue = trim(qr);
        if (qrValue == null) {
            return ocr;
        }
        String ocrValue = trim(ocr);
        if (ocrValue != null && !comparable(ocrValue).equals(comparable(qrValue))) {
            warnings.add(differs(label, ocrValue, qrValue));
        }
        return qrValue;
    }

    private static BigDecimal money(String label, BigDecimal ocr, BigDecimal qr, List<String> warnings) {
        if (qr == null) {
            return ocr;
        }
        if (ocr != null && ocr.compareTo(qr) != 0) {
            warnings.add(differs(label, plain(ocr), plain(qr)));
        }
        return qr;
    }

    private static String differs(String label, String ocr, String qr) {
        return "%s: OCR read %s, the fiscal QR code says %s. The QR code value is used.".formatted(label, ocr, qr);
    }

    private static String plain(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    /* Spacing and letter case don't make two invoice numbers different. */
    private static String comparable(String value) {
        return value.replaceAll("\\s+", " ").toUpperCase(Locale.ROOT);
    }

    private static String trim(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
