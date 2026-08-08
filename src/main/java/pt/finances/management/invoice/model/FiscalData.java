package pt.finances.management.invoice.model;

import java.util.List;

public record FiscalData(
        String issuerNif,
        String customerNif,
        String atcud,
        String softwareCertificateNumber,
        String qrRawText,
        String qrDecodeStatus,
        double confidence,
        List<String> evidenceIds
) {
    public FiscalData {
        evidenceIds = evidenceIds == null ? List.of() : List.copyOf(evidenceIds);
    }
}
