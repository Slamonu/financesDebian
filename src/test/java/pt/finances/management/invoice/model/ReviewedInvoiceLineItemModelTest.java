package pt.finances.management.invoice.model;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ReviewedInvoiceLineItemModelTest {

    @Test
    void reviewedInvoiceOwnsLineItemsIndependentlyOfExtractionLineItems() {
        List<LineItem> extractedLineItems = List.of();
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

        assertThat(extractedLineItems).isEmpty();
        assertThat(reviewedInvoice.reviewedLineItems())
                .singleElement()
                .satisfies(item -> {
                    assertThat(item.source()).isEqualTo(LineItemSource.MANUALLY_ENTERED);
                    assertThat(item.extractedLineItemId()).isNull();
                });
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

        assertThat(reviewedInvoice.reviewedLineItems()).hasSize(1);
        assertThat(reviewedInvoice.reviewedLineItems().getFirst().source()).isEqualTo(LineItemSource.USER_CORRECTED);
        assertThat(reviewedInvoice.reviewedLineItems().getFirst().extractedLineItemId()).isEqualTo("item-0001");
    }
}
