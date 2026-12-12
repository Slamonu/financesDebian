package pt.finances.management.service;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Issue #117 (INV-PUR-12): a purchase invoice's VAT total is optional, at least 0 and no more than its invoice total. */
class PurchaseInvoiceVatTotalTest {

    private static final BigDecimal INVOICE_TOTAL = new BigDecimal("32.20");

    @Test
    void noVatTotalIsNone() {
        assertThat(PurchaseInvoiceVatTotal.parse(null, INVOICE_TOTAL)).isNull();
    }

    @Test
    void aBlankVatTotalIsNone() {
        assertThat(PurchaseInvoiceVatTotal.parse("  ", INVOICE_TOTAL)).isNull();
    }

    @Test
    void readsAVatTotal() {
        assertThat(PurchaseInvoiceVatTotal.parse("4.08", INVOICE_TOTAL)).isEqualByComparingTo("4.08");
    }

    @Test
    void keepsTwoDecimals() {
        assertThat(PurchaseInvoiceVatTotal.parse("4.1", INVOICE_TOTAL).scale()).isEqualTo(2);
    }

    @Test
    void readsACommaAsTheDecimalSeparator() {
        assertThat(PurchaseInvoiceVatTotal.parse("4,08", INVOICE_TOTAL)).isEqualByComparingTo("4.08");
    }

    @Test
    void zeroIsAVatTotal() {
        assertThat(PurchaseInvoiceVatTotal.parse("0", INVOICE_TOTAL)).isEqualByComparingTo("0");
    }

    @Test
    void aVatTotalEqualToTheInvoiceTotalIsAccepted() {
        assertThat(PurchaseInvoiceVatTotal.parse("32.20", INVOICE_TOTAL)).isEqualByComparingTo("32.20");
    }

    @Test
    void withoutAnInvoiceTotalAnyAmountIsAccepted() {
        assertThat(PurchaseInvoiceVatTotal.parse("40.00", null)).isEqualByComparingTo("40.00");
    }

    @Test
    void refusesSomethingThatIsNotAnAmount() {
        assertThatThrownBy(() -> PurchaseInvoiceVatTotal.parse("abc", INVOICE_TOTAL))
                .hasMessage("VAT total must be an amount such as 4.08");
    }

    @Test
    void refusesANegativeVatTotal() {
        assertThatThrownBy(() -> PurchaseInvoiceVatTotal.parse("-1", INVOICE_TOTAL))
                .hasMessage("VAT total can't be negative");
    }

    @Test
    void refusesMoreThanTwoDecimals() {
        assertThatThrownBy(() -> PurchaseInvoiceVatTotal.parse("4.081", INVOICE_TOTAL))
                .hasMessage("VAT total can have at most 2 decimal places");
    }

    @Test
    void refusesAVatTotalAboveTheInvoiceTotal() {
        assertThatThrownBy(() -> PurchaseInvoiceVatTotal.parse("40.00", INVOICE_TOTAL))
                .hasMessage("VAT total can't be more than the invoice total (32.20)");
    }

    @Test
    void theRefusalIsABadRequest() {
        assertThatThrownBy(() -> PurchaseInvoiceVatTotal.parse("abc", INVOICE_TOTAL))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
