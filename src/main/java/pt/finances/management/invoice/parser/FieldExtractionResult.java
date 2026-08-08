package pt.finances.management.invoice.parser;

import pt.finances.management.invoice.model.Adjustment;
import pt.finances.management.invoice.model.Amounts;
import pt.finances.management.invoice.model.CandidateValue;
import pt.finances.management.invoice.model.DocumentData;
import pt.finances.management.invoice.model.FieldEvidence;
import pt.finances.management.invoice.model.FiscalData;
import pt.finances.management.invoice.model.FuelDetails;
import pt.finances.management.invoice.model.PartyData;
import pt.finances.management.invoice.model.Payment;
import pt.finances.management.invoice.model.PaymentInstruction;
import pt.finances.management.invoice.model.TaxBreakdown;

import java.util.List;

public record FieldExtractionResult(
        DocumentData document,
        PartyData merchant,
        PartyData customer,
        Amounts amounts,
        List<TaxBreakdown> taxes,
        List<Adjustment> adjustments,
        List<Payment> payments,
        List<PaymentInstruction> paymentInstructions,
        FiscalData fiscal,
        FuelDetails fuelDetails,
        List<FieldEvidence> fieldEvidence,
        List<CandidateValue> candidates
) {
    public FieldExtractionResult {
        taxes = taxes == null ? List.of() : List.copyOf(taxes);
        adjustments = adjustments == null ? List.of() : List.copyOf(adjustments);
        payments = payments == null ? List.of() : List.copyOf(payments);
        paymentInstructions = paymentInstructions == null ? List.of() : List.copyOf(paymentInstructions);
        fieldEvidence = fieldEvidence == null ? List.of() : List.copyOf(fieldEvidence);
        candidates = candidates == null ? List.of() : List.copyOf(candidates);
    }
}
