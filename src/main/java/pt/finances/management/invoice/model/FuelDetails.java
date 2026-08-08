package pt.finances.management.invoice.model;

import java.util.List;

public record FuelDetails(
        String pumpNumber,
        String vehiclePlate,
        String odometer,
        List<String> metadataRows,
        double confidence,
        List<String> evidenceIds
) {
    public FuelDetails {
        metadataRows = metadataRows == null ? List.of() : List.copyOf(metadataRows);
        evidenceIds = evidenceIds == null ? List.of() : List.copyOf(evidenceIds);
    }
}
