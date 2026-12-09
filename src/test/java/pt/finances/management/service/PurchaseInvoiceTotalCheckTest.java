package pt.finances.management.service;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Issue #110 (INV-PUR-10): the lines of a purchase invoice add up to its invoice total, unless confirmed. */
class PurchaseInvoiceTotalCheckTest {

    private static final BigDecimal LINES = new BigDecimal("15.39");

    @Test
    void anInvoiceWithoutATotalIsNotChecked() {
        assertThat(PurchaseInvoiceTotalCheck.check(null, false, null, LINES).invoiceTotal()).isNull();
    }

    @Test
    void aBlankTotalIsNoTotal() {
        assertThat(PurchaseInvoiceTotalCheck.check("  ", false, null, LINES).invoiceTotal()).isNull();
    }

    @Test
    void linesThatAddUpToTheTotalKeepTheTotal() {
        assertThat(PurchaseInvoiceTotalCheck.check("15.39", false, null, LINES).invoiceTotal()).isEqualByComparingTo("15.39");
    }

    @Test
    void aDifferenceOfOneCentIsAccepted() {
        assertThat(PurchaseInvoiceTotalCheck.check("15.40", false, null, LINES).invoiceTotal()).isEqualByComparingTo("15.40");
    }

    @Test
    void aTotalWithADecimalCommaIsRead() {
        assertThat(PurchaseInvoiceTotalCheck.check("15,39", false, null, LINES).invoiceTotal()).isEqualByComparingTo("15.39");
    }

    @Test
    void linesThatAddUpKeepNoNote() {
        assertThat(PurchaseInvoiceTotalCheck.check("15.39", true, "Rounding", LINES).mismatchNote()).isNull();
    }

    @Test
    void linesThatDoNotAddUpAreRefusedNamingBothAmounts() {
        assertThatThrownBy(() -> PurchaseInvoiceTotalCheck.check("19.54", false, null, LINES))
                .hasMessage("The lines add up to 15.39, but the invoice total is 19.54. Fix the lines, or confirm the difference and say why.");
    }

    @Test
    void aConfirmedDifferenceWithoutANoteIsRefused() {
        assertThatThrownBy(() -> PurchaseInvoiceTotalCheck.check("19.54", true, "  ", LINES))
                .hasMessage("Say why the lines don't add up to the invoice total");
    }

    @Test
    void aConfirmedDifferenceKeepsTheTotal() {
        assertThat(PurchaseInvoiceTotalCheck.check("19.54", true, "Bag charge not listed", LINES).invoiceTotal())
                .isEqualByComparingTo("19.54");
    }

    @Test
    void aConfirmedDifferenceKeepsItsNoteTrimmed() {
        assertThat(PurchaseInvoiceTotalCheck.check("19.54", true, "  Bag charge not listed ", LINES).mismatchNote())
                .isEqualTo("Bag charge not listed");
    }

    @Test
    void aNoteLongerThan500CharactersIsRefused() {
        assertThatThrownBy(() -> PurchaseInvoiceTotalCheck.check("19.54", true, "x".repeat(501), LINES))
                .hasMessage("The note on the difference must be at most 500 characters");
    }

    @Test
    void aTotalThatIsNotAnAmountIsRefused() {
        assertThatThrownBy(() -> PurchaseInvoiceTotalCheck.check("abc", false, null, LINES))
                .hasMessage("Invoice total must be an amount such as 19.54");
    }

    @Test
    void aTotalOfZeroIsRefused() {
        assertThatThrownBy(() -> PurchaseInvoiceTotalCheck.check("0", false, null, LINES))
                .hasMessage("Invoice total must be greater than 0");
    }

    @Test
    void aTotalWithMoreThanTwoDecimalsIsRefused() {
        assertThatThrownBy(() -> PurchaseInvoiceTotalCheck.check("15.391", false, null, LINES))
                .hasMessage("Invoice total can have at most 2 decimal places");
    }
}
