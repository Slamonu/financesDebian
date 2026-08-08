package pt.finances.management.invoice.parser;

import org.junit.jupiter.api.Test;
import pt.finances.management.invoice.model.Adjustment;
import pt.finances.management.invoice.model.CandidateValue;
import pt.finances.management.invoice.model.EvidenceSource;
import pt.finances.management.invoice.model.ExtractionMetadata;
import pt.finances.management.invoice.model.InvoiceExtractionResult;
import pt.finances.management.invoice.model.LineItem;
import pt.finances.management.invoice.model.PageEvidence;
import pt.finances.management.invoice.model.ReconciliationCheckStatus;
import pt.finances.management.invoice.model.TextToken;
import pt.finances.management.invoice.model.VisualLine;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class LineItemFinancialReconstructionTest {

    private final InvoiceExtractionParser parser = new InvoiceExtractionParser();

    @Test
    void reconstructsFullySupportedSingleFuelItemWithImmediateDiscount() {
        InvoiceExtractionResult result = parser.parse(input(
                line("header", 1, 0.20, token("h1", "ARTIGO", 0.05), token("h2", "UN", 0.30), token("h3", "QTD", 0.42), token("h4", "P.UNIT", 0.58), token("h5", "VALOR", 0.78)),
                line("item", 2, 0.25, token("i1", "GASOLINA", 0.05), token("i2", "19,81", 0.42), token("i3", "L", 0.50), token("i4", "2,019", 0.58), token("i5", "40,00", 0.78)),
                line("discount", 3, 0.30, token("d1", "DESCONTO", 0.05), token("d2", "IMEDIATO", 0.20), token("d3", "0,99", 0.78)),
                line("total", 4, 0.55, token("t1", "TOTAL", 0.05), token("t2", "EUROS", 0.20), token("t3", "39,01", 0.78)),
                line("payment", 5, 0.60, token("p1", "CARTAO", 0.05), token("p2", "BANCARIO", 0.20), token("p3", "39,01", 0.78))
        ));

        LineItem item = result.lineItems().getFirst();
        Adjustment adjustment = result.adjustments().getFirst();

        assertThat(item.rawDescription()).isEqualTo("GASOLINA");
        assertThat(item.displayName()).isEqualTo("Gasolina");
        assertThat(item.semanticProductType()).isEqualTo("GASOLINE");
        assertThat(item.quantity()).isEqualByComparingTo("19.81");
        assertThat(item.unit()).isEqualTo("L");
        assertThat(item.unitPrice()).isEqualByComparingTo("2.019");
        assertThat(item.preDiscountAmount()).isEqualByComparingTo("40.00");
        assertThat(item.discountAmount()).isEqualByComparingTo("0.99");
        assertThat(item.finalAmount()).isEqualByComparingTo("39.01");
        assertThat(item.printedLineTotal()).isEqualByComparingTo("40.00");
        assertThat(item.grossAmount()).isEqualByComparingTo("39.01");
        assertThat(adjustment.amount()).isEqualByComparingTo("0.99");
        assertThat(adjustment.appliesToLineItemId()).isEqualTo(item.id());
        assertThat(adjustment.amountSource()).isEqualTo(EvidenceSource.OCR);
        assertThat(statusFor(result, "LINE_QUANTITY_UNIT_PRICE_TOTAL")).isEqualTo(ReconciliationCheckStatus.PASSED);
        assertThat(statusFor(result, "LINE_TOTALS_RECONCILE_TO_GROSS")).isEqualTo(ReconciliationCheckStatus.PASSED);
        assertThat(candidate(result, "/lineItems/item-0001/preDiscountAmount", "40.00").reasons())
                .contains("QUANTITY_UNIT_PRICE_RECONCILES", "ITEM_AMOUNT_COLUMN");
        assertThat(candidate(result, "/adjustments/adjustment-0001/amount", "0.99").reasons())
                .contains("DISCOUNT_AMOUNT_COLUMN", "LINE_TOTAL_MINUS_DISCOUNT_RECONCILES");
    }

    @Test
    void derivesMissingDiscountOnlyWhenSingleItemStructureIsUnambiguous() {
        InvoiceExtractionResult result = parser.parse(input(
                line("header", 1, 0.20, token("h1", "ARTIGO", 0.05), token("h2", "QTD", 0.42), token("h3", "P.UNIT", 0.58), token("h4", "VALOR", 0.78)),
                line("item", 2, 0.25, token("i1", "GASOLINA", 0.05), token("i2", "19,81", 0.42), token("i3", "L", 0.50), token("i4", "2,019", 0.58), token("i5", "40,00", 0.78)),
                line("discount", 3, 0.30, token("d1", "DESCONTO", 0.05), token("d2", "IMEDIATO", 0.20)),
                line("total", 4, 0.55, token("t1", "TOTAL", 0.05), token("t2", "EUROS", 0.20), token("t3", "39,01", 0.78))
        ));

        LineItem item = result.lineItems().getFirst();
        Adjustment adjustment = result.adjustments().getFirst();

        assertThat(item.preDiscountAmount()).isEqualByComparingTo("40.00");
        assertThat(item.discountAmount()).isEqualByComparingTo("0.99");
        assertThat(item.finalAmount()).isEqualByComparingTo("39.01");
        assertThat(adjustment.amount()).isEqualByComparingTo("0.99");
        assertThat(adjustment.amountSource()).isEqualTo(EvidenceSource.DERIVED);
        assertThat(candidate(result, "/adjustments/adjustment-0001/amount", "0.99").reasons())
                .contains("DERIVED_FROM_PRE_DISCOUNT_AMOUNT_AND_TOTAL")
                .doesNotContain("OCR_NUMERIC_VALUE");
    }

    @Test
    void doesNotInventBothLineAmountAndDiscountFromTotalAlone() {
        InvoiceExtractionResult result = parser.parse(input(
                line("item", 1, 0.25, token("i1", "GASOLINRG", 0.05), token("i2", "-", 0.18), token("i3", "3", 0.32), token("i4", "14.41", 0.42), token("i5", "4", 0.54), token("i6", "2019", 0.64), token("i7", "49,40", 0.78), token("i8", "@", 0.88)),
                line("discount", 2, 0.30, token("d1", "DESCONTO", 0.05), token("d2", "IMEDIATO", 0.20)),
                line("total", 3, 0.55, token("t1", "TOTAL", 0.05), token("t2", "EUROS", 0.20), token("t3", "39,01", 0.78))
        ));

        LineItem item = result.lineItems().getFirst();
        Adjustment adjustment = result.adjustments().getFirst();

        assertThat(item.preDiscountAmount()).isNull();
        assertThat(item.discountAmount()).isNull();
        assertThat(item.finalAmount()).isNull();
        assertThat(adjustment.amount()).isNull();
        assertThat(candidate(result, "/lineItems/item-0001/unitPrice", "2.019").reasons())
                .contains("IMPLIED_UNIT_PRICE_DECIMAL", "UNIT_PRICE_DECIMAL_SHAPE");
    }

    @Test
    void doesNotAutomaticallyAttachDiscountInAmbiguousMultiItemDocument() {
        InvoiceExtractionResult result = parser.parse(input(
                line("itemA", 1, 0.25, token("a1", "AGUA", 0.05), token("a2", "1,00", 0.78)),
                line("itemB", 2, 0.30, token("i1", "GASOLINA", 0.05), token("i2", "19,81", 0.42), token("i3", "L", 0.50), token("i4", "2,019", 0.58), token("i5", "40,00", 0.78)),
                line("discount", 3, 0.35, token("d1", "DESCONTO", 0.05), token("d2", "0,99", 0.78)),
                line("total", 4, 0.55, token("t1", "TOTAL", 0.05), token("t2", "EUROS", 0.20), token("t3", "40,01", 0.78))
        ));

        assertThat(result.lineItems()).hasSize(2);
        assertThat(result.adjustments()).hasSize(1);
        assertThat(result.adjustments().getFirst().appliesToLineItemId()).isNull();
        assertThat(result.lineItems().get(1).discountAmount()).isNull();
    }

    @Test
    void ispMetadataNumberDoesNotCreateItemQuantityWithoutProductRowSupport() {
        InvoiceExtractionResult result = parser.parse(input(
                line("item", 1, 0.25, token("i1", "GASOLINRG", 0.05), token("i2", "-", 0.18), token("i3", "3", 0.32), token("i4", "14.41", 0.42), token("i5", "4", 0.54), token("i6", "2019", 0.64), token("i7", "49,40", 0.78), token("i8", "@", 0.88)),
                line("isp", 2, 0.35, token("s1", "ISP", 0.05), token("s2", "0.610E/LT", 0.20), token("s3", "19,81", 0.42), token("s4", "12,08", 0.78)),
                line("total", 3, 0.55, token("t1", "TOTAL", 0.05), token("t2", "EUROS", 0.20), token("t3", "39,01", 0.78))
        ));

        LineItem item = result.lineItems().getFirst();

        assertThat(item.quantity()).isNull();
        assertThat(result.evidence().candidates())
                .noneMatch(candidate -> "/lineItems/item-0001/quantity".equals(candidate.fieldPath())
                        && "19.81".equals(candidate.normalizedValue()));
    }

    private CandidateValue candidate(InvoiceExtractionResult result, String fieldPath, String normalizedValue) {
        return result.evidence().candidates()
                .stream()
                .filter(candidate -> fieldPath.equals(candidate.fieldPath()))
                .filter(candidate -> normalizedValue.equals(candidate.normalizedValue()))
                .max(java.util.Comparator.comparingDouble(CandidateValue::confidence))
                .orElseThrow();
    }

    private ReconciliationCheckStatus statusFor(InvoiceExtractionResult result, String code) {
        return result.validation().checks()
                .stream()
                .filter(check -> code.equals(check.code()))
                .findFirst()
                .orElseThrow()
                .status();
    }

    private ExtractionInput input(VisualLine... lines) {
        String rawText = String.join(System.lineSeparator(), List.of(lines).stream().map(VisualLine::text).toList());
        List<TextToken> tokens = new ArrayList<>();
        for (VisualLine line : lines) {
            tokens.addAll(line.tokenIds()
                    .stream()
                    .map(tokenId -> tokenById.get(tokenId))
                    .toList());
        }
        tokenById.clear();
        return new ExtractionInput(
                rawText,
                EvidenceSource.OCR,
                List.of(new PageEvidence(1, 0, 0, EvidenceSource.OCR)),
                tokens,
                List.of(lines),
                "pt-PT",
                new ExtractionMetadata("test", "text/plain", "por+eng", "por+eng", Map.of(), List.of("TEST_TEXT"), List.of()),
                List.of()
        );
    }

    private final Map<String, TextToken> tokenById = new java.util.LinkedHashMap<>();

    private VisualLine line(String id, int index, double y, TextToken... tokens) {
        List<TextToken> tokenList = List.of(tokens);
        tokenList.forEach(token -> tokenById.put(token.id(), token));
        double x = tokenList.stream().mapToDouble(TextToken::x).min().orElse(0.0);
        double right = tokenList.stream().mapToDouble(token -> token.x() + token.width()).max().orElse(1.0);
        String text = tokenList.stream().map(TextToken::text).reduce((left, rightText) -> left + " " + rightText).orElse("");
        return new VisualLine(id, 1, text, x, y, right - x, 0.02, 0.92, EvidenceSource.OCR, tokenList.stream().map(TextToken::id).toList());
    }

    private TextToken token(String id, String text, double x) {
        return new TextToken(id, 1, text, x, 0.0, Math.max(0.04, text.length() * 0.012), 0.02, 0.92, EvidenceSource.OCR);
    }
}
