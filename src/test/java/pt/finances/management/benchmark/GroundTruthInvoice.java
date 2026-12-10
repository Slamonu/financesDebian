package pt.finances.management.benchmark;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;

/** A saved purchase invoice, the correct answer for the receipt with the same SHA-256 (#21). */
record GroundTruthInvoice(Long id, String sha256, String filename, String purchaseDate, String atcud,
                          BigDecimal invoiceTotal, String vendor, String vendorNif, List<GroundTruthLine> lines) {

    GroundTruthInvoice {
        lines = lines == null ? List.of() : List.copyOf(lines);
    }

    /** The invoice's correct total: what its saved lines add up to. */
    BigDecimal linesTotal() {
        return lines.stream().map(GroundTruthLine::total).filter(Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
