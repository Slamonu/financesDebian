package pt.finances.management.benchmark;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static pt.finances.management.benchmark.DraftAccuracyFixtures.QR_READ;
import static pt.finances.management.benchmark.DraftAccuracyFixtures.draft;
import static pt.finances.management.benchmark.DraftAccuracyFixtures.line;
import static pt.finances.management.benchmark.DraftAccuracyFixtures.saved;
import static pt.finances.management.benchmark.DraftAccuracyFixtures.savedInvoice;

/** Issue #22: how one import draft is scored against the purchase invoice saved for the same file. */
class DraftAccuracyTest {

    private static final GroundTruthInvoice SAVED = savedInvoice("514038942", "2025-08-31",
            saved("Melancia", "1", "4.08", "4.08"),
            saved("Batata frita", "1", "1.30", "1.30"));

    @Test
    void aDateEqualToTheSavedOneIsRight() {
        assertThat(score(draft(null, "2025-08-31", null)).date()).isEqualTo(FieldResult.RIGHT);
    }

    @Test
    void aDifferentDateIsWrong() {
        assertThat(score(draft(null, "2025-08-30", null)).date()).isEqualTo(FieldResult.WRONG);
    }

    @Test
    void noDateIsMissing() {
        assertThat(score(draft(null, null, null)).date()).isEqualTo(FieldResult.MISSING);
    }

    @Test
    void aTotalWithinOneCentOfTheSavedLinesIsRight() {
        assertThat(score(draft(null, null, "5.39")).total()).isEqualTo(FieldResult.RIGHT);
    }

    @Test
    void aDifferentTotalIsWrong() {
        assertThat(score(draft(null, null, "8.54")).total()).isEqualTo(FieldResult.WRONG);
    }

    @Test
    void aVendorNifEqualToTheSavedOneIsRight() {
        assertThat(score(draft("514038942", null, null)).vendorNif()).isEqualTo(FieldResult.RIGHT);
    }

    @Test
    void theVendorNifIsNotScoredWhenTheSavedVendorHasNone() {
        assertThat(DraftAccuracy.score(savedInvoice(null, "2025-08-31"), draft("514038942", null, null), 0).vendorNif())
                .isEqualTo(FieldResult.NOT_SCORED);
    }

    @Test
    void aDraftLineWithTheTotalOfASavedLineIsFound() {
        assertThat(score(draft(null, null, null, line("1 MELANCIA", "1", "4.08", "4.08"))).foundLines()).isEqualTo(1);
    }

    @Test
    void aDraftLineMatchingNoSavedLineIsExtra() {
        assertThat(score(draft(null, null, null, line("B Of 44", null, null, "12.05"))).extraLines()).isEqualTo(1);
    }

    @Test
    void eachSavedLineIsMatchedOnlyOnce() {
        assertThat(score(draft(null, null, null,
                line("1 MELANCIA", "1", "4.08", "4.08"),
                line("1 MELANCIA", "1", "4.08", "4.08"))).extraLines()).isEqualTo(1);
    }

    @Test
    void aFoundLineWithTheSavedQuantityHasTheRightQuantity() {
        assertThat(score(draft(null, null, null, line("1 MELANCIA", "1", "4.08", "4.08"))).quantityRight()).isEqualTo(1);
    }

    @Test
    void aFoundLineWithoutAQuantityDoesNotHaveTheRightQuantity() {
        assertThat(score(draft(null, null, null, line("1 MELANCIA", null, "4.08", "4.08"))).quantityRight()).isZero();
    }

    @Test
    void aFoundLineWithADifferentUnitPriceDoesNotHaveTheRightUnitPrice() {
        assertThat(score(draft(null, null, null, line("1 MELANCIA", "2", "2.04", "4.08"))).unitPriceRight()).isZero();
    }

    @Test
    void aFoundLineIsPairedWithTheSavedName() {
        assertThat(score(draft(null, null, null, line("1 MELANCIA", "1", "4.08", "4.08"))).pairs().get(0).savedName())
                .isEqualTo("Melancia");
    }

    @Test
    void amongSavedLinesWithTheSameTotalTheMostSimilarNameIsMatched() {
        GroundTruthInvoice saved = savedInvoice(null, "2025-08-31",
                saved("Banana", "1", "1.30", "1.30"),
                saved("Batata frita", "1", "1.30", "1.30"));

        assertThat(DraftAccuracy.score(saved, draft(null, null, null, line("1 BATATA FRITA LIGHT", "1", "1.30", "1.30")), 0)
                .pairs().get(0).savedName()).isEqualTo("Batata frita");
    }

    @Test
    void aDraftThatSaysTheQrWasReadCountsAsQrRead() {
        assertThat(score(draft(null, null, null, List.of(QR_READ))).qrRead()).isTrue();
    }

    @Test
    void anInvoiceWithEveryLineFoundNoExtraLineAndTheRightTotalIsPerfect() {
        assertThat(score(draft(null, null, "5.38",
                line("1 MELANCIA", "1", "4.08", "4.08"),
                line("1 BATATA FRITA LIGHT", "1", "1.30", "1.30"))).perfect()).isTrue();
    }

    @Test
    void anInvoiceWithAMissedLineIsNotPerfect() {
        assertThat(score(draft(null, null, "5.38", line("1 MELANCIA", "1", "4.08", "4.08"))).perfect()).isFalse();
    }

    private static InvoiceScore score(pt.finances.management.dto.InvoiceImportDraftDTO draft) {
        return DraftAccuracy.score(SAVED, draft, 0);
    }
}
