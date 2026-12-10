package pt.finances.management.benchmark;

import pt.finances.management.dto.InvoiceImportDraftDTO;
import pt.finances.management.dto.InvoiceImportLineItemDraftDTO;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;

/** Small drafts and saved invoices for the draft benchmark's tests (#22). */
final class DraftAccuracyFixtures {

    static final String QR_READ = "Header values were taken from the invoice's fiscal QR code.";

    private DraftAccuracyFixtures() {
    }

    static GroundTruthLine saved(String name, String quantity, String unitPrice, String total) {
        return new GroundTruthLine(name, money(quantity), "un.", money(unitPrice), null, money(total));
    }

    static GroundTruthInvoice savedInvoice(String vendorNif, String date, GroundTruthLine... lines) {
        return new GroundTruthInvoice(1L, "abc", "receipt.pdf", date, null, null, "Mercadona Paços de Ferreira", vendorNif,
                Arrays.asList(lines));
    }

    static InvoiceImportLineItemDraftDTO line(String text, String quantity, String unitPrice, String finalAmount) {
        return new InvoiceImportLineItemDraftDTO(text, text, null, money(quantity), null, money(unitPrice), null, null,
                money(finalAmount), null, 0.9, false, List.of());
    }

    static InvoiceImportDraftDTO draft(String nif, String date, String total, List<String> warnings,
                                       InvoiceImportLineItemDraftDTO... lines) {
        return new InvoiceImportDraftDTO("receipt.pdf", "application/pdf", "OCR", "MERCADONA", nif, null, null, null, date,
                null, "EUR", null, null, null, money(total), null, List.of(), Arrays.asList(lines), true, List.of(),
                List.of(), warnings, 0.5, "", null, null);
    }

    static InvoiceImportDraftDTO draft(String nif, String date, String total, InvoiceImportLineItemDraftDTO... lines) {
        return draft(nif, date, total, List.of(), lines);
    }

    private static BigDecimal money(String value) {
        return value == null ? null : new BigDecimal(value);
    }
}
