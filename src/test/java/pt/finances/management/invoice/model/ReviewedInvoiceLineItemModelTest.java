package pt.finances.management.invoice.model;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.from;

class ReviewedInvoiceLineItemModelTest {

    private static final List<LineItem> NO_EXTRACTED_LINE_ITEMS = List.of();

    @Test
    void manualReviewScenarioStartsWithoutExtractedLineItems() {
        assertThat(NO_EXTRACTED_LINE_ITEMS).isEmpty();
    }

    @Test
    void reviewedInvoiceOwnsLineItemsIndependentlyOfExtractionLineItems() {
        ReviewedLineItem manualItem = new ReviewedLineItem(
                "review-item-1",
                "Leite Mimosa",
                new BigDecimal("2"),
                null,
                new BigDecimal("1.89"),
                null,
                null,
                new BigDecimal("3.78"),
                "Groceries",
                LineItemSource.MANUALLY_ENTERED,
                null,
                LineItemReviewStatus.CONFIRMED
        );
        ReviewedInvoice reviewedInvoice = new ReviewedInvoice(
                "Continente",
                LocalDate.of(2026, 9, 6),
                "EUR",
                "Groceries",
                new BigDecimal("86.42"),
                new BigDecimal("86.42"),
                ReviewedSectionState.CONFIRMED,
                ReviewedSectionState.CONFIRMED,
                List.of(manualItem)
        );

        assertThat(reviewedInvoice.reviewedLineItems())
                .singleElement()
                .returns(LineItemSource.MANUALLY_ENTERED, from(ReviewedLineItem::source))
                .returns(null, from(ReviewedLineItem::extractedLineItemId));
    }

    @Test
    void reviewedLineItemsMayDifferFromExtractedLineItemCountAndAreImmutableSnapshots() {
        List<ReviewedLineItem> mutableItems = new ArrayList<>();
        mutableItems.add(new ReviewedLineItem(
                "item-0001",
                "Leite Mimosa",
                new BigDecimal("2"),
                null,
                new BigDecimal("1.89"),
                null,
                null,
                new BigDecimal("3.78"),
                "Groceries",
                LineItemSource.USER_CORRECTED,
                "item-0001",
                LineItemReviewStatus.PARTIALLY_REVIEWED
        ));
        ReviewedInvoice reviewedInvoice = new ReviewedInvoice(
                "Continente",
                LocalDate.of(2026, 9, 6),
                "EUR",
                "Groceries",
                new BigDecimal("86.42"),
                new BigDecimal("86.42"),
                ReviewedSectionState.CONFIRMED,
                ReviewedSectionState.PARTIALLY_REVIEWED,
                mutableItems
        );

        mutableItems.clear();

        assertThat(reviewedInvoice.reviewedLineItems())
                .singleElement()
                .returns(LineItemSource.USER_CORRECTED, from(ReviewedLineItem::source))
                .returns("item-0001", from(ReviewedLineItem::extractedLineItemId));
    }
}
