package pt.finances.management.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.finances.management.dto.CategoryRequestDTO;
import pt.finances.management.dto.CategoryResponseDTO;
import pt.finances.management.entity.FinanceCategory;
import pt.finances.management.entity.User;
import pt.finances.management.enums.CategoryType;
import pt.finances.management.enums.ChangeEntityType;
import pt.finances.management.exception.ConflictException;
import pt.finances.management.exception.ResourceNotFoundException;
import pt.finances.management.mapper.CategoryMapper;
import pt.finances.management.repository.ExpenseRepository;
import pt.finances.management.repository.FinanceCategoryRepository;
import pt.finances.management.repository.ProductRepository;
import pt.finances.management.repository.ProfitRepository;

import java.util.List;
import java.util.Map;

@Service
public class CategoryService {

    private final CurrentUserService currentUserService;
    private final FinanceCategoryRepository categoryRepository;
    private final ExpenseRepository expenseRepository;
    private final ProfitRepository profitRepository;
    private final ProductRepository productRepository;
    private final CategoryMapper categoryMapper;
    private final ChangeHistoryService changeHistoryService;

    public CategoryService(CurrentUserService currentUserService,
                           FinanceCategoryRepository categoryRepository,
                           ExpenseRepository expenseRepository,
                           ProfitRepository profitRepository,
                           ProductRepository productRepository,
                           CategoryMapper categoryMapper,
                           ChangeHistoryService changeHistoryService) {
        this.currentUserService = currentUserService;
        this.categoryRepository = categoryRepository;
        this.expenseRepository = expenseRepository;
        this.profitRepository = profitRepository;
        this.productRepository = productRepository;
        this.categoryMapper = categoryMapper;
        this.changeHistoryService = changeHistoryService;
    }

    @Transactional(readOnly = true)
    public List<CategoryResponseDTO> getCurrentUserCategories(CategoryType type) {
        User user = currentUserService.getAccountOwner();
        if (type == null) {
            return categoryMapper.toResponseDTOs(
                    categoryRepository.findAllByUserIdOrderByTypeAscParentCategoryIdAscNameAsc(user.getId())
            );
        }
        return categoryMapper.toResponseDTOs(
                categoryRepository.findAllByUserIdAndTypeOrderByParentCategoryIdAscNameAsc(user.getId(), type)
        );
    }

    @Transactional
    public CategoryResponseDTO createCategoryForCurrentUser(CategoryRequestDTO request) {
        User user = currentUserService.getAccountOwner();
        String normalizedName = normalizeName(request.getName());
        FinanceCategory parentCategory = resolveParentCategory(user, request.getType(), request.getParentCategoryId());
        findDuplicateCategory(user.getId(), request.getType(), parentCategory, normalizedName)
                .ifPresent(existingCategory -> {
                    throw new ConflictException("Category already exists");
                });
        FinanceCategory category = categoryRepository.save(FinanceCategory.builder()
                .name(normalizedName)
                .type(request.getType())
                .parentCategory(parentCategory)
                .user(user)
                .excludedFromCharts(Boolean.TRUE.equals(request.getExcludedFromCharts()))
                .build());
        recordCreated(category);
        return categoryMapper.toResponseDTO(category);
    }

    @Transactional
    public CategoryResponseDTO updateCategoryForCurrentUser(Long categoryId, CategoryRequestDTO request) {
        User user = currentUserService.getAccountOwner();
        FinanceCategory category = categoryRepository.findByIdAndUserId(categoryId, user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Category not found"));

        String nextName = normalizeName(request.getName());
        CategoryType nextType = request.getType();
        if (nextType != category.getType()) {
            throw new IllegalArgumentException("Category type cannot be changed");
        }
        if (request.getParentCategoryId() != null && !request.getParentCategoryId().equals(parentCategoryId(category))) {
            throw new IllegalArgumentException("Category parent cannot be changed");
        }
        findDuplicateCategory(user.getId(), nextType, category.getParentCategory(), nextName)
                .filter(existingCategory -> !existingCategory.getId().equals(category.getId()))
                .ifPresent(existingCategory -> {
                    throw new ConflictException("Category already exists");
                });

        Map<String, String> before = ChangeSnapshots.category(category);
        String previousName = category.getName();
        category.setName(nextName);
        if (request.getExcludedFromCharts() != null) {
            category.setExcludedFromCharts(request.getExcludedFromCharts());
        }

        if (category.getType() == CategoryType.EXPENSE) {
            expenseRepository.updateCategoryByUserIdAndCategoryId(user.getId(), category.getId(), nextName);
            expenseRepository.updateCategoryByUserId(user.getId(), previousName, nextName);
        } else {
            profitRepository.updateCategoryByUserIdAndCategoryId(user.getId(), category.getId(), nextName);
            profitRepository.updateCategoryByUserId(user.getId(), previousName, nextName);
        }

        changeHistoryService.recordUpdated(ChangeEntityType.CATEGORY, category.getId(),
                ChangeSnapshots.categoryLabel(category), before, ChangeSnapshots.category(category));
        return categoryMapper.toResponseDTO(category);
    }

    @Transactional
    public void deleteCategoryForCurrentUser(Long categoryId) {
        User user = currentUserService.getAccountOwner();
        FinanceCategory category = categoryRepository.findByIdAndUserId(categoryId, user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Category not found"));

        if (categoryRepository.existsByParentCategoryId(category.getId())) {
            throw new ConflictException("Category has subcategories");
        }

        if (isCategoryInUse(user.getId(), category)) {
            throw new ConflictException("Category is still used by existing records");
        }

        if (productRepository.existsByUserIdAndCategoryId(user.getId(), category.getId())) {
            throw new ConflictException("Category is used by catalog products");
        }

        categoryRepository.delete(category);
        changeHistoryService.recordDeleted(ChangeEntityType.CATEGORY, category.getId(),
                ChangeSnapshots.categoryLabel(category), ChangeSnapshots.category(category));
    }

    @Transactional
    public FinanceCategory ensureCategory(User user, CategoryType type, String name) {
        String normalizedName = normalizeName(name);
        return categoryRepository.findByUserIdAndTypeAndParentCategoryIsNullAndNameIgnoreCase(
                        user.getId(),
                        type,
                        normalizedName
                )
                .orElseGet(() -> {
                    FinanceCategory category = categoryRepository.save(FinanceCategory.builder()
                            .name(normalizedName)
                            .type(type)
                            .user(user)
                            .build());
                    recordCreated(category);
                    return category;
                });
    }

    private void recordCreated(FinanceCategory category) {
        changeHistoryService.recordCreated(ChangeEntityType.CATEGORY, category.getId(),
                ChangeSnapshots.categoryLabel(category), ChangeSnapshots.category(category));
    }

    @Transactional
    public FinanceCategory resolveCategoryForTransaction(User user, CategoryType type, Long categoryId, String name) {
        if (categoryId == null) {
            return ensureCategory(user, type, name);
        }

        FinanceCategory category = categoryRepository.findByIdAndUserId(categoryId, user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Category not found"));
        if (category.getType() != type) {
            throw new IllegalArgumentException("Category type does not match the transaction type");
        }
        return category;
    }

    private boolean isCategoryInUse(Long userId, FinanceCategory category) {
        if (category.getType() == CategoryType.EXPENSE) {
            return expenseRepository.existsByUserIdAndFinanceCategoryId(userId, category.getId())
                    || expenseRepository.existsByUserIdAndCategoryIgnoreCase(userId, category.getName());
        }
        return profitRepository.existsByUserIdAndFinanceCategoryId(userId, category.getId())
                || profitRepository.existsByUserIdAndCategoryIgnoreCase(userId, category.getName());
    }

    private FinanceCategory resolveParentCategory(User user, CategoryType type, Long parentCategoryId) {
        if (parentCategoryId == null) {
            return null;
        }

        FinanceCategory parentCategory = categoryRepository.findByIdAndUserId(parentCategoryId, user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Parent category not found"));
        if (parentCategory.getType() != type) {
            throw new IllegalArgumentException("Parent category type does not match");
        }
        if (parentCategory.getParentCategory() != null) {
            throw new IllegalArgumentException("Subcategories cannot have subcategories");
        }
        return parentCategory;
    }

    private java.util.Optional<FinanceCategory> findDuplicateCategory(Long userId,
                                                                      CategoryType type,
                                                                      FinanceCategory parentCategory,
                                                                      String name) {
        if (parentCategory == null) {
            return categoryRepository.findByUserIdAndTypeAndParentCategoryIsNullAndNameIgnoreCase(userId, type, name);
        }
        return categoryRepository.findByUserIdAndTypeAndParentCategoryIdAndNameIgnoreCase(
                userId,
                type,
                parentCategory.getId(),
                name
        );
    }

    private Long parentCategoryId(FinanceCategory category) {
        return category.getParentCategory() == null ? null : category.getParentCategory().getId();
    }

    private String normalizeName(String name) {
        String normalizedName = name == null ? "" : name.trim();
        if (normalizedName.isBlank()) {
            throw new IllegalArgumentException("Category name is required");
        }
        return normalizedName;
    }
}
