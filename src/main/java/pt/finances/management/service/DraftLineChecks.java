package pt.finances.management.service;

import pt.finances.management.dto.InvoiceImportDraftDTO;
import pt.finances.management.dto.InvoiceImportLineItemDraftDTO;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Checks an import draft's lines against its total (#109, INV-CAP-15).
 * <p>
 * OCR drops lines, misreads amounts and sometimes takes a row of the VAT summary for a product. None of that may
 * reach a purchase invoice unnoticed, so the draft needs review when its lines don't add up to the total, and a line
 * that looks like a VAT summary row is flagged on the line itself. Nothing is removed: the person reviewing decides.
 */
final class DraftLineChecks {

    static final String VAT_SUMMARY_ROW = "Looks like a row of the VAT summary, not a product";
    private static final BigDecimal TOLERANCE = new BigDecimal("0.01");
    /*
     * A VAT summary row starts with the tax code letter, then the rate ("B 6% 11,41 0,68 12,09") or, as OCR often
     * garbles the rate, a short token and a number ("B Of 44"); or it is the summary's header ("Taxa Valor s/IVA").
     * Product lines start with a quantity or a word, so "1 PANADOS FRANGO" or "IOGURTE GREGO 0%" don't match.
     */
    private static final Pattern VAT_SUMMARY_ROW_PATTERN = Pattern.compile(
            "^(?:[A-Z]\\s+(?:\\d{1,2}(?:[.,]\\d+)?\\s*%|\\S{1,3}\\s+\\d)|(?i:taxa|iva)\\b)");
    private static final Pattern LEADING_NOISE = Pattern.compile("^[^\\p{L}\\p{N}]+");

    private DraftLineChecks() {
    }

    static InvoiceImportDraftDTO apply(InvoiceImportDraftDTO draft) {
        List<InvoiceImportLineItemDraftDTO> lines = draft.lineItems().stream()
                .map(line -> looksLikeVatSummaryRow(line.productName()) ? line.withReviewReason(VAT_SUMMARY_ROW) : line)
                .toList();
        List<String> reasons = new ArrayList<>(draft.reviewReasons());
        boolean reviewRequired = draft.reviewRequired() || lines.stream().anyMatch(InvoiceImportLineItemDraftDTO::needsReview);

        String mismatch = linesMismatch(lines, draft.total());
        if (mismatch != null) {
            reasons.add(mismatch);
            reviewRequired = true;
        }
        return draft.withLineChecks(lines, reviewRequired, reasons);
    }

    static boolean looksLikeVatSummaryRow(String productName) {
        if (productName == null) {
            return false;
        }
        String name = LEADING_NOISE.matcher(productName.trim()).replaceFirst("");
        return VAT_SUMMARY_ROW_PATTERN.matcher(name).find();
    }

    /* Only when every line has an amount: a line without one already needs review and makes the sum meaningless. */
    private static String linesMismatch(List<InvoiceImportLineItemDraftDTO> lines, BigDecimal total) {
        if (total == null || lines.isEmpty() || lines.stream().map(InvoiceImportLineItemDraftDTO::finalAmount).anyMatch(Objects::isNull)) {
            return null;
        }
        BigDecimal sum = lines.stream()
                .map(InvoiceImportLineItemDraftDTO::finalAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        if (sum.subtract(total).abs().compareTo(TOLERANCE) <= 0) {
            return null;
        }
        return "The lines add up to %s, but the invoice total is %s.".formatted(plain(sum), plain(total));
    }

    private static String plain(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}
