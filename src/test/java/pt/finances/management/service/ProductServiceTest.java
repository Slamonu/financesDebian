package pt.finances.management.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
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
    private final ProductRepository productRepository = mock(ProductRepository.class);
    private final FinanceCategoryRepository categoryRepository = mock(FinanceCategoryRepository.class);
    private final FinanceUnitRepository unitRepository = mock(FinanceUnitRepository.class);
    private final InvoiceProductRepository invoiceProductRepository = mock(InvoiceProductRepository.class);
    private final ProductService service = new ProductService(
            currentUserService, productRepository, categoryRepository, unitRepository, invoiceProductRepository);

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
        when(currentUserService.getCurrentUser()).thenReturn(user);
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
        givenCatalog(banana());
        // Rows arrive newest purchase first, as the repository query orders them.
        givenPurchaseRows(
                row(10L, "Mercadona", "2026-03-01", "1.9", "kg", "1.29", "2.45", null),
                row(20L, "Lidl Penafiel", "2026-02-15", "3", "kg", "1.65", "4.45", "0.50"),
                row(10L, "Mercadona", "2026-02-01", "1", "kg", "1.19", "1.19", null),
                row(null, null, null, "2", "kg", "1.00", "2.00", null)
        );

        List<ProductPurchaseSummaryDTO> purchases = service.getCurrentUserProducts().get(0).purchases();

        assertThat(purchases).hasSize(3);
        assertThat(purchases.get(0)).satisfies(mercadona -> {
            assertThat(mercadona.vendorId()).isEqualTo(10L);
            assertThat(mercadona.vendorName()).isEqualTo("Mercadona");
            assertThat(mercadona.purchaseCount()).isEqualTo(2);
            assertThat(mercadona.lastPurchaseDate()).isEqualTo(LocalDate.parse("2026-03-01"));
            assertThat(mercadona.lastUnitPrice()).isEqualByComparingTo("1.29");
            assertThat(mercadona.lastPricePaidPerUnit()).isEqualByComparingTo("1.29");
            assertThat(mercadona.unit()).isEqualTo("kg");
        });
        assertThat(purchases.get(1)).satisfies(lidl -> {
            assertThat(lidl.purchaseCount()).isEqualTo(1);
            // 1.65 - 0.50 / 3 = 1.483333... -> 1.4833
            assertThat(lidl.lastPricePaidPerUnit()).isEqualByComparingTo("1.4833");
        });
        assertThat(purchases.get(2)).satisfies(unknownVendor -> {
            assertThat(unknownVendor.vendorId()).isNull();
            assertThat(unknownVendor.vendorName()).isNull();
            assertThat(unknownVendor.purchaseCount()).isEqualTo(1);
        });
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
        givenCatalog(banana());
        givenPurchaseRows();

        ProductResponseDTO response = service.getCurrentUserProducts().get(0);

        assertThat(response.purchases()).isEmpty();
        assertThat(response.categoryPath()).isEqualTo("Supermercado / Frutas e legumes");
        assertThat(response.unitName()).isEqualTo("kg");
    }

    @Test
    void createTrimsTheNameAndKeepsBlankNotesEmpty() {
        ProductResponseDTO response = service.createProductForCurrentUser(request("  Banana  ", 20L, 2L, "1.29", "   "));

        assertThat(response.id()).isEqualTo(BANANA_ID);
        assertThat(response.name()).isEqualTo("Banana");
        assertThat(response.notes()).isNull();
        assertThat(response.defaultUnitPrice()).isEqualByComparingTo("1.29");
        assertThat(response.purchases()).isEmpty();
    }

    @Test
    void defaultPriceIsOptionalButMustBePositiveWhenGiven() {
        assertThat(service.createProductForCurrentUser(request("Banana", 20L, 2L, null, null)).defaultUnitPrice()).isNull();
        assertThatThrownBy(() -> service.createProductForCurrentUser(request("Banana", 20L, 2L, "0", null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Product default unit price must be greater than zero");
    }

    @Test
    void duplicateNameIgnoringCaseIsAConflict() {
        when(productRepository.findByUserIdAndNameIgnoreCase(USER_ID, "BANANA")).thenReturn(Optional.of(banana()));

        assertThatThrownBy(() -> service.createProductForCurrentUser(request("BANANA", 20L, 2L, "1.29", null)))
                .isInstanceOf(ConflictException.class)
                .hasMessage("Product already exists");
        verify(productRepository, never()).save(any());
    }

    @Test
    void renamingAProductToItsOwnNameIsNotAConflict() {
        Product banana = banana();
        when(productRepository.findByIdAndUserId(BANANA_ID, USER_ID)).thenReturn(Optional.of(banana));
        when(productRepository.findByUserIdAndNameIgnoreCase(USER_ID, "banana")).thenReturn(Optional.of(banana));
        when(invoiceProductRepository.findLinkedPurchaseRows(USER_ID)).thenReturn(List.of());

        ProductResponseDTO response = service.updateProductForCurrentUser(BANANA_ID, request("banana", 20L, 2L, "1.35", null));

        assertThat(response.name()).isEqualTo("banana");
        assertThat(response.defaultUnitPrice()).isEqualByComparingTo("1.35");
    }

    @Test
    void categoryMustBeAnExpenseCategoryOfTheCurrentUser() {
        FinanceCategory salary = category(11L, "Salário", CategoryType.INCOME, null);
        when(categoryRepository.findByIdAndUserId(11L, USER_ID)).thenReturn(Optional.of(salary));
        when(categoryRepository.findByIdAndUserId(99L, USER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.createProductForCurrentUser(request("Banana", 11L, 2L, null, null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Product category must be an expense category");
        assertThatThrownBy(() -> service.createProductForCurrentUser(request("Banana", 99L, 2L, null, null)))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Category not found");
        assertThatThrownBy(() -> service.createProductForCurrentUser(request("Banana", null, 2L, null, null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Product category is required");
    }

    @Test
    void unitMustBelongToTheCurrentUser() {
        when(unitRepository.findByIdAndUserId(99L, USER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.createProductForCurrentUser(request("Banana", 20L, 99L, null, null)))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Unit not found");
        assertThatThrownBy(() -> service.createProductForCurrentUser(request("Banana", 20L, null, null, null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Product unit is required");
    }

    @Test
    void deletingAnotherUsersProductIsNotFound() {
        when(productRepository.findByIdAndUserId(BANANA_ID, USER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.deleteProductForCurrentUser(BANANA_ID))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Product not found");
        verify(productRepository, never()).delete(any());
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
}
