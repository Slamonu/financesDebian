package pt.finances.management.invoice.model;

import java.math.BigDecimal;
import java.util.List;

public record InvoiceExtractionResult(
        String schemaVersion,
        DocumentData document,
        PartyData merchant,
        PartyData customer,
        Amounts amounts,
        List<TaxBreakdown> taxes,
        List<LineItem> lineItems,
        List<Adjustment> adjustments,
        List<Payment> payments,
        List<PaymentInstruction> paymentInstructions,
        FiscalData fiscal,
        FuelDetails fuelDetails,
        List<ReconstructedRow> unclassifiedRows,
        DocumentEvidence evidence,
        ExtractionMetadata extraction,
        ValidationResult validation,
        ConfidenceSummary confidence,
        List<ExtractionWarning> warnings,
        ReviewInfo review,
        List<LegacyProduct> products,
        String invoiceDate,
        String currency,
        BigDecimal subtotal,
        BigDecimal taxTotal,
        BigDecimal total,
        String notes,
        String rawText
) {
    public InvoiceExtractionResult {
        taxes = taxes == null ? List.of() : List.copyOf(taxes);
        lineItems = lineItems == null ? List.of() : List.copyOf(lineItems);
        adjustments = adjustments == null ? List.of() : List.copyOf(adjustments);
        payments = payments == null ? List.of() : List.copyOf(payments);
        paymentInstructions = paymentInstructions == null ? List.of() : List.copyOf(paymentInstructions);
        unclassifiedRows = unclassifiedRows == null ? List.of() : List.copyOf(unclassifiedRows);
        warnings = warnings == null ? List.of() : List.copyOf(warnings);
        products = products == null ? List.of() : List.copyOf(products);
    }
}
