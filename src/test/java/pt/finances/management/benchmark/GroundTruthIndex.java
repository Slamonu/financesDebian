package pt.finances.management.benchmark;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Finds the saved purchase invoice for a receipt (#113): by its SHA-256 (the same file), otherwise by its name without
 * the extension, so a photo named like the scan of the same receipt is compared with the invoice saved for the scan.
 */
final class GroundTruthIndex {

    private final Map<String, GroundTruthInvoice> bySha256;
    private final Map<String, GroundTruthInvoice> byStem = new HashMap<>();

    GroundTruthIndex(Map<String, GroundTruthInvoice> bySha256) {
        this.bySha256 = bySha256;
        bySha256.values().forEach(invoice -> {
            if (invoice.filename() != null) {
                byStem.putIfAbsent(stem(invoice.filename()), invoice);
            }
        });
    }

    GroundTruthInvoice find(String sha256, String fileName) {
        GroundTruthInvoice invoice = bySha256.get(sha256);
        return invoice != null ? invoice : byStem.get(stem(fileName));
    }

    private static String stem(String fileName) {
        int dot = fileName.lastIndexOf('.');
        return (dot > 0 ? fileName.substring(0, dot) : fileName).toLowerCase(Locale.ROOT);
    }
}
