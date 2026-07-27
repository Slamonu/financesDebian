package pt.finances.management.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.finances.management.dto.CreateExpenseRequestDTO;
import pt.finances.management.dto.ExpenseResponseDTO;
import pt.finances.management.entity.Expense;
import pt.finances.management.entity.FinanceCategory;
import pt.finances.management.entity.User;
import pt.finances.management.enums.CategoryType;
import pt.finances.management.exception.ResourceNotFoundException;
import pt.finances.management.mapper.ExpenseMapper;
import pt.finances.management.repository.ExpenseRepository;

import java.util.List;

@Service
public class ExpenseService {

    private final CurrentUserService currentUserService;
    private final ExpenseRepository expenseRepository;
    private final ExpenseMapper expenseMapper;
    private final CategoryService categoryService;

    public ExpenseService(CurrentUserService currentUserService,
                          ExpenseRepository expenseRepository,
                          ExpenseMapper expenseMapper,
                          CategoryService categoryService) {
        this.currentUserService = currentUserService;
        this.expenseRepository = expenseRepository;
        this.expenseMapper = expenseMapper;
        this.categoryService = categoryService;
    }

    @Transactional(readOnly = true)
    public List<ExpenseResponseDTO> getCurrentUserExpenses() {
        User user = currentUserService.getCurrentUser();
        return expenseMapper.toResponseDTOs(expenseRepository.findAllByUserIdOrderByDateDescIdDesc(user.getId()));
    }

    @Transactional
    public ExpenseResponseDTO createExpenseForCurrentUser(CreateExpenseRequestDTO request) {
        User user = currentUserService.getCurrentUser();
        FinanceCategory category = categoryService.resolveCategoryForTransaction(
                user,
                CategoryType.EXPENSE,
                request.getCategoryId(),
                request.getCategory()
        );
        request.setCategory(category.getName());
        Expense expense = expenseMapper.toEntity(request, user);
        expense.setFinanceCategory(category);
        return expenseMapper.toResponseDTO(expenseRepository.save(expense));
    }

    @Transactional(readOnly = true)
    public ExpenseResponseDTO getCurrentUserExpenseById(Long expenseId) {
        User user = currentUserService.getCurrentUser();
        return expenseRepository.findByIdAndUserId(expenseId, user.getId())
                .map(expenseMapper::toResponseDTO)
                .orElseThrow(() -> new ResourceNotFoundException("Expense not found"));
    }
}
