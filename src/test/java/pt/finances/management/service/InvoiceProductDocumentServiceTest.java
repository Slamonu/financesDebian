package pt.finances.management.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.mock.web.MockMultipartFile;
import pt.finances.management.dto.InvoiceProductDocumentResponseDTO;
import pt.finances.management.dto.InvoiceProductLineRequestDTO;
import pt.finances.management.dto.InvoiceProductLineResponseDTO;
import pt.finances.management.dto.UnitResponseDTO;
import pt.finances.management.entity.InvoiceProduct;
import pt.finances.management.entity.InvoiceProductDocument;
import pt.finances.management.entity.Product;
import pt.finances.management.entity.User;
import pt.finances.management.entity.Vendor;
import pt.finances.management.exception.ConflictException;
import pt.finances.management.exception.ResourceNotFoundException;
import pt.finances.management.repository.ExpenseRepository;
import pt.finances.management.repository.InvoiceProductDocumentRepository;
import pt.finances.management.repository.ProductRepository;
import pt.finances.management.repository.PurchaseInvoiceMatch;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import pt.finances.management.enums.ChangeEntityType;
import static org.assertj.core.api.Assertions.as;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.assertj.core.api.Assertions.from;
import static org.assertj.core.api.Assertions.tuple;
import static org.assertj.core.api.InstanceOfAssertFactories.list;
import static org.junit.jupiter.api.Named.named;
import static org.junit.jupiter.params.provider.Arguments.arguments;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for the purchase-invoice line rules: totals, rounding, discounts, units, purchase date and catalog links.
 * No Spring context; repositories and collaborating services are mocked.
 */
class InvoiceProductDocumentServiceTest {

    private static final long USER_ID = 1L;
    private static final long VENDOR_ID = 7L;
    private static final String PURCHASE_DATE = "2026-01-15";
    private static final ZoneId LISBON = ZoneId.of("Europe/Lisbon");

    private final CurrentUserService currentUserService = mock(CurrentUserService.class);
    private final ChangeHistoryService changeHistoryService = mock(ChangeHistoryService.class);
    private final InvoiceProductDocumentRepository documentRepository = mock(InvoiceProductDocumentRepository.class);
    private final UnitService unitService = mock(UnitService.class);
    private final VendorService vendorService = mock(VendorService.class);
    private final ProductRepository productRepository = mock(ProductRepository.class);
    private final ExpenseRepository expenseRepository = mock(ExpenseRepository.class);
    private final InvoiceProductDocumentService service = new InvoiceProductDocumentService(
            currentUserService, documentRepository, unitService, vendorService, productRepository, expenseRepository,
            changeHistoryService, new PurchaseInvoiceDuplicates(documentRepository), mock(ProductLinkService.class));
    private static final long DOCUMENT_ID = 501L;
    private final List<InvoiceProductDocument> savedDocuments = new ArrayList<>();

    private User user;
    private Vendor vendor;

    @BeforeEach
    void setUp() {
        user = new User();
        user.setId(USER_ID);
        vendor = new Vendor();
        vendor.setId(VENDOR_ID);
        vendor.setName("Repsol Makro Gaia");
        when(currentUserService.getAccountOwner()).thenReturn(user);
        when(vendorService.requireCurrentUserVendor(user, VENDOR_ID)).thenReturn(vendor);
        when(unitService.getCurrentUserUnits()).thenReturn(List.of(
                new UnitResponseDTO(1L, "un."),
                new UnitResponseDTO(2L, "kg"),
                new UnitResponseDTO(3L, "l")
        ));
        when(productRepository.findByUserIdAndNameIgnoreCase(any(), any())).thenReturn(Optional.empty());
        when(documentRepository.save(any(InvoiceProductDocument.class))).thenAnswer(invocation -> {
            InvoiceProductDocument document = invocation.getArgument(0);
            savedDocuments.add(document);
            return document;
        });
    }

    @ParameterizedTest(name = "{0} x {1} = {2}")
    @CsvSource({
            "30.94, 1.9392, 60.00",   // fuel receipt: 59.998848 rounds up to the charged 60.00
            "30.94, 1.939, 59.99",    // same litres at the pump price shown with 3 decimals
            "1.234, 2.99, 3.69",      // 3.68966
            "0.0010, 0.0050, 0.00",   // tiny amounts round to zero cents
            "3, 0.333, 1.00",         // 0.999
            "2.5, 1.005, 2.51"        // 2.5125: only the third decimal decides
    })
    void lineTotalIsQuantityTimesUnitPriceRoundedHalfUpToTheCent(String quantity, String unitPrice, String expectedTotal) {
        InvoiceProductDocumentResponseDTO response = save(line("Gasolina 95", quantity, "l", unitPrice, null, null));

        assertThat(response.products().get(0))
                .extracting(InvoiceProductLineResponseDTO::totalPrice, InvoiceProductLineResponseDTO::discountAmount)
                .usingComparatorForType(BigDecimal::compareTo, BigDecimal.class)
                .containsExactly(new BigDecimal(expectedTotal), null);
    }

    @Test
    void discountIsSubtractedFromTheRoundedGrossAmount() {
        InvoiceProductDocumentResponseDTO response = save(line("Bolacha Maria", "2", "un.", "1.65", "0.50", null));

        assertThat(response.products().get(0))
                .extracting(InvoiceProductLineResponseDTO::discountAmount, InvoiceProductLineResponseDTO::totalPrice)
                .usingComparatorForType(BigDecimal::compareTo, BigDecimal.class)
                .containsExactly(new BigDecimal("0.50"), new BigDecimal("2.80"));
    }

    @Test
    void discountIsRoundedToTheCentBeforeItIsSubtracted() {
        InvoiceProductDocumentResponseDTO response = save(line("Bolacha Maria", "2", "un.", "1.65", "0.125", null));

        assertThat(response.products().get(0))
                .extracting(InvoiceProductLineResponseDTO::discountAmount, InvoiceProductLineResponseDTO::totalPrice)
                .usingComparatorForType(BigDecimal::compareTo, BigDecimal.class)
                .containsExactly(new BigDecimal("0.13"), new BigDecimal("3.17"));
    }

    @Test
    void discountEqualToTheGrossAmountGivesAFreeLine() {
        InvoiceProductDocumentResponseDTO response = save(line("Agenda 2026", "1", "un.", "1.29", "1.29", "0"));

        assertThat(response.products().get(0).totalPrice()).isEqualByComparingTo("0.00");
    }

    @Test
    void discountThatRoundsToZeroIsStoredAsNoDiscount() {
        InvoiceProductDocumentResponseDTO response = save(line("Banana", "1", "kg", "1.29", "0.004", null));

        assertThat(response.products().get(0))
                .extracting(InvoiceProductLineResponseDTO::discountAmount, InvoiceProductLineResponseDTO::totalPrice)
                .usingComparatorForType(BigDecimal::compareTo, BigDecimal.class)
                .containsExactly(null, new BigDecimal("1.29"));
    }

    @Test
    void discountLargerThanTheGrossAmountIsRejected() {
        assertRejected(line("Banana", "1", "kg", "1.00", "1.01", null),
                "Product discount cannot be greater than quantity multiplied by unit price");
    }

    @Test
    void negativeDiscountIsRejected() {
        assertRejected(line("Banana", "1", "kg", "1.00", "-0.01", null), "Product discount cannot be negative");
    }

    @Test
    void submittedTotalIsAcceptedWhenItMatchesAfterRoundingToTheCent() {
        InvoiceProductDocumentResponseDTO response = save(line("Gasolina 95", "30.94", "l", "1.9392", null, "60.004"));

        assertThat(response.products().get(0).totalPrice()).isEqualByComparingTo("60.00");
    }

    @ParameterizedTest(name = "{0}: {6}")
    @CsvSource(delimiter = '|', value = {
            "Gasolina 95   | 30.94 | l   | 1.9392 |      | 59.99 | Product total price must equal quantity multiplied by unit price",
            "Bolacha Maria | 2     | un. | 1.65   | 0.50 | 3.30  | Product total price must equal quantity multiplied by unit price minus discount"
    })
    void submittedTotalThatDiffersFromTheCalculatedTotalIsRejected(String name, String quantity, String unit, String unitPrice,
                                                                  String discountAmount, String totalPrice, String message) {
        assertRejected(line(name, quantity, unit, unitPrice, discountAmount, totalPrice), message);
    }

    @ParameterizedTest(name = "quantity={0}, unit price={1}: {2}")
    @CsvSource({
            ",  1.29, Product quantity is required",
            "0, 1.29, Product quantity must be greater than zero",
            "1,     , Product unit price is required",
            "1, -1,   Product unit price must be greater than zero"
    })
    void quantityAndUnitPriceMustBePresentAndPositive(String quantity, String unitPrice, String message) {
        assertRejected(line("Banana", quantity, "kg", unitPrice, null, null), message);
    }

    @Test
    void unitIsMatchedIgnoringCaseAndStoredWithTheConfiguredSpelling() {
        InvoiceProductDocumentResponseDTO response = save(line("Banana", "1", "  KG ", "1.29", null, null));

        assertThat(response.products().get(0).unit()).isEqualTo("kg");
    }

    @ParameterizedTest(name = "unit \"{0}\": {1}")
    @CsvSource({
            "lata, Product unit must be one of your configured units",
            "' ',  Product unit is required"
    })
    void unknownOrMissingUnitIsRejected(String unit, String message) {
        assertRejected(line("Lata de atum", "1", unit, "1.00", null, null), message);
    }

    @Test
    void namesAndNotesAreTrimmedAndBlankNotesBecomeNull() {
        InvoiceProductLineRequestDTO request = line("  Banana  ", "1", "kg", "1.29", null, null);
        request.setNotes("   ");

        InvoiceProductDocumentResponseDTO response = save(request);

        assertThat(response.products().get(0))
                .returns("Banana", from(InvoiceProductLineResponseDTO::name))
                .returns(null, from(InvoiceProductLineResponseDTO::notes));
    }

    @Test
    void emptyLinesAreSkippedAndLineNumbersStaySequential() {
        List<InvoiceProductLineRequestDTO> lines = new ArrayList<>(Arrays.asList(
                line("Banana", "1", "kg", "1.29", null, null),
                null,
                line("Melancia", "1", "un.", "4.08", null, null)
        ));

        service.createDocumentForCurrentUser(pdf(), lines, VENDOR_ID, PURCHASE_DATE);

        assertThat(savedDocuments).singleElement()
                .extracting(InvoiceProductDocument::getProducts, as(list(InvoiceProduct.class)))
                .extracting(InvoiceProduct::getLineNumber, InvoiceProduct::getName)
                .containsExactly(
                        tuple(1, "Banana"),
                        tuple(2, "Melancia"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("linesWithoutProducts")
    void atLeastOneProductIsRequired(List<InvoiceProductLineRequestDTO> lines) {
        assertThatThrownBy(() -> service.createDocumentForCurrentUser(pdf(), lines, VENDOR_ID, PURCHASE_DATE))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Add at least one product");
    }

    @ParameterizedTest(name = "\"{0}\": {1}")
    @MethodSource("invalidPurchaseDates")
    void purchaseDateMustBeAValidIsoDateThatIsNotInTheFuture(String purchaseDate, String message) {
        List<InvoiceProductLineRequestDTO> lines = List.of(line("Banana", "1", "kg", "1.29", null, null));

        assertThatThrownBy(() -> service.createDocumentForCurrentUser(pdf(), lines, VENDOR_ID, purchaseDate))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(message);
    }

    @Test
    void purchaseDateOfTodayIsAcceptedAndStoredWithTheVendor() {
        String todayInLisbon = LocalDate.now(LISBON).toString();

        InvoiceProductDocumentResponseDTO response = service.createDocumentForCurrentUser(
                pdf(), List.of(line("Banana", "1", "kg", "1.29", null, null)), VENDOR_ID, " " + todayInLisbon + " ");

        assertThat(response)
                .returns(LocalDate.parse(todayInLisbon), from(InvoiceProductDocumentResponseDTO::purchaseDate))
                .returns(VENDOR_ID, from(InvoiceProductDocumentResponseDTO::vendorId))
                .returns("Repsol Makro Gaia", from(InvoiceProductDocumentResponseDTO::vendorName));
    }

    @Test
    void lineIsLinkedToTheCatalogProductWithTheSameNameIgnoringCase() {
        Product banana = product(30L, "Banana");
        when(productRepository.findByUserIdAndNameIgnoreCase(USER_ID, "BANANA")).thenReturn(Optional.of(banana));

        InvoiceProductDocumentResponseDTO response = save(line("BANANA", "1", "kg", "1.29", null, null));

        assertThat(response.products().get(0).productId()).isEqualTo(30L);
    }

    @Test
    void lineWithoutAMatchingCatalogProductStaysUnlinked() {
        InvoiceProductDocumentResponseDTO response = save(line("Produto novo", "1", "un.", "2.00", null, null));

        assertThat(response.products().get(0).productId()).isNull();
    }

    @Test
    void explicitProductIdMustBelongToTheCurrentUser() {
        InvoiceProductLineRequestDTO request = lineLinkedToAnotherUsersProduct();

        assertThatThrownBy(() -> save(request))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Product not found");
    }

    @Test
    void lineLinkedToAnotherUsersProductIsNotSaved() {
        InvoiceProductLineRequestDTO request = lineLinkedToAnotherUsersProduct();

        catchThrowable(() -> save(request));

        verify(documentRepository, never()).save(any());
    }

    @Test
    void explicitProductIdWinsOverTheNameMatch() {
        InvoiceProductLineRequestDTO request = line("Bananas da Madeira", "1", "kg", "1.29", null, null);
        request.setProductId(30L);
        when(productRepository.findByIdAndUserId(30L, USER_ID)).thenReturn(Optional.of(product(30L, "Banana")));

        InvoiceProductDocumentResponseDTO response = save(request);

        assertThat(response.products().get(0))
                .returns(30L, from(InvoiceProductLineResponseDTO::productId))
                .returns("Bananas da Madeira", from(InvoiceProductLineResponseDTO::name));
    }

    @ParameterizedTest(name = "{0}: {1}")
    @MethodSource("invalidUploads")
    void uploadMustBeANonEmptyPdfOrImage(MockMultipartFile file, String message) {
        List<InvoiceProductLineRequestDTO> lines = List.of(line("Banana", "1", "kg", "1.29", null, null));

        assertThatThrownBy(() -> service.createDocumentForCurrentUser(file, lines, VENDOR_ID, PURCHASE_DATE))
                .hasMessage(message);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidUploadFiles")
    void rejectedUploadIsNotSaved(MockMultipartFile file) {
        List<InvoiceProductLineRequestDTO> lines = List.of(line("Banana", "1", "kg", "1.29", null, null));

        catchThrowable(() -> service.createDocumentForCurrentUser(file, lines, VENDOR_ID, PURCHASE_DATE));

        verify(documentRepository, never()).save(any());
    }

    @Test
    void purchaseInvoiceStoresTheTypeDetectedFromItsContentNotTheDeclaredOne() {
        MockMultipartFile pdfCalledAnImage = new MockMultipartFile("file", "talao.png", "image/png",
                "%PDF-1.4".getBytes(StandardCharsets.UTF_8));

        service.createDocumentForCurrentUser(pdfCalledAnImage, List.of(line("Banana", "1", "kg", "1.29", null, null)),
                VENDOR_ID, PURCHASE_DATE);

        assertThat(savedDocuments).singleElement()
                .extracting(InvoiceProductDocument::getContentType)
                .isEqualTo("application/pdf");
    }

    @Test
    void pathCharactersAreRemovedFromTheStoredFilename() {
        MockMultipartFile file = new MockMultipartFile("file", "..\\recibos/talão.pdf", "application/pdf",
                "%PDF-1.4".getBytes(StandardCharsets.UTF_8));

        service.createDocumentForCurrentUser(file, List.of(line("Banana", "1", "kg", "1.29", null, null)),
                VENDOR_ID, PURCHASE_DATE);

        assertThat(savedDocuments).singleElement()
                .extracting(InvoiceProductDocument::getOriginalFilename)
                .isEqualTo(".._recibos_talão.pdf");
    }

    static Stream<Named<List<InvoiceProductLineRequestDTO>>> linesWithoutProducts() {
        return Stream.of(
                named("no lines", List.of()),
                named("only empty lines", Collections.singletonList(null)));
    }

    static Stream<Arguments> invalidPurchaseDates() {
        String tomorrowInLisbon = LocalDate.now(LISBON).plusDays(1).toString();
        return Stream.of(
                arguments(null, "Purchase date is required"),
                arguments("  ", "Purchase date is required"),
                arguments("15/01/2026", "Purchase date must be a valid date (YYYY-MM-DD)"),
                arguments("2026-02-30", "Purchase date must be a valid date (YYYY-MM-DD)"),
                arguments(tomorrowInLisbon, "Purchase date cannot be in the future"));
    }

    static Stream<Arguments> invalidUploads() {
        return Stream.of(
                arguments(named("no file", null), "Choose a PDF or image to upload"),
                arguments(named("empty PDF", new MockMultipartFile("file", "a.pdf", "application/pdf", new byte[0])),
                        "Choose a PDF or image to upload"),
                arguments(named("text file", new MockMultipartFile("file", "a.txt", "text/plain",
                        "x".getBytes(StandardCharsets.UTF_8))), "Only PDF, JPEG, PNG, and WebP files are supported"),
                arguments(named("HTML that claims to be a PDF", new MockMultipartFile("file", "a.pdf", "application/pdf",
                        "<html><script>".getBytes(StandardCharsets.UTF_8))), "Only PDF, JPEG, PNG, and WebP files are supported"));
    }

    static Stream<Object> invalidUploadFiles() {
        return invalidUploads().map(arguments -> arguments.get()[0]);
    }

    @Test
    void deletingAPurchaseInvoiceUsedByAnExpenseIsRejected() {
        givenStoredDocumentUsedByAnExpense();

        assertThatThrownBy(() -> service.deleteDocumentForCurrentUser(DOCUMENT_ID))
                .isInstanceOf(ConflictException.class)
                .hasMessage("This purchase invoice is used by an expense. Delete that expense first.");
    }

    @Test
    void deletingAPurchaseInvoiceUsedByAnExpenseKeepsIt() {
        givenStoredDocumentUsedByAnExpense();

        catchThrowable(() -> service.deleteDocumentForCurrentUser(DOCUMENT_ID));

        verify(documentRepository, never()).delete(any(InvoiceProductDocument.class));
    }

    @Test
    void deletingAPurchaseInvoiceWithoutExpenseDeletesIt() {
        InvoiceProductDocument document = storedDocument();
        when(documentRepository.findByIdAndUserId(DOCUMENT_ID, USER_ID)).thenReturn(Optional.of(document));

        service.deleteDocumentForCurrentUser(DOCUMENT_ID);

        verify(documentRepository).delete(document);
    }

    @Test
    void listedPurchaseInvoicesCarryTheirTotalAndTheExpenseCreatedFromThem() {
        when(documentRepository.findAllByUserIdOrderByUploadedAtDescIdDesc(USER_ID)).thenReturn(List.of(storedDocument()));
        when(expenseRepository.findInvoiceDocumentLinks(USER_ID))
                .thenReturn(Collections.singletonList(new Object[]{DOCUMENT_ID, 42L}));

        assertThat(service.getCurrentUserDocuments())
                .singleElement()
                .usingComparatorForType(BigDecimal::compareTo, BigDecimal.class)
                .returns(new BigDecimal("19.54"), from(InvoiceProductDocumentResponseDTO::total))
                .returns(42L, from(InvoiceProductDocumentResponseDTO::expenseId));
    }

    @Test
    void listedPurchaseInvoicesWithoutExpenseHaveNoExpenseId() {
        when(documentRepository.findAllByUserIdOrderByUploadedAtDescIdDesc(USER_ID)).thenReturn(List.of(storedDocument()));

        assertThat(service.getCurrentUserDocuments())
                .singleElement()
                .returns(null, from(InvoiceProductDocumentResponseDTO::expenseId));
    }

    private void givenStoredDocumentUsedByAnExpense() {
        when(documentRepository.findByIdAndUserId(DOCUMENT_ID, USER_ID)).thenReturn(Optional.of(storedDocument()));
        when(expenseRepository.existsByInvoiceProductDocumentId(DOCUMENT_ID)).thenReturn(true);
    }

    private InvoiceProductDocument storedDocument() {
        InvoiceProductDocument document = new InvoiceProductDocument();
        document.setId(DOCUMENT_ID);
        document.setUser(user);
        document.setVendor(vendor);
        document.setPurchaseDate(LocalDate.parse(PURCHASE_DATE));
        document.setOriginalFilename("receipt.pdf");
        document.setProducts(List.of(
                storedLine(document, "Gasolina 95", "4.08"),
                storedLine(document, "Lavagem", "15.46")
        ));
        return document;
    }

    private static InvoiceProduct storedLine(InvoiceProductDocument document, String name, String total) {
        InvoiceProduct line = new InvoiceProduct();
        line.setDocument(document);
        line.setName(name);
        line.setQuantity(BigDecimal.ONE);
        line.setUnit("un.");
        line.setUnitPrice(new BigDecimal(total));
        line.setTotalPrice(new BigDecimal(total));
        return line;
    }

    private InvoiceProductDocumentResponseDTO save(InvoiceProductLineRequestDTO request) {
        return service.createDocumentForCurrentUser(pdf(), List.of(request), VENDOR_ID, PURCHASE_DATE);
    }

    private void assertRejected(InvoiceProductLineRequestDTO request, String message) {
        assertThatThrownBy(() -> save(request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(message);
    }

    private InvoiceProductLineRequestDTO lineLinkedToAnotherUsersProduct() {
        InvoiceProductLineRequestDTO request = line("Banana", "1", "kg", "1.29", null, null);
        request.setProductId(99L);
        when(productRepository.findByIdAndUserId(99L, USER_ID)).thenReturn(Optional.empty());
        return request;
    }

    private static InvoiceProductLineRequestDTO line(String name, String quantity, String unit, String unitPrice,
                                                     String discountAmount, String totalPrice) {
        InvoiceProductLineRequestDTO request = new InvoiceProductLineRequestDTO();
        request.setName(name);
        request.setQuantity(decimal(quantity));
        request.setUnit(unit);
        request.setUnitPrice(decimal(unitPrice));
        request.setDiscountAmount(decimal(discountAmount));
        request.setTotalPrice(decimal(totalPrice));
        return request;
    }

    private static BigDecimal decimal(String value) {
        return value == null ? null : new BigDecimal(value);
    }

    private static Product product(long id, String name) {
        Product product = new Product();
        product.setId(id);
        product.setName(name);
        return product;
    }

    private static MockMultipartFile pdf() {
        return new MockMultipartFile("file", "receipt.pdf", "application/pdf", "%PDF-1.4".getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void aDeletedPurchaseInvoiceIsInTheHistory() {
        InvoiceProductDocument document = storedDocument();
        when(documentRepository.findByIdAndUserId(DOCUMENT_ID, USER_ID)).thenReturn(Optional.of(document));

        service.deleteDocumentForCurrentUser(DOCUMENT_ID);

        verify(changeHistoryService).recordDeleted(org.mockito.ArgumentMatchers.eq(ChangeEntityType.PURCHASE_INVOICE),
                org.mockito.ArgumentMatchers.eq(document.getId()), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.anyMap());
    }

    @Test
    void aNewPurchaseInvoiceIsInTheHistory() {
        service.createDocumentForCurrentUser(pdf(), List.of(line("Banana", "1", "kg", "1.29", null, null)), VENDOR_ID,
                LocalDate.now(LISBON).toString());

        verify(changeHistoryService).recordCreated(org.mockito.ArgumentMatchers.eq(ChangeEntityType.PURCHASE_INVOICE),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.argThat(fields -> "1".equals(fields.get("lines"))));
    }

    // ---- #17: the same purchase invoice can't be saved twice (INV-PUR-8, INV-PUR-9)

    @Test
    void aSavedPurchaseInvoiceKeepsTheSha256OfItsFile() {
        save(line("Banana", "1", "kg", "1.29", null, null));

        assertThat(savedDocuments).singleElement()
                .returns(PurchaseInvoiceFingerprints.sha256Hex(pdf()), from(InvoiceProductDocument::getFileSha256));
    }

    @Test
    void aSavedPurchaseInvoiceKeepsItsAtcudNormalised() {
        saveWithAtcud(" abcd1234 - 5 ");

        assertThat(savedDocuments).singleElement()
                .returns("ABCD1234-5", from(InvoiceProductDocument::getAtcud));
    }

    @Test
    void aPurchaseInvoiceWithoutAnAtcudKeepsNone() {
        saveWithAtcud("  ");

        assertThat(savedDocuments).singleElement()
                .returns(null, from(InvoiceProductDocument::getAtcud));
    }

    @Test
    void theSameFileCantBeSavedTwice() {
        givenSavedWithTheSameFile();

        assertThatThrownBy(() -> save(line("Banana", "1", "kg", "1.29", null, null)))
                .isInstanceOf(ConflictException.class)
                .hasMessage("This file was already saved as a purchase invoice (Repsol Makro Gaia, 2026-01-15)");
    }

    @Test
    void aSecondCopyOfAFileIsNotStored() {
        givenSavedWithTheSameFile();

        catchThrowable(() -> save(line("Banana", "1", "kg", "1.29", null, null)));

        verify(documentRepository, never()).save(any(InvoiceProductDocument.class));
    }

    @Test
    void theSameAtcudCantBeSavedTwice() {
        when(documentRepository.findSavedWithAtcud(USER_ID, "ABCD1234-5"))
                .thenReturn(List.of(new PurchaseInvoiceMatch(9L, "Repsol Makro Gaia", LocalDate.parse(PURCHASE_DATE))));

        assertThatThrownBy(() -> saveWithAtcud("abcd1234-5"))
                .isInstanceOf(ConflictException.class)
                .hasMessage("A purchase invoice with ATCUD ABCD1234-5 was already saved (Repsol Makro Gaia, 2026-01-15)");
    }

    @Test
    void aDuplicateWithoutVendorOrDateIsNamedByItsNumber() {
        when(documentRepository.findSavedWithFile(USER_ID, PurchaseInvoiceFingerprints.sha256Hex(pdf())))
                .thenReturn(List.of(new PurchaseInvoiceMatch(9L, null, null)));

        assertThatThrownBy(() -> save(line("Banana", "1", "kg", "1.29", null, null)))
                .hasMessage("This file was already saved as a purchase invoice (#9)");
    }

    @Test
    void anAtcudThatDoesNotLookLikeOneIsRejected() {
        assertThatThrownBy(() -> saveWithAtcud("ATCUD"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("ATCUD must look like ABCD1234-123");
    }

    private void givenSavedWithTheSameFile() {
        when(documentRepository.findSavedWithFile(USER_ID, PurchaseInvoiceFingerprints.sha256Hex(pdf())))
                .thenReturn(List.of(new PurchaseInvoiceMatch(9L, "Repsol Makro Gaia", LocalDate.parse(PURCHASE_DATE))));
    }

    private InvoiceProductDocumentResponseDTO saveWithAtcud(String atcud) {
        return service.createDocumentForCurrentUser(pdf(), List.of(line("Banana", "1", "kg", "1.29", null, null)),
                VENDOR_ID, PURCHASE_DATE, atcud);
    }
}
