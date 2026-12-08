package pt.finances.management.service;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import pt.finances.management.dto.DuplicatePurchaseInvoiceDTO;
import pt.finances.management.dto.InvoiceImportDraftDTO;
import pt.finances.management.dto.InvoiceImportLineItemDraftDTO;
import pt.finances.management.dto.InvoiceImportTaxDraftDTO;
import pt.finances.management.invoice.model.Amounts;
import pt.finances.management.invoice.model.ConfidenceScore;
import pt.finances.management.invoice.model.ConfidenceSummary;
import pt.finances.management.invoice.model.DocumentData;
import pt.finances.management.invoice.model.ExtractionMetadata;
import pt.finances.management.invoice.model.ExtractionWarning;
import pt.finances.management.invoice.model.FiscalData;
import pt.finances.management.invoice.model.InvoiceExtractionResult;
import pt.finances.management.invoice.model.LineItem;
import pt.finances.management.invoice.model.PartyData;
import pt.finances.management.invoice.model.ReconciliationCheck;
import pt.finances.management.invoice.model.ReconciliationCheckStatus;
import pt.finances.management.invoice.model.ReviewInfo;
import pt.finances.management.invoice.model.ReviewState;
import pt.finances.management.invoice.model.TaxBreakdown;
import pt.finances.management.invoice.model.ValidationResult;
import pt.finances.management.invoice.model.WarningCode;
import pt.finances.management.invoice.model.WarningSeverity;
import pt.finances.management.entity.User;
import pt.finances.management.repository.InvoiceProductDocumentRepository;
import pt.finances.management.repository.PurchaseInvoiceMatch;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.from;
import static org.assertj.core.api.InstanceOfAssertFactories.list;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class InvoiceImportDraftServiceTest {

    private final InvoiceProductListingService listingService = mock(InvoiceProductListingService.class);
    private final CurrentUserService currentUserService = mock(CurrentUserService.class);
    private final InvoiceProductDocumentRepository documentRepository = mock(InvoiceProductDocumentRepository.class);
    private final InvoiceImportDraftService service = new InvoiceImportDraftService(
            listingService, currentUserService, new PurchaseInvoiceDuplicates(documentRepository));

    @Test
    void mapsDocumentFieldsToDraft() {
        assertThat(draft())
                .returns("receipt.pdf", from(InvoiceImportDraftDTO::originalFilename))
                .returns("Mercado Local", from(InvoiceImportDraftDTO::merchant))
                .returns("501234567", from(InvoiceImportDraftDTO::merchantNif))
                .returns("FT 2026/42", from(InvoiceImportDraftDTO::invoiceNumber))
                .returns("2026-09-27", from(InvoiceImportDraftDTO::invoiceDate));
    }

    @Test
    void mapsTotalsToDraft() {
        assertThat(draft())
                .usingComparatorForType(BigDecimal::compareTo, BigDecimal.class)
                .returns(new BigDecimal("10.00"), from(InvoiceImportDraftDTO::subtotal))
                .returns(new BigDecimal("2.30"), from(InvoiceImportDraftDTO::taxTotal))
                .returns(new BigDecimal("12.30"), from(InvoiceImportDraftDTO::total));
    }

    @Test
    void requiresReviewWhenExtractionNeedsReview() {
        assertThat(draft().reviewRequired()).isTrue();
    }

    @Test
    void collectsDocumentAndLineItemReviewReasons() {
        assertThat(draft().reviewReasons()).contains("Totals do not reconcile", "1 line item(s) need review");
    }

    @Test
    void reportsFailedReconciliationChecksAsValidationMessages() {
        assertThat(draft().validationMessages()).anyMatch(message -> message.contains("TOTAL_CHECK failed"));
    }

    @Test
    void keepsExtractionWarningMessages() {
        assertThat(draft().warnings()).contains("OCR used because no embedded text was available.");
    }

    @Test
    void mapsTaxBreakdownToDraft() {
        assertThat(draft().taxes())
                .singleElement()
                .usingComparatorForType(BigDecimal::compareTo, BigDecimal.class)
                .returns(new BigDecimal("23"), from(InvoiceImportTaxDraftDTO::rate))
                .returns(new BigDecimal("2.30"), from(InvoiceImportTaxDraftDTO::taxAmount));
    }

    @Test
    void mapsLineItemValuesToDraft() {
        assertThat(draft().lineItems())
                .singleElement()
                .usingComparatorForType(BigDecimal::compareTo, BigDecimal.class)
                .returns("Coffee beans", from(InvoiceImportLineItemDraftDTO::productName))
                .returns(new BigDecimal("2"), from(InvoiceImportLineItemDraftDTO::quantity))
                .returns(new BigDecimal("5.0000"), from(InvoiceImportLineItemDraftDTO::unitPrice))
                .returns(new BigDecimal("10.00"), from(InvoiceImportLineItemDraftDTO::finalAmount));
    }

    @Test
    void flagsLowConfidenceLineItemForReview() {
        assertThat(draft().lineItems())
                .singleElement()
                .returns(true, from(InvoiceImportLineItemDraftDTO::needsReview));
    }

    @Test
    void explainsWhyLineItemNeedsReview() {
        assertThat(draft().lineItems())
                .singleElement()
                .extracting(InvoiceImportLineItemDraftDTO::reviewReasons, list(String.class))
                .contains("Low extraction confidence");
    }

    @Test
    void draftReportsTheTypeDetectedFromTheContentNotTheDeclaredOne() {
        MockMultipartFile pdfCalledAnImage = new MockMultipartFile("file", "receipt.jpg", MediaType.IMAGE_JPEG_VALUE,
                "%PDF-1.4".getBytes());

        assertThat(service.toDraft(pdfCalledAnImage, extraction()).contentType()).isEqualTo("application/pdf");
    }

    @Test
    void keepsRawOcrTextForReview() {
        assertThat(draft().rawOcrText()).contains("TOTAL 12,30");
    }

    // ---- #17: the draft says when the same invoice was already saved as a purchase invoice

    @Test
    void draftCarriesTheAtcudReadFromTheInvoice() {
        assertThat(service.toDraft(receipt(), extraction(" jfbtxrks-77 ")).atcud()).isEqualTo("JFBTXRKS-77");
    }

    @Test
    void draftLeavesOutAnAtcudThatDoesNotLookLikeOne() {
        assertThat(service.toDraft(receipt(), extraction("ATCUD")).atcud()).isNull();
    }

    @Test
    void aDraftOfANewInvoiceIsNotADuplicate() {
        assertThat(createDraft("JFBTXRKS-77").duplicateOf()).isNull();
    }

    @Test
    void aDraftOfAFileAlreadySavedPointsToTheSavedInvoice() {
        when(documentRepository.findSavedWithFile(eq(1L), anyString()))
                .thenReturn(List.of(new PurchaseInvoiceMatch(9L, "Mercadona Paços de Ferreira", LocalDate.of(2026, 11, 30))));

        assertThat(createDraft(null).duplicateOf()).isEqualTo(new DuplicatePurchaseInvoiceDTO(
                9L, "Mercadona Paços de Ferreira", LocalDate.of(2026, 11, 30), "SAME_FILE"));
    }

    @Test
    void aDraftWithAnAtcudAlreadySavedPointsToTheSavedInvoice() {
        when(documentRepository.findSavedWithAtcud(1L, "JFBTXRKS-77"))
                .thenReturn(List.of(new PurchaseInvoiceMatch(9L, "Mercadona Paços de Ferreira", LocalDate.of(2026, 11, 30))));

        assertThat(createDraft("JFBTXRKS-77").duplicateOf()).isEqualTo(new DuplicatePurchaseInvoiceDTO(
                9L, "Mercadona Paços de Ferreira", LocalDate.of(2026, 11, 30), "SAME_ATCUD"));
    }

    private InvoiceImportDraftDTO createDraft(String atcud) {
        User owner = new User();
        owner.setId(1L);
        when(currentUserService.getAccountOwner()).thenReturn(owner);
        MockMultipartFile file = receipt();
        when(listingService.extractProductListing(file)).thenReturn(extraction(atcud));
        return service.createDraft(file);
    }

    private static MockMultipartFile receipt() {
        return new MockMultipartFile("file", "receipt.pdf", MediaType.APPLICATION_PDF_VALUE, "%PDF-1.4".getBytes());
    }

    private InvoiceImportDraftDTO draft() {
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "receipt.pdf",
                MediaType.APPLICATION_PDF_VALUE,
                "%PDF-1.4".getBytes()
        );

        return service.toDraft(file, extraction());
    }

    private InvoiceExtractionResult extraction() {
        return extraction(null);
    }

    private InvoiceExtractionResult extraction(String atcud) {
        return new InvoiceExtractionResult(
                "invoice-extraction-v1",
                new DocumentData("INVOICE", "FT 2026/42", null, "2026-09-27", null, null, "EUR", "pt-PT"),
                new PartyData("Mercado Local", null, null, 0.92, List.of()),
                new PartyData("Cliente", "999888777", null, 0.71, List.of()),
                new Amounts(
                        new BigDecimal("10.00"),
                        null,
                        null,
                        new BigDecimal("10.00"),
                        new BigDecimal("2.30"),
                        new BigDecimal("12.30"),
                        new BigDecimal("12.30"),
                        null,
                        null
                ),
                List.of(new TaxBreakdown("PT", "IVA", new BigDecimal("23"), new BigDecimal("10.00"), new BigDecimal("2.30"), 0.82, List.of())),
                List.of(new LineItem(
                        "line-1",
                        "product",
                        "Coffee beans",
                        new BigDecimal("2"),
                        "kg",
                        null,
                        null,
                        null,
                        null,
                        null,
                        new BigDecimal("23"),
                        null,
                        0.62,
                        List.of(),
                        null,
                        null,
                        "Coffee beans",
                        "Coffee beans",
                        null,
                        null,
                        null,
                        new BigDecimal("10.00"),
                        Map.of(),
                        List.of()
                )),
                List.of(),
                List.of(),
                List.of(),
                new FiscalData("501234567", "999888777", atcud, null, null, null, 0.8, List.of()),
                null,
                List.of(),
                null,
                new ExtractionMetadata(
                        "invoice-extraction-v1",
                        MediaType.APPLICATION_PDF_VALUE,
                        "por+eng",
                        "por+eng",
                        Map.of(),
                        List.of("OCR"),
                        List.of()
                ),
                new ValidationResult(
                        null,
                        List.of(new ReconciliationCheck(
                                "TOTAL_CHECK",
                                ReconciliationCheckStatus.FAILED,
                                new BigDecimal("12.30"),
                                new BigDecimal("12.00"),
                                new BigDecimal("0.30"),
                                new BigDecimal("0.01"),
                                List.of(),
                                List.of("Totals do not reconcile")
                        )),
                        List.of(),
                        List.of(),
                        List.of("Totals do not reconcile"),
                        List.of()
                ),
                new ConfidenceSummary(null, null, null, null, null, new ConfidenceScore(0.76, List.of())),
                List.of(new ExtractionWarning(
                        WarningCode.NO_EMBEDDED_PDF_TEXT,
                        WarningSeverity.INFO,
                        "/evidence/rawText",
                        "OCR used because no embedded text was available.",
                        List.of(),
                        "Review OCR output"
                )),
                new ReviewInfo(ReviewState.NEEDS_REVIEW, true, List.of("Totals do not reconcile"), List.of()),
                List.of(),
                "2026-09-27",
                "EUR",
                new BigDecimal("10.00"),
                new BigDecimal("2.30"),
                new BigDecimal("12.30"),
                null,
                "Mercado Local\nTOTAL 12,30"
        );
    }
}
