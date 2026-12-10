package pt.finances.management.benchmark;

import java.util.List;

/** How one import draft compares with the purchase invoice saved for the same file (#22). */
record InvoiceScore(String filename, String vendor, boolean qrRead, FieldResult vendorNif, FieldResult date,
                    FieldResult total, int savedLines, int foundLines, int extraLines, int quantityRight,
                    int unitPriceRight, List<LinePair> pairs, long millis) {

    InvoiceScore {
        pairs = pairs == null ? List.of() : List.copyOf(pairs);
    }

    /** Every saved line found, no line made up, and the right total: nothing to fix by hand but names. */
    boolean perfect() {
        return foundLines == savedLines && extraLines == 0 && total == FieldResult.RIGHT;
    }

    int missedLines() {
        return savedLines - foundLines;
    }
}
