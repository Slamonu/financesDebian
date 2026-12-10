package pt.finances.management.benchmark;

import java.math.BigDecimal;

/** A draft line and the saved line it matched (#22). */
record LinePair(String draftText, String savedName, BigDecimal total, boolean quantityRight, boolean unitPriceRight) {
}
