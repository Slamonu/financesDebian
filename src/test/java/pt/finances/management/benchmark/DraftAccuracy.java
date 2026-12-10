package pt.finances.management.benchmark;

import pt.finances.management.dto.InvoiceImportDraftDTO;
import pt.finances.management.dto.InvoiceImportLineItemDraftDTO;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Scores one import draft against the purchase invoice saved for the same file (#22).
 * <p>
 * A draft line is found when its total equals a saved line's total to the cent; each saved line is matched once, and
 * among saved lines with the same total the one whose name shares most words with the draft text wins. The correct
 * total is the sum of the saved lines.
 */
final class DraftAccuracy {

    /* FiscalQrDraftValues.TAKEN_FROM_QR: the draft's own word that its header came from the fiscal QR code. */
    static final String QR_READ = "Header values were taken from the invoice's fiscal QR code.";
    private static final BigDecimal CENT = new BigDecimal("0.01");
    private static final BigDecimal QUANTITY_TOLERANCE = new BigDecimal("0.0005");
    private static final BigDecimal UNIT_PRICE_TOLERANCE = new BigDecimal("0.001");

    private DraftAccuracy() {
    }

    static InvoiceScore score(GroundTruthInvoice truth, InvoiceImportDraftDTO draft, long millis) {
        List<GroundTruthLine> remaining = new ArrayList<>(truth.lines());
        List<LinePair> pairs = new ArrayList<>();
        int extra = 0;
        for (InvoiceImportLineItemDraftDTO line : draft.lineItems()) {
            GroundTruthLine match = bestMatch(line, remaining);
            if (match == null) {
                extra++;
                continue;
            }
            remaining.remove(match);
            pairs.add(new LinePair(line.productName(), match.name(), match.total(),
                    within(line.quantity(), match.quantity(), QUANTITY_TOLERANCE),
                    within(line.unitPrice(), match.unitPrice(), UNIT_PRICE_TOLERANCE)));
        }
        return new InvoiceScore(
                truth.filename(),
                truth.vendor() == null ? "(no vendor)" : truth.vendor(),
                draft.warnings().contains(QR_READ),
                text(digits(draft.merchantNif()), digits(truth.vendorNif())),
                text(firstTen(draft.invoiceDate()), firstTen(truth.purchaseDate())),
                draft.total() == null ? FieldResult.MISSING
                        : within(draft.total(), truth.linesTotal(), CENT) ? FieldResult.RIGHT : FieldResult.WRONG,
                truth.lines().size(),
                pairs.size(),
                extra,
                (int) pairs.stream().filter(LinePair::quantityRight).count(),
                (int) pairs.stream().filter(LinePair::unitPriceRight).count(),
                pairs,
                millis
        );
    }

    private static GroundTruthLine bestMatch(InvoiceImportLineItemDraftDTO line, List<GroundTruthLine> remaining) {
        if (line.finalAmount() == null) {
            return null;
        }
        GroundTruthLine best = null;
        double bestSimilarity = -1;
        for (GroundTruthLine candidate : remaining) {
            if (!within(line.finalAmount(), candidate.total(), CENT)) {
                continue;
            }
            double similarity = similarity(line.productName(), candidate.name());
            if (similarity > bestSimilarity) {
                best = candidate;
                bestSimilarity = similarity;
            }
        }
        return best;
    }

    /** The share of words two names have in common (Jaccard), ignoring case, accents and numbers. */
    static double similarity(String first, String second) {
        Set<String> a = words(first);
        Set<String> b = words(second);
        if (a.isEmpty() || b.isEmpty()) {
            return 0;
        }
        Set<String> common = new HashSet<>(a);
        common.retainAll(b);
        Set<String> all = new HashSet<>(a);
        all.addAll(b);
        return (double) common.size() / all.size();
    }

    private static Set<String> words(String text) {
        if (text == null) {
            return Set.of();
        }
        String plain = Normalizer.normalize(text, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toUpperCase(Locale.ROOT);
        return Arrays.stream(plain.split("[^A-Z0-9]+"))
                .filter(word -> word.length() > 1 && !word.chars().allMatch(Character::isDigit))
                .collect(Collectors.toSet());
    }

    private static FieldResult text(String draftValue, String savedValue) {
        if (savedValue == null) {
            return FieldResult.NOT_SCORED;
        }
        if (draftValue == null) {
            return FieldResult.MISSING;
        }
        return draftValue.equals(savedValue) ? FieldResult.RIGHT : FieldResult.WRONG;
    }

    private static boolean within(BigDecimal value, BigDecimal expected, BigDecimal tolerance) {
        return value != null && expected != null && value.subtract(expected).abs().compareTo(tolerance) <= 0;
    }

    private static String digits(String value) {
        if (value == null) {
            return null;
        }
        String digits = value.replaceAll("\\D", "");
        return digits.isEmpty() ? null : digits;
    }

    private static String firstTen(String value) {
        return value == null || value.isBlank() ? null : value.trim().substring(0, Math.min(10, value.trim().length()));
    }
}
