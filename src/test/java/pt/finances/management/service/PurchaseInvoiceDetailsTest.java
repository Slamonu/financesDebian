package pt.finances.management.service;

import org.junit.jupiter.api.Test;
import pt.finances.management.dto.ExpenseInvoiceDTO;
import pt.finances.management.dto.InvoiceProductLineResponseDTO;
import pt.finances.management.repository.InvoiceProductDocumentRepository;
import pt.finances.management.repository.InvoiceProductRepository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.from;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for reading purchase invoice detail for expenses (issue #87). Repositories are mocked.
 */
class PurchaseInvoiceDetailsTest {

    private static final long USER_ID = 1L;
    private static final long INVOICE_ID = 7L;

    private final InvoiceProductDocumentRepository documentRepository = mock(InvoiceProductDocumentRepository.class);
    private final InvoiceProductRepository lineRepository = mock(InvoiceProductRepository.class);
    private final PurchaseInvoiceDetails details = new PurchaseInvoiceDetails(documentRepository, lineRepository);

    @Test
    void noDocumentIdsQueriesNothing() {
        details.load(USER_ID, List.of());

        verifyNoInteractions(documentRepository, lineRepository);
    }

    @Test
    void invoiceLinesKeepTheInvoiceOrder() {
        givenMercadonaInvoice();

        assertThat(details.load(USER_ID, List.of(INVOICE_ID)).get(INVOICE_ID).lines())
                .extracting(InvoiceProductLineResponseDTO::name)
                .containsExactly("Melancia", "Romã");
    }

    @Test
    void invoiceLineKeepsQuantityUnitPriceAndCatalogProduct() {
        givenMercadonaInvoice();

        assertThat(details.load(USER_ID, List.of(INVOICE_ID)).get(INVOICE_ID).lines().get(1))
                .usingComparatorForType(BigDecimal::compareTo, BigDecimal.class)
                .returns(30L, from(InvoiceProductLineResponseDTO::productId))
                .returns(new BigDecimal("0.510"), from(InvoiceProductLineResponseDTO::quantity))
                .returns("kg", from(InvoiceProductLineResponseDTO::unit))
                .returns(new BigDecimal("3.00"), from(InvoiceProductLineResponseDTO::unitPrice))
                .returns(new BigDecimal("1.53"), from(InvoiceProductLineResponseDTO::totalPrice));
    }

    @Test
    void invoiceTotalIsTheSumOfItsLineTotals() {
        givenMercadonaInvoice();

        assertThat(details.load(USER_ID, List.of(INVOICE_ID)).get(INVOICE_ID).total()).isEqualByComparingTo("5.61");
    }

    @Test
    void invoiceHeaderComesFromTheDocument() {
        givenMercadonaInvoice();

        assertThat(details.load(USER_ID, List.of(INVOICE_ID)).get(INVOICE_ID))
                .returns("Mercadona", from(ExpenseInvoiceDTO::vendorName))
                .returns(LocalDate.of(2025, 8, 31), from(ExpenseInvoiceDTO::purchaseDate))
                .returns("talao.pdf", from(ExpenseInvoiceDTO::originalFilename));
    }

    @Test
    void invoiceWithoutLinesTotalsZero() {
        when(documentRepository.findHeaders(USER_ID, List.of(INVOICE_ID)))
                .thenReturn(Collections.singletonList(new Object[]{INVOICE_ID, "Mercadona", LocalDate.of(2025, 8, 31), "talao.pdf"}));

        assertThat(details.load(USER_ID, List.of(INVOICE_ID)).get(INVOICE_ID).total()).isEqualByComparingTo("0.00");
    }

    @Test
    void invoicesThatAreNotTheUsersAreLeftOut() {
        assertThat(details.load(USER_ID, List.of(9L))).isEmpty();
    }

    @Test
    void totalRoundsToTheCent() {
        List<InvoiceProductLineResponseDTO> lines = List.of(
                line("A", "0.333"),
                line("B", "0.333")
        );

        assertThat(PurchaseInvoiceDetails.total(lines)).isEqualTo(new BigDecimal("0.67"));
    }

    private void givenMercadonaInvoice() {
        when(documentRepository.findHeaders(USER_ID, List.of(INVOICE_ID)))
                .thenReturn(Collections.singletonList(new Object[]{INVOICE_ID, "Mercadona", LocalDate.of(2025, 8, 31), "talao.pdf"}));
        when(lineRepository.findLinesOfDocuments(USER_ID, List.of(INVOICE_ID))).thenReturn(List.of(
                new Object[]{INVOICE_ID, 1L, null, "Melancia", BigDecimal.ONE, "un.",
                        new BigDecimal("4.08"), null, new BigDecimal("4.08"), null},
                new Object[]{INVOICE_ID, 2L, 30L, "Romã", new BigDecimal("0.510"), "kg",
                        new BigDecimal("3.00"), null, new BigDecimal("1.53"), null}
        ));
    }

    private static InvoiceProductLineResponseDTO line(String name, String total) {
        return new InvoiceProductLineResponseDTO(null, null, name, BigDecimal.ONE, "un.",
                new BigDecimal(total), null, new BigDecimal(total), null);
    }
}
