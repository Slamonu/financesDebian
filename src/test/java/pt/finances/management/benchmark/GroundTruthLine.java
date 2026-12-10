package pt.finances.management.benchmark;

import java.math.BigDecimal;

/** A line of a saved purchase invoice, as exported for the draft benchmark (#21). */
record GroundTruthLine(String name, BigDecimal quantity, String unit, BigDecimal unitPrice, BigDecimal discount,
                       BigDecimal total) {
}
