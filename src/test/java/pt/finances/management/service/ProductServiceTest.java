package pt.finances.management.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import pt.finances.management.dto.ProductPurchaseSummaryDTO;
import pt.finances.management.dto.ProductRequestDTO;
import pt.finances.management.dto.ProductResponseDTO;
import pt.finances.management.entity.FinanceCategory;
import pt.finances.management.entity.FinanceUnit;
import pt.finances.management.entity.Product;
import pt.finances.management.entity.User;
import pt.finances.management.enums.CategoryType;
import pt.finances.management.exception.ConflictException;
import pt.finances.management.exception.ResourceNotFoundException;
import pt.finances.management.repository.FinanceCategoryRepository;
import pt.finances.management.repository.FinanceUnitRepository;
import pt.finances.management.repository.InvoiceProductRepository;
import pt.finances.management.repository.ProductRepository;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import pt.finances.management.enums.ChangeEntityType;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.assertj.core.api.Assertions.from;
import static org.junit.jupiter.api.Named.named;
import static org.junit.jupiter.params.provider.Arguments.arguments;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for the product catalog rules and the "Bought at" purchase summaries.
 */
class ProductServiceTest {

    private static final long USER_ID = 1L;
    private static final long BANANA_ID = 30L;

    private final CurrentUserService currentUserService = mock(CurrentUserService.class);
    private final ChangeHistoryService changeHistoryService = mock(ChangeHistoryService.class);
    private final ProductRepository productRepository = mock(ProductRepository.class);
    private final FinanceCategoryRepository categoryRepository = mock(FinanceCategoryRepository.class);
    private final FinanceUnitRepository unitRepository = mock(FinanceUnitRepository.class);
    private final InvoiceProductRepository invoiceProductRepository = mock(InvoiceProductRepository.class);
    private final ProductService service = new ProductService(
            currentUserService, productRepository, categoryRepository, unitRepository, invoiceProductRepository,
            changeHistoryService);

    private User user;
    private FinanceCategory fruit;
    private FinanceUnit kg;

    @BeforeEach
    void setUp() {
        user = new User();
        user.setId(USER_ID);
        FinanceCategory supermarket = category(6L, "Supermercado", CategoryType.EXPENSE, null);
        fruit = category(20L, "Frutas e legumes", CategoryType.EXPENSE, supermarket);
        kg = new FinanceUnit();
        kg.setId(2L);
        kg.setName("kg");
        when(currentUserService.getAccountOwner()).thenReturn(user);
        when(categoryRepository.findByIdAndUserId(20L, USER_ID)).thenReturn(Optional.of(fruit));
        when(unitRepository.findByIdAndUserId(2L, USER_ID)).thenReturn(Optional.of(kg));
        when(productRepository.findByUserIdAndNameIgnoreCase(any(), any())).thenReturn(Optional.empty());
        when(productRepository.save(any(Product.class))).thenAnswer(invocation -> {
            Product product = invocation.getArgument(0);
            product.setId(BANANA_ID);
            return product;
        });
    }

    @Test
    void purchasesAreSummarisedPerVendorWithTheLatestPriceFirstSeen() {
        List<ProductPurchaseSummaryDTO> purchases = bananaPurchasesAtTwoVendorsAndOneUnknownVendor();

        assertThat(purchases.get(0))
                .usingRecursiveComparison()
                .withComparatorForType(BigDecimal::compareTo, BigDecimal.class)
                .isEqualTo(new ProductPurchaseSummaryDTO(10L, "Mercadona", 2, LocalDate.parse("2026-03-01"),
                        new BigDecimal("1.29"), new BigDecimal("1.29"), "kg"));
    }

    @Test
    void purchasesAreCountedPerVendorIncludingPurchasesWithoutAVendor() {
        List<ProductPurchaseSummaryDTO> purchases = bananaPurchasesAtTwoVendorsAndOneUnknownVendor();

        assertThat(purchases)
                .extracting(ProductPurchaseSummaryDTO::purchaseCount)
                .containsExactly(2L, 1L, 1L);
    }

    @Test
    void pricePaidPerUnitSpreadsTheLineDiscountOverTheQuantity() {
        List<ProductPurchaseSummaryDTO> purchases = bananaPurchasesAtTwoVendorsAndOneUnknownVendor();

        // 1.65 - 0.50 / 3 = 1.483333... -> 1.4833
        assertThat(purchases.get(1).lastPricePaidPerUnit()).isEqualByComparingTo("1.4833");
    }

    @Test
    void purchasesWithoutAVendorAreSummarisedWithoutVendorIdOrName() {
        List<ProductPurchaseSummaryDTO> purchases = bananaPurchasesAtTwoVendorsAndOneUnknownVendor();

        assertThat(purchases.get(2))
                .extracting(ProductPurchaseSummaryDTO::vendorId, ProductPurchaseSummaryDTO::vendorName)
                .containsOnlyNulls();
    }

    @Test
    void lineWithoutDiscountReportsExactlyItsShelfPrice() {
        givenCatalog(banana());
        // 1.9 kg x 1.29 = 2.451 -> 2.45; dividing the rounded total would give 1.2895, not the shelf price.
        givenPurchaseRows(row(10L, "Mercadona", "2026-03-01", "1.9", "kg", "1.29", "2.45", "0.00"));

        ProductPurchaseSummaryDTO purchase = service.getCurrentUserProducts().get(0).purchases().get(0);

        assertThat(purchase.lastPricePaidPerUnit()).isEqualByComparingTo("1.29");
    }

    @Test
    void productWithoutPurchasesHasAnEmptyHistory() {
        ProductResponseDTO response = bananaWithoutPurchases();

        assertThat(response.purchases()).isEmpty();
    }

    @Test
    void productListingShowsTheFullCategoryPathAndTheUnitName() {
        ProductResponseDTO response = bananaWithoutPurchases();

        assertThat(response)
                .returns("Supermercado / Frutas e legumes", from(ProductResponseDTO::categoryPath))
                .returns("kg", from(ProductResponseDTO::unitName));
    }

    @Test
    void createTrimsTheNameAndKeepsBlankNotesEmpty() {
        ProductResponseDTO response = service.createProductForCurrentUser(request("  Banana  ", 20L, 2L, "1.29", "   "));

        assertThat(response)
                .extracting(ProductResponseDTO::id, ProductResponseDTO::name, ProductResponseDTO::notes,
                        ProductResponseDTO::defaultUnitPrice, ProductResponseDTO::purchases)
                .usingComparatorForType(BigDecimal::compareTo, BigDecimal.class)
                .containsExactly(BANANA_ID, "Banana", null, new BigDecimal("1.29"), List.of());
    }

    @Test
    void defaultPriceIsOptional() {
        ProductResponseDTO response = service.createProductForCurrentUser(request("Banana", 20L, 2L, null, null));

        assertThat(response.defaultUnitPrice()).isNull();
    }

    @Test
    void defaultPriceMustBePositiveWhenGiven() {
        assertThatThrownBy(() -> service.createProductForCurrentUser(request("Banana", 20L, 2L, "0", null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Product default unit price must be greater than zero");
    }

    @Test
    void duplicateNameIgnoringCaseIsAConflict() {
        ProductRequestDTO request = requestDuplicatingTheBananaName();

        assertThatThrownBy(() -> service.createProductForCurrentUser(request))
                .isInstanceOf(ConflictException.class)
                .hasMessage("Product already exists");
    }

    @Test
    void duplicateNameIgnoringCaseIsNotSaved() {
        ProductRequestDTO request = requestDuplicatingTheBananaName();

        catchThrowable(() -> service.createProductForCurrentUser(request));

        verify(productRepository, never()).save(any());
    }

    @Test
    void renamingAProductToItsOwnNameIsNotAConflict() {
        Product banana = banana();
        when(productRepository.findByIdAndUserId(BANANA_ID, USER_ID)).thenReturn(Optional.of(banana));
        when(productRepository.findByUserIdAndNameIgnoreCase(USER_ID, "banana")).thenReturn(Optional.of(banana));
        when(invoiceProductRepository.findLinkedPurchaseRows(USER_ID)).thenReturn(List.of());

        ProductResponseDTO response = service.updateProductForCurrentUser(BANANA_ID, request("banana", 20L, 2L, "1.35", null));

        assertThat(response)
                .extracting(ProductResponseDTO::name, ProductResponseDTO::defaultUnitPrice)
                .usingComparatorForType(BigDecimal::compareTo, BigDecimal.class)
                .containsExactly("banana", new BigDecimal("1.35"));
    }

    @ParameterizedTest(name = "{0}: {2}")
    @MethodSource("invalidCategories")
    void categoryMustBeAnExpenseCategoryOfTheCurrentUser(Long categoryId, Class<? extends Exception> exceptionType,
                                                         String message) {
        FinanceCategory salary = category(11L, "Salário", CategoryType.INCOME, null);
        when(categoryRepository.findByIdAndUserId(11L, USER_ID)).thenReturn(Optional.of(salary));
        when(categoryRepository.findByIdAndUserId(99L, USER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.createProductForCurrentUser(request("Banana", categoryId, 2L, null, null)))
                .isInstanceOf(exceptionType)
                .hasMessage(message);
    }

    @ParameterizedTest(name = "{0}: {2}")
    @MethodSource("invalidUnits")
    void unitMustBelongToTheCurrentUser(Long unitId, Class<? extends Exception> exceptionType, String message) {
        when(unitRepository.findByIdAndUserId(99L, USER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.createProductForCurrentUser(request("Banana", 20L, unitId, null, null)))
                .isInstanceOf(exceptionType)
                .hasMessage(message);
    }

    @Test
    void deletingAnotherUsersProductIsNotFound() {
        givenBananaBelongsToAnotherUser();

        assertThatThrownBy(() -> service.deleteProductForCurrentUser(BANANA_ID))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Product not found");
    }

    @Test
    void deletingAnotherUsersProductDeletesNothing() {
        givenBananaBelongsToAnotherUser();

        catchThrowable(() -> service.deleteProductForCurrentUser(BANANA_ID));

        verify(productRepository, never()).delete(any());
    }

    static Stream<Arguments> invalidCategories() {
        return Stream.of(
                arguments(named("income category", 11L), IllegalArgumentException.class,
                        "Product category must be an expense category"),
                arguments(named("unknown category", 99L), ResourceNotFoundException.class, "Category not found"),
                arguments(named("no category", null), IllegalArgumentException.class, "Product category is required"));
    }

    static Stream<Arguments> invalidUnits() {
        return Stream.of(
                arguments(named("unknown unit", 99L), ResourceNotFoundException.class, "Unit not found"),
                arguments(named("no unit", null), IllegalArgumentException.class, "Product unit is required"));
    }

    private List<ProductPurchaseSummaryDTO> bananaPurchasesAtTwoVendorsAndOneUnknownVendor() {
        givenCatalog(banana());
        // Rows arrive newest purchase first, as the repository query orders them.
        givenPurchaseRows(
                row(10L, "Mercadona", "2026-03-01", "1.9", "kg", "1.29", "2.45", null),
                row(20L, "Lidl Penafiel", "2026-02-15", "3", "kg", "1.65", "4.45", "0.50"),
                row(10L, "Mercadona", "2026-02-01", "1", "kg", "1.19", "1.19", null),
                row(null, null, null, "2", "kg", "1.00", "2.00", null)
        );
        return service.getCurrentUserProducts().get(0).purchases();
    }

    private ProductResponseDTO bananaWithoutPurchases() {
        givenCatalog(banana());
        givenPurchaseRows();
        return service.getCurrentUserProducts().get(0);
    }

    private ProductRequestDTO requestDuplicatingTheBananaName() {
        when(productRepository.findByUserIdAndNameIgnoreCase(USER_ID, "BANANA")).thenReturn(Optional.of(banana()));
        return request("BANANA", 20L, 2L, "1.29", null);
    }

    private void givenBananaBelongsToAnotherUser() {
        when(productRepository.findByIdAndUserId(BANANA_ID, USER_ID)).thenReturn(Optional.empty());
    }

    private void givenCatalog(Product... products) {
        when(productRepository.findAllByUserIdOrderByNameAsc(USER_ID)).thenReturn(List.of(products));
    }

    private void givenPurchaseRows(Object[]... rows) {
        when(invoiceProductRepository.findLinkedPurchaseRows(USER_ID)).thenReturn(List.of(rows));
    }

    /**
     * Same column order as {@link InvoiceProductRepository#findLinkedPurchaseRows(Long)}:
     * productId, vendorId, vendorName, purchaseDate, uploadedAt, quantity, unit, unitPrice, totalPrice, discountAmount.
     */
    private static Object[] row(Long vendorId, String vendorName, String purchaseDate, String quantity, String unit,
                                String unitPrice, String totalPrice, String discountAmount) {
        return new Object[]{
                BANANA_ID,
                vendorId,
                vendorName,
                purchaseDate == null ? null : LocalDate.parse(purchaseDate),
                Instant.parse("2026-03-02T10:00:00Z"),
                new BigDecimal(quantity),
                unit,
                new BigDecimal(unitPrice),
                new BigDecimal(totalPrice),
                discountAmount == null ? null : new BigDecimal(discountAmount)
        };
    }

    private Product banana() {
        Product product = new Product();
        product.setId(BANANA_ID);
        product.setName("Banana");
        product.setCategory(fruit);
        product.setUnit(kg);
        product.setUser(user);
        product.setDefaultUnitPrice(new BigDecimal("1.29"));
        return product;
    }

    private FinanceCategory category(long id, String name, CategoryType type, FinanceCategory parent) {
        FinanceCategory category = new FinanceCategory();
        category.setId(id);
        category.setName(name);
        category.setType(type);
        category.setParentCategory(parent);
        category.setUser(user);
        return category;
    }

    private static ProductRequestDTO request(String name, Long categoryId, Long unitId, String price, String notes) {
        ProductRequestDTO request = new ProductRequestDTO();
        request.setName(name);
        request.setCategoryId(categoryId);
        request.setUnitId(unitId);
        request.setDefaultUnitPrice(price == null ? null : new BigDecimal(price));
        request.setNotes(notes);
        return request;
    }

    @Test
    void aNewProductIsInTheHistory() {
        service.createProductForCurrentUser(request("Banana", 20L, 2L, "1.29", null));

        verify(changeHistoryService).recordCreated(org.mockito.ArgumentMatchers.eq(ChangeEntityType.PRODUCT),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.eq("Banana"),
                org.mockito.ArgumentMatchers.argThat(fields -> "1.29".equals(fields.get("defaultUnitPrice"))));
    }
}
