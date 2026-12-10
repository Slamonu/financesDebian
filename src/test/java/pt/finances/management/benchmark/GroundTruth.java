package pt.finances.management.benchmark;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Reads the export of saved purchase invoices (docs/benchmark/export-ground-truth.sql) for the draft benchmark (#21). */
final class GroundTruth {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private GroundTruth() {
    }

    static Map<String, GroundTruthInvoice> bySha256(Path export) throws IOException {
        return parse(Files.readString(export));
    }

    /** The exported invoices by the SHA-256 of their file; invoices saved without one can't be matched and are left out. */
    static Map<String, GroundTruthInvoice> parse(String json) {
        List<GroundTruthInvoice> invoices = OBJECT_MAPPER.readValue(json, new TypeReference<List<GroundTruthInvoice>>() {
        });
        Map<String, GroundTruthInvoice> bySha256 = new LinkedHashMap<>();
        for (GroundTruthInvoice invoice : invoices) {
            if (invoice.sha256() != null && !invoice.sha256().isBlank()) {
                bySha256.putIfAbsent(invoice.sha256(), invoice);
            }
        }
        return bySha256;
    }
}
