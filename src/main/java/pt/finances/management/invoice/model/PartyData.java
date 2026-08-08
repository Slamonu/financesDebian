package pt.finances.management.invoice.model;

import java.util.List;

public record PartyData(
        String name,
        String nif,
        String address,
        double confidence,
        List<String> evidenceIds
) {
    public PartyData {
        evidenceIds = evidenceIds == null ? List.of() : List.copyOf(evidenceIds);
    }
}
