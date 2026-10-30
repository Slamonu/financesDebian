package pt.finances.management.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockMultipartFile;
import pt.finances.management.dto.InvoiceProductDocumentResponseDTO;
import pt.finances.management.dto.InvoiceProductLineRequestDTO;
import pt.finances.management.dto.UnitResponseDTO;
import pt.finances.management.entity.InvoiceProduct;
import pt.finances.management.entity.InvoiceProductDocument;
import pt.finances.management.entity.Product;
import pt.finances.management.entity.User;
import pt.finances.management.entity.Vendor;
import pt.finances.management.exception.ResourceNotFoundException;
import pt.finances.management.repository.InvoiceProductDocumentRepository;
import pt.finances.management.repository.ProductRepository;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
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

    private final CurrentUserService currentUserService = mock(CurrentUserService.class);
    private final InvoiceProductDocumentRepository documentRepository = mock(InvoiceProductDocumentRepository.class);
    private final UnitService unitService = mock(UnitService.class);
    private final VendorService vendorService = mock(VendorService.class);
    private final ProductRepository productRepository = mock(ProductRepository.class);
    private final InvoiceProductDocumentService service = new InvoiceProductDocumentService(
            currentUserService, documentRepository, unitService, vendorService, productRepository);

    private User user;
    private Vendor vendor;

    @BeforeEach
    void setUp() {
        user = new User();
        user.setId(USER_ID);
        vendor = new Vendor();
        vendor.setId(VENDOR_ID);
        vendor.setName("Repsol Makro Gaia");
        when(currentUserService.getCurrentUser()).thenReturn(user);
        when(vendorService.requireCurrentUserVendor(user, VENDOR_ID)).thenReturn(vendor);
        when(unitService.getCurrentUserUnits()).thenReturn(List.of(
                new UnitResponseDTO(1L, "un."),
                new UnitResponseDTO(2L, "kg"),
                new UnitResponseDTO(3L, "l")
        ));
        when(productRepository.findByUserIdAndNameIgnoreCase(any(), any())).thenReturn(Optional.empty());
        when(documentRepository.save(any(InvoiceProductDocument.class))).thenAnswer(invocation -> invocation.getArgument(0));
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

        assertThat(response.products().get(0).totalPrice()).isEqualByComparingTo(expectedTotal);
        assertThat(response.products().get(0).discountAmount()).isNull();
    }

    @Test
    void discountIsSubtractedFromTheRoundedGrossAmount() {
        InvoiceProductDocumentResponseDTO response = save(line("Bolacha Maria", "2", "un.", "1.65", "0.50", null));

        assertThat(response.products().get(0).discountAmount()).isEqualByComparingTo("0.50");
        assertThat(response.products().get(0).totalPrice()).isEqualByComparingTo("2.80");
    }

    @Test
    void discountIsRoundedToTheCentBeforeItIsSubtracted() {
        InvoiceProductDocumentResponseDTO response = save(line("Bolacha Maria", "2", "un.", "1.65", "0.125", null));

        assertThat(response.products().get(0).discountAmount()).isEqualByComparingTo("0.13");
        assertThat(response.products().get(0).totalPrice()).isEqualByComparingTo("3.17");
    }

    @Test
    void discountEqualToTheGrossAmountGivesAFreeLine() {
        InvoiceProductDocumentResponseDTO response = save(line("Agenda 2026", "1", "un.", "1.29", "1.29", "0"));

        assertThat(response.products().get(0).totalPrice()).isEqualByComparingTo("0.00");
    }

    @Test
    void discountThatRoundsToZeroIsStoredAsNoDiscount() {
        InvoiceProductDocumentResponseDTO response = save(line("Banana", "1", "kg", "1.29", "0.004", null));

        assertThat(response.products().get(0).discountAmount()).isNull();
        assertThat(response.products().get(0).totalPrice()).isEqualByComparingTo("1.29");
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

    @Test
    void submittedTotalThatDiffersFromTheCalculatedTotalIsRejected() {
        assertRejected(line("Gasolina 95", "30.94", "l", "1.9392", null, "59.99"),
                "Product total price must equal quantity multiplied by unit price");
        assertRejected(line("Bolacha Maria", "2", "un.", "1.65", "0.50", "3.30"),
                "Product total price must equal quantity multiplied by unit price minus discount");
    }

    @Test
    void quantityAndUnitPriceMustBePresentAndPositive() {
        assertRejected(line("Banana", null, "kg", "1.29", null, null), "Product quantity is required");
        assertRejected(line("Banana", "0", "kg", "1.29", null, null), "Product quantity must be greater than zero");
        assertRejected(line("Banana", "1", "kg", null, null, null), "Product unit price is required");
        assertRejected(line("Banana", "1", "kg", "-1", null, null), "Product unit price must be greater than zero");
    }

    @Test
    void unitIsMatchedIgnoringCaseAndStoredWithTheConfiguredSpelling() {
        InvoiceProductDocumentResponseDTO response = save(line("Banana", "1", "  KG ", "1.29", null, null));

        assertThat(response.products().get(0).unit()).isEqualTo("kg");
    }

    @Test
    void unknownOrMissingUnitIsRejected() {
        assertRejected(line("Lata de atum", "1", "lata", "1.00", null, null),
                "Product unit must be one of your configured units");
        assertRejected(line("Lata de atum", "1", " ", "1.00", null, null), "Product unit is required");
    }

    @Test
    void namesAndNotesAreTrimmedAndBlankNotesBecomeNull() {
        InvoiceProductLineRequestDTO request = line("  Banana  ", "1", "kg", "1.29", null, null);
        request.setNotes("   ");

        InvoiceProductDocumentResponseDTO response = save(request);

        assertThat(response.products().get(0).name()).isEqualTo("Banana");
        assertThat(response.products().get(0).notes()).isNull();
    }

    @Test
    void emptyLinesAreSkippedAndLineNumbersStaySequential() {
        List<InvoiceProductLineRequestDTO> lines = new ArrayList<>(Arrays.asList(
                line("Banana", "1", "kg", "1.29", null, null),
                null,
                line("Melancia", "1", "un.", "4.08", null, null)
        ));

        service.createDocumentForCurrentUser(pdf(), lines, VENDOR_ID, PURCHASE_DATE);

        assertThat(savedDocument().getProducts())
                .extracting(InvoiceProduct::getLineNumber, InvoiceProduct::getName)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(1, "Banana"),
                        org.assertj.core.groups.Tuple.tuple(2, "Melancia"));
    }

    @Test
    void atLeastOneProductIsRequired() {
        assertThatThrownBy(() -> service.createDocumentForCurrentUser(pdf(), List.of(), VENDOR_ID, PURCHASE_DATE))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Add at least one product");
        List<InvoiceProductLineRequestDTO> onlyNulls = new ArrayList<>();
        onlyNulls.add(null);
        assertThatThrownBy(() -> service.createDocumentForCurrentUser(pdf(), onlyNulls, VENDOR_ID, PURCHASE_DATE))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Add at least one product");
    }

    @Test
    void purchaseDateMustBeAValidIsoDateThatIsNotInTheFuture() {
        String tomorrowInLisbon = LocalDate.now(ZoneId.of("Europe/Lisbon")).plusDays(1).toString();

        assertPurchaseDateRejected(null, "Purchase date is required");
        assertPurchaseDateRejected("  ", "Purchase date is required");
        assertPurchaseDateRejected("15/01/2026", "Purchase date must be a valid date (YYYY-MM-DD)");
        assertPurchaseDateRejected("2026-02-30", "Purchase date must be a valid date (YYYY-MM-DD)");
        assertPurchaseDateRejected(tomorrowInLisbon, "Purchase date cannot be in the future");
    }

    @Test
    void purchaseDateOfTodayIsAcceptedAndStoredWithTheVendor() {
        String todayInLisbon = LocalDate.now(ZoneId.of("Europe/Lisbon")).toString();

        InvoiceProductDocumentResponseDTO response = service.createDocumentForCurrentUser(
                pdf(), List.of(line("Banana", "1", "kg", "1.29", null, null)), VENDOR_ID, " " + todayInLisbon + " ");

        assertThat(response.purchaseDate()).isEqualTo(LocalDate.parse(todayInLisbon));
        assertThat(response.vendorId()).isEqualTo(VENDOR_ID);
        assertThat(response.vendorName()).isEqualTo("Repsol Makro Gaia");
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
        InvoiceProductLineRequestDTO request = line("Banana", "1", "kg", "1.29", null, null);
        request.setProductId(99L);
        when(productRepository.findByIdAndUserId(99L, USER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.createDocumentForCurrentUser(pdf(), List.of(request), VENDOR_ID, PURCHASE_DATE))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Product not found");
        verify(documentRepository, never()).save(any());
    }

    @Test
    void explicitProductIdWinsOverTheNameMatch() {
        InvoiceProductLineRequestDTO request = line("Bananas da Madeira", "1", "kg", "1.29", null, null);
        request.setProductId(30L);
        when(productRepository.findByIdAndUserId(30L, USER_ID)).thenReturn(Optional.of(product(30L, "Banana")));

        InvoiceProductDocumentResponseDTO response = save(request);

        assertThat(response.products().get(0).productId()).isEqualTo(30L);
        assertThat(response.products().get(0).name()).isEqualTo("Bananas da Madeira");
    }

    @Test
    void uploadMustBeANonEmptyPdfOrImage() {
        List<InvoiceProductLineRequestDTO> lines = List.of(line("Banana", "1", "kg", "1.29", null, null));
        MockMultipartFile empty = new MockMultipartFile("file", "a.pdf", "application/pdf", new byte[0]);
        MockMultipartFile text = new MockMultipartFile("file", "a.txt", "text/plain", "x".getBytes(StandardCharsets.UTF_8));

        assertThatThrownBy(() -> service.createDocumentForCurrentUser(null, lines, VENDOR_ID, PURCHASE_DATE))
                .hasMessage("Choose a PDF or image to upload");
        assertThatThrownBy(() -> service.createDocumentForCurrentUser(empty, lines, VENDOR_ID, PURCHASE_DATE))
                .hasMessage("Choose a PDF or image to upload");
        assertThatThrownBy(() -> service.createDocumentForCurrentUser(text, lines, VENDOR_ID, PURCHASE_DATE))
                .hasMessage("Only PDF, JPEG, PNG, and WebP files are supported");
        verify(documentRepository, never()).save(any());
    }

    @Test
    void pathCharactersAreRemovedFromTheStoredFilename() {
        MockMultipartFile file = new MockMultipartFile("file", "..\\recibos/talão.pdf", "application/pdf",
                "%PDF-1.4".getBytes(StandardCharsets.UTF_8));

        service.createDocumentForCurrentUser(file, List.of(line("Banana", "1", "kg", "1.29", null, null)),
                VENDOR_ID, PURCHASE_DATE);

        assertThat(savedDocument().getOriginalFilename()).isEqualTo(".._recibos_talão.pdf");
    }

    private InvoiceProductDocumentResponseDTO save(InvoiceProductLineRequestDTO request) {
        return service.createDocumentForCurrentUser(pdf(), List.of(request), VENDOR_ID, PURCHASE_DATE);
    }

    private void assertRejected(InvoiceProductLineRequestDTO request, String message) {
        assertThatThrownBy(() -> save(request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(message);
    }

    private void assertPurchaseDateRejected(String purchaseDate, String message) {
        List<InvoiceProductLineRequestDTO> lines = List.of(line("Banana", "1", "kg", "1.29", null, null));
        assertThatThrownBy(() -> service.createDocumentForCurrentUser(pdf(), lines, VENDOR_ID, purchaseDate))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(message);
    }

    private InvoiceProductDocument savedDocument() {
        ArgumentCaptor<InvoiceProductDocument> captor = ArgumentCaptor.forClass(InvoiceProductDocument.class);
        verify(documentRepository).save(captor.capture());
        return captor.getValue();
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
}
