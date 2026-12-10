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
import pt.finances.management.invoice.processing.FiscalDataExtractionService;
import pt.finances.management.invoice.processing.FiscalExtractionResult;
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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class InvoiceImportDraftServiceTest {

    private final InvoiceProductListingService listingService = mock(InvoiceProductListingService.class);
    private final CurrentUserService currentUserService = mock(CurrentUserService.class);
    private final InvoiceProductDocumentRepository documentRepository = mock(InvoiceProductDocumentRepository.class);
    private final FiscalDataExtractionService fiscalDataExtractionService = mock(FiscalDataExtractionService.class);
    private final InvoiceImportDraftService service = new InvoiceImportDraftService(
            listingService, fiscalDataExtractionService, currentUserService, new PurchaseInvoiceDuplicates(documentRepository));

    /* Reads QR text the way the app does, to build the fiscal data a draft gets (#109). */
    private final FiscalDataExtractionService qrReader = new FiscalDataExtractionService(1, "220");

    /* The fiscal QR code of a real Mercadona receipt: total 19.54, VAT 2.07 (#109). */
    private static final String FISCAL_QR = "A:514038942*B:123456789*C:PT*D:FS*E:N*F:20250831*G:FS 70280142025001/037113"
            + "*H:JJ956W3K-037113*I1:PT*I3:11.41*I4:0.68*I7:6.06*I8:1.39*N:2.07*O:19.54*Q:uWHJ*R:2794";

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

    // ---- #109: the fiscal QR code is the source of the header values; OCR never overrides it

    @Test
    void draftTakesTheTotalFromTheFiscalQr() {
        assertThat(qrDraft().total()).isEqualByComparingTo("19.54");
    }

    @Test
    void draftTakesTheVatTotalFromTheFiscalQr() {
        assertThat(qrDraft().taxTotal()).isEqualByComparingTo("2.07");
    }

    @Test
    void draftTakesTheMerchantNifFromTheFiscalQr() {
        assertThat(qrDraft().merchantNif()).isEqualTo("514038942");
    }

    @Test
    void draftTakesTheCustomerNifFromTheFiscalQr() {
        assertThat(qrDraft().customerNif()).isEqualTo("123456789");
    }

    @Test
    void draftKeepsTheOcrCustomerNifWhenTheQrNamesTheFinalConsumer() {
        assertThat(qrDraft(FISCAL_QR.replace("B:123456789", "B:999999990")).customerNif()).isEqualTo("999888777");
    }

    @Test
    void draftTakesTheInvoiceNumberFromTheFiscalQr() {
        assertThat(qrDraft().invoiceNumber()).isEqualTo("FS 70280142025001/037113");
    }

    @Test
    void draftTakesTheInvoiceDateFromTheFiscalQr() {
        assertThat(qrDraft().invoiceDate()).isEqualTo("2025-08-31");
    }

    @Test
    void draftTakesTheAtcudFromTheFiscalQr() {
        assertThat(qrDraft().atcud()).isEqualTo("JJ956W3K-037113");
    }

    @Test
    void draftSaysTheHeaderValuesCameFromTheFiscalQr() {
        assertThat(qrDraft().warnings()).contains("Header values were taken from the invoice's fiscal QR code.");
    }

    @Test
    void draftWarnsWhenOcrReadADifferentTotalThanTheQr() {
        assertThat(qrDraft().warnings()).contains("Total: OCR read 12.30, the fiscal QR code says 19.54. The QR code value is used.");
    }

    @Test
    void draftWarnsWhenOcrReadADifferentMerchantNifThanTheQr() {
        assertThat(qrDraft().warnings())
                .contains("Merchant NIF: OCR read 501234567, the fiscal QR code says 514038942. The QR code value is used.");
    }

    @Test
    void draftDoesNotWarnAboutAValueOcrReadTheSameAsTheQr() {
        assertThat(qrDraft(FISCAL_QR.replace("A:514038942", "A:501234567")).warnings())
                .noneMatch(warning -> warning.startsWith("Merchant NIF:"));
    }

    @Test
    void draftSaysWhenNoFiscalQrCouldBeRead() {
        assertThat(service.toDraft(receipt(), extraction(), qrReader.fromQrText(null, "")).warnings())
                .contains("No fiscal QR code could be read: every header value comes from OCR, so check them against the invoice.");
    }

    @Test
    void draftKeepsTheOcrTotalWhenNoFiscalQrCouldBeRead() {
        assertThat(service.toDraft(receipt(), extraction(), qrReader.fromQrText(null, "")).total()).isEqualByComparingTo("12.30");
    }

    @Test
    void creatingADraftReadsTheFiscalQrOfTheUploadedFile() {
        assertThat(createDraftWithFiscalQr().total()).isEqualByComparingTo("19.54");
    }

    @Test
    void aDraftWithTheQrAtcudAlreadySavedPointsToTheSavedInvoice() {
        when(documentRepository.findSavedWithAtcud(1L, "JJ956W3K-037113"))
                .thenReturn(List.of(new PurchaseInvoiceMatch(9L, "Mercadona Paços de Ferreira", LocalDate.of(2025, 8, 31))));

        assertThat(createDraftWithFiscalQr().duplicateOf()).isEqualTo(new DuplicatePurchaseInvoiceDTO(
                9L, "Mercadona Paços de Ferreira", LocalDate.of(2025, 8, 31), "SAME_ATCUD"));
    }

    // ---- #22: the draft of a file, as the benchmark measures it, without the account's duplicate check

    @Test
    void draftForGivesTheDraftOfAFileWithoutLookingForDuplicates() {
        MockMultipartFile file = receipt();
        when(listingService.extractProductListing(file)).thenReturn(extraction());
        when(fiscalDataExtractionService.extract(any(), any())).thenReturn(qrReader.fromQrText(FISCAL_QR, ""));

        assertThat(service.draftFor(file).total()).isEqualByComparingTo("19.54");
    }

    // ---- #109: the lines are checked against the total, and VAT summary rows don't pass as products

    @Test
    void draftNeedsReviewWhenItsLinesDoNotAddUpToTheTotal() {
        assertThat(qrDraft().reviewReasons()).contains("The lines add up to 10.00, but the invoice total is 19.54.");
    }

    @Test
    void draftWhoseLinesAddUpToTheTotalHasNoLineTotalReason() {
        assertThat(qrDraft(FISCAL_QR.replace("O:19.54", "O:10.00")).reviewReasons())
                .noneMatch(reason -> reason.startsWith("The lines add up to"));
    }

    @Test
    void aLineThatLooksLikeAVatSummaryRowIsFlagged() {
        assertThat(lineReasons("B 6% 11,41 0,68 12,09")).contains("Looks like a row of the VAT summary, not a product");
    }

    @Test
    void aVatSummaryRowGarbledByOcrIsFlagged() {
        assertThat(lineReasons("B Of 44")).contains("Looks like a row of the VAT summary, not a product");
    }

    @Test
    void aVatSummaryRowAfterAStrayBarIsFlagged() {
        assertThat(lineReasons("| D 23% 6,06 1,39 7,45")).contains("Looks like a row of the VAT summary, not a product");
    }

    @Test
    void aProductLineIsNotFlaggedAsAVatSummaryRow() {
        assertThat(lineReasons("1 PANADOS FRANGO")).doesNotContain("Looks like a row of the VAT summary, not a product");
    }

    @Test
    void aProductWithAPercentageInItsNameIsNotFlaggedAsAVatSummaryRow() {
        assertThat(lineReasons("IOGURTE GREGO 0% GORDURA")).doesNotContain("Looks like a row of the VAT summary, not a product");
    }

    @Test
    void aLineFlaggedAsAVatSummaryRowNeedsReview() {
        assertThat(service.toDraft(receipt(), extraction(null, "B Of 44")).lineItems())
                .singleElement()
                .returns(true, from(InvoiceImportLineItemDraftDTO::needsReview));
    }

    private List<String> lineReasons(String lineName) {
        return service.toDraft(receipt(), extraction(null, lineName)).lineItems().get(0).reviewReasons();
    }

    private InvoiceImportDraftDTO qrDraft() {
        return qrDraft(FISCAL_QR);
    }

    private InvoiceImportDraftDTO qrDraft(String qrText) {
        return service.toDraft(receipt(), extraction(), qrReader.fromQrText(qrText, ""));
    }

    private InvoiceImportDraftDTO createDraftWithFiscalQr() {
        User owner = new User();
        owner.setId(1L);
        when(currentUserService.getAccountOwner()).thenReturn(owner);
        MockMultipartFile file = receipt();
        when(listingService.extractProductListing(file)).thenReturn(extraction());
        when(fiscalDataExtractionService.extract(any(), any())).thenReturn(qrReader.fromQrText(FISCAL_QR, ""));
        return service.createDraft(file);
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
        return extraction(atcud, "Coffee beans");
    }

    private InvoiceExtractionResult extraction(String atcud, String lineName) {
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
                        lineName,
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
                        lineName,
                        lineName,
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
