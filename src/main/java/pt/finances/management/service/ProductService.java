package pt.finances.management.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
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
import pt.finances.management.repository.ProductRepository;

import java.math.BigDecimal;
import java.util.List;

@Service
public class ProductService {

    private final CurrentUserService currentUserService;
    private final ProductRepository productRepository;
    private final FinanceCategoryRepository categoryRepository;
    private final FinanceUnitRepository unitRepository;

    public ProductService(CurrentUserService currentUserService,
                          ProductRepository productRepository,
                          FinanceCategoryRepository categoryRepository,
                          FinanceUnitRepository unitRepository) {
        this.currentUserService = currentUserService;
        this.productRepository = productRepository;
        this.categoryRepository = categoryRepository;
        this.unitRepository = unitRepository;
    }

    @Transactional(readOnly = true)
    public List<ProductResponseDTO> getCurrentUserProducts() {
        User user = currentUserService.getCurrentUser();
        return productRepository.findAllByUserIdOrderByNameAsc(user.getId()).stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional
    public ProductResponseDTO createProductForCurrentUser(ProductRequestDTO request) {
        User user = currentUserService.getCurrentUser();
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
        return toResponse(product);
    }

    @Transactional
    public ProductResponseDTO updateProductForCurrentUser(Long productId, ProductRequestDTO request) {
        User user = currentUserService.getCurrentUser();
        Product product = productRepository.findByIdAndUserId(productId, user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Product not found"));
        String name = normalizeRequiredText(request.getName(), 255, "Product name is required");
        productRepository.findByUserIdAndNameIgnoreCase(user.getId(), name)
                .filter(existing -> !existing.getId().equals(product.getId()))
                .ifPresent(existing -> {
                    throw new ConflictException("Product already exists");
                });

        product.setName(name);
        product.setCategory(resolveCategory(user, request.getCategoryId()));
        product.setUnit(resolveUnit(user, request.getUnitId()));
        product.setDefaultUnitPrice(normalizePositivePrice(request.getDefaultUnitPrice()));
        product.setNotes(normalizeOptionalText(request.getNotes(), 255, "Product notes must be 255 characters or fewer"));
        return toResponse(product);
    }

    @Transactional
    public void deleteProductForCurrentUser(Long productId) {
        User user = currentUserService.getCurrentUser();
        Product product = productRepository.findByIdAndUserId(productId, user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Product not found"));
        productRepository.delete(product);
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

    private ProductResponseDTO toResponse(Product product) {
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
                product.getNotes()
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
