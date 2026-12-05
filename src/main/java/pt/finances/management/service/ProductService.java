package pt.finances.management.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.finances.management.dto.ProductPurchaseSummaryDTO;
import pt.finances.management.dto.ProductRequestDTO;
import pt.finances.management.dto.ProductResponseDTO;
import pt.finances.management.entity.FinanceCategory;
import pt.finances.management.entity.FinanceUnit;
import pt.finances.management.entity.Product;
import pt.finances.management.entity.User;
import pt.finances.management.enums.CategoryType;
import pt.finances.management.enums.ChangeEntityType;
import pt.finances.management.exception.ConflictException;
import pt.finances.management.exception.ResourceNotFoundException;
import pt.finances.management.repository.FinanceCategoryRepository;
import pt.finances.management.repository.FinanceUnitRepository;
import pt.finances.management.repository.InvoiceProductRepository;
import pt.finances.management.repository.ProductRepository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class ProductService {

    private final CurrentUserService currentUserService;
    private final ProductRepository productRepository;
    private final FinanceCategoryRepository categoryRepository;
    private final FinanceUnitRepository unitRepository;
    private final InvoiceProductRepository invoiceProductRepository;
    private final ChangeHistoryService changeHistoryService;

    public ProductService(CurrentUserService currentUserService,
                          ProductRepository productRepository,
                          FinanceCategoryRepository categoryRepository,
                          FinanceUnitRepository unitRepository,
                          InvoiceProductRepository invoiceProductRepository,
                          ChangeHistoryService changeHistoryService) {
        this.currentUserService = currentUserService;
        this.productRepository = productRepository;
        this.categoryRepository = categoryRepository;
        this.unitRepository = unitRepository;
        this.invoiceProductRepository = invoiceProductRepository;
        this.changeHistoryService = changeHistoryService;
    }

    @Transactional(readOnly = true)
    public List<ProductResponseDTO> getCurrentUserProducts() {
        User user = currentUserService.getAccountOwner();
        Map<Long, List<ProductPurchaseSummaryDTO>> purchasesByProduct = purchaseSummariesByProduct(user.getId());
        return productRepository.findAllByUserIdOrderByNameAsc(user.getId()).stream()
                .map(product -> toResponse(product, purchasesByProduct.getOrDefault(product.getId(), List.of())))
                .toList();
    }

    @Transactional
    public ProductResponseDTO createProductForCurrentUser(ProductRequestDTO request) {
        User user = currentUserService.getAccountOwner();
        String name = normalizeRequiredText(request.getName(), 255, "Product name is required");
        productRepository.findByUserIdAndNameIgnoreCase(user.getId(), name)
                .ifPresent(existing -> {
                    throw new ConflictException("Product already exists");
                });

        Product product = productRepository.save(Product.builder()
                .name(name)
                .category(resolveCategory(user, request.getCategoryId()))
                .unit(resolveUnit(user, request.getUnitId()))
                .defaultUnitPrice(normalizePositivePrice(request.getDefaultUnitPrice()))
                .notes(normalizeOptionalText(request.getNotes(), 255, "Product notes must be 255 characters or fewer"))
                .user(user)
                .build());
        changeHistoryService.recordCreated(ChangeEntityType.PRODUCT, product.getId(), product.getName(),
                ChangeSnapshots.product(product));
        return toResponse(product, List.of());
    }

    @Transactional
    public ProductResponseDTO updateProductForCurrentUser(Long productId, ProductRequestDTO request) {
        User user = currentUserService.getAccountOwner();
        Product product = productRepository.findByIdAndUserId(productId, user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Product not found"));
        String name = normalizeRequiredText(request.getName(), 255, "Product name is required");
        productRepository.findByUserIdAndNameIgnoreCase(user.getId(), name)
                .filter(existing -> !existing.getId().equals(product.getId()))
                .ifPresent(existing -> {
                    throw new ConflictException("Product already exists");
                });

        Map<String, String> before = ChangeSnapshots.product(product);
        product.setName(name);
        product.setCategory(resolveCategory(user, request.getCategoryId()));
        product.setUnit(resolveUnit(user, request.getUnitId()));
        product.setDefaultUnitPrice(normalizePositivePrice(request.getDefaultUnitPrice()));
        product.setNotes(normalizeOptionalText(request.getNotes(), 255, "Product notes must be 255 characters or fewer"));
        changeHistoryService.recordUpdated(ChangeEntityType.PRODUCT, product.getId(), product.getName(),
                before, ChangeSnapshots.product(product));
        return toResponse(product, purchaseSummariesByProduct(user.getId()).getOrDefault(product.getId(), List.of()));
    }

    @Transactional
    public void deleteProductForCurrentUser(Long productId) {
        User user = currentUserService.getAccountOwner();
        Product product = productRepository.findByIdAndUserId(productId, user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Product not found"));
        productRepository.delete(product);
        changeHistoryService.recordDeleted(ChangeEntityType.PRODUCT, product.getId(), product.getName(),
                ChangeSnapshots.product(product));
    }

    private FinanceCategory resolveCategory(User user, Long categoryId) {
        if (categoryId == null) {
            throw new IllegalArgumentException("Product category is required");
        }
        FinanceCategory category = categoryRepository.findByIdAndUserId(categoryId, user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Category not found"));
        if (category.getType() != CategoryType.EXPENSE) {
            throw new IllegalArgumentException("Product category must be an expense category");
        }
        return category;
    }

    private FinanceUnit resolveUnit(User user, Long unitId) {
        if (unitId == null) {
            throw new IllegalArgumentException("Product unit is required");
        }
        return unitRepository.findByIdAndUserId(unitId, user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Unit not found"));
    }

    /**
     * Groups the user's linked purchase lines per product and vendor. Rows arrive newest purchase first,
     * so the first row seen for a (product, vendor) pair holds the latest price.
     */
    private Map<Long, List<ProductPurchaseSummaryDTO>> purchaseSummariesByProduct(Long userId) {
        Map<Long, Map<Long, Object[]>> latestByProductAndVendor = new LinkedHashMap<>();
        Map<String, Long> counts = new HashMap<>();
        for (Object[] row : invoiceProductRepository.findLinkedPurchaseRows(userId)) {
            Long productId = (Long) row[0];
            Long vendorId = (Long) row[1];
            Long vendorKey = vendorId == null ? -1L : vendorId;
            counts.merge(productId + ":" + vendorKey, 1L, Long::sum);
            latestByProductAndVendor
                    .computeIfAbsent(productId, key -> new LinkedHashMap<>())
                    .putIfAbsent(vendorKey, row);
        }
        Map<Long, List<ProductPurchaseSummaryDTO>> result = new HashMap<>();
        latestByProductAndVendor.forEach((productId, byVendor) -> {
            List<ProductPurchaseSummaryDTO> summaries = new ArrayList<>();
            byVendor.forEach((vendorKey, row) -> summaries.add(new ProductPurchaseSummaryDTO(
                    (Long) row[1],
                    (String) row[2],
                    counts.get(productId + ":" + vendorKey),
                    (LocalDate) row[3],
                    (BigDecimal) row[7],
                    pricePaidPerUnit((BigDecimal) row[7], (BigDecimal) row[9], (BigDecimal) row[5]),
                    (String) row[6]
            )));
            result.put(productId, summaries);
        });
        return result;
    }

    /**
     * Unit price minus the line discount spread over the quantity. Uses the unit price rather than the
     * rounded line total, so a line without discount reports exactly its shelf price.
     */
    private BigDecimal pricePaidPerUnit(BigDecimal unitPrice, BigDecimal discountAmount, BigDecimal quantity) {
        if (unitPrice == null) {
            return null;
        }
        if (discountAmount == null || discountAmount.signum() == 0 || quantity == null || quantity.signum() <= 0) {
            return unitPrice;
        }
        return unitPrice.subtract(discountAmount.divide(quantity, 6, RoundingMode.HALF_UP))
                .setScale(4, RoundingMode.HALF_UP);
    }

    private ProductResponseDTO toResponse(Product product, List<ProductPurchaseSummaryDTO> purchases) {
        FinanceCategory category = product.getCategory();
        FinanceUnit unit = product.getUnit();
        return new ProductResponseDTO(
                product.getId(),
                product.getName(),
                category.getId(),
                category.getName(),
                categoryPath(category),
                unit.getId(),
                unit.getName(),
                product.getDefaultUnitPrice(),
                product.getNotes(),
                purchases
        );
    }

    private String categoryPath(FinanceCategory category) {
        if (category.getParentCategory() == null) {
            return category.getName();
        }
        return category.getParentCategory().getName() + " / " + category.getName();
    }

    private BigDecimal normalizePositivePrice(BigDecimal value) {
        if (value != null && value.signum() <= 0) {
            throw new IllegalArgumentException("Product default unit price must be greater than zero");
        }
        return value;
    }

    private String normalizeRequiredText(String value, int maxLength, String blankMessage) {
        String normalized = normalizeOptionalText(value, maxLength, blankMessage);
        if (normalized == null) {
            throw new IllegalArgumentException(blankMessage);
        }
        return normalized;
    }

    private String normalizeOptionalText(String value, int maxLength, String lengthMessage) {
        if (value == null) {
            return null;
        }
        String normalized = value.trim();
        if (normalized.isBlank()) {
            return null;
        }
        if (normalized.length() > maxLength) {
            throw new IllegalArgumentException(lengthMessage);
        }
        return normalized;
    }
}
