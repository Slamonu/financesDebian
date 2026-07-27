package pt.finances.management.controller;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import pt.finances.management.dto.CategoryRequestDTO;
import pt.finances.management.dto.CategoryResponseDTO;
import pt.finances.management.enums.CategoryType;
import pt.finances.management.service.CategoryService;

import java.util.List;

@RestController
@RequestMapping("/api/categories")
public class CategoryController {

    private final CategoryService categoryService;

    public CategoryController(CategoryService categoryService) {
        this.categoryService = categoryService;
    }

    @GetMapping
    public List<CategoryResponseDTO> getCategories(@RequestParam(required = false) CategoryType type) {
        return categoryService.getCurrentUserCategories(type);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CategoryResponseDTO createCategory(@Valid @RequestBody CategoryRequestDTO request) {
        return categoryService.createCategoryForCurrentUser(request);
    }

    @PutMapping("/{categoryId}")
    public CategoryResponseDTO updateCategory(@PathVariable Long categoryId,
                                              @Valid @RequestBody CategoryRequestDTO request) {
        return categoryService.updateCategoryForCurrentUser(categoryId, request);
    }

    @DeleteMapping("/{categoryId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteCategory(@PathVariable Long categoryId) {
        categoryService.deleteCategoryForCurrentUser(categoryId);
    }
}
