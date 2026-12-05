package pt.finances.management.mapper;

import org.springframework.stereotype.Component;
import pt.finances.management.dto.CreateExpenseRequestDTO;
import pt.finances.management.dto.ExpenseInvoiceDTO;
import pt.finances.management.dto.ExpenseResponseDTO;
import pt.finances.management.entity.Expense;
import pt.finances.management.entity.ExpenseInvoiceAttachment;
import pt.finances.management.entity.FinanceCategory;
import pt.finances.management.entity.User;

import java.util.List;

@Component
public class ExpenseMapper {

    public Expense toEntity(CreateExpenseRequestDTO request, User user) {
        return Expense.builder()
                .amount(request.getAmount())
                .date(request.getDate())
                .category(request.getCategory())
                .description(request.getDescription())
                .invoiceReviewMetadata(request.getInvoiceReviewMetadata())
                .user(user)
                .build();
    }

    public ExpenseResponseDTO toResponseDTO(Expense expense) {
        return toResponseDTO(expense, null);
    }

    /** {@code invoice} is the purchase invoice the expense was created from, or null for a plain expense. */
    public ExpenseResponseDTO toResponseDTO(Expense expense, ExpenseInvoiceDTO invoice) {
        FinanceCategory category = expense.getFinanceCategory();
        FinanceCategory parentCategory = category == null ? null : category.getParentCategory();
        ExpenseInvoiceAttachment attachment = expense.getInvoiceAttachment();
        String categoryName = category == null ? expense.getCategory() : category.getName();
        String parentCategoryName = parentCategory == null ? null : parentCategory.getName();
        return new ExpenseResponseDTO(
                expense.getId(),
                expense.getAmount(),
                expense.getDate(),
                categoryName,
                expense.getDescription(),
                expense.getInvoiceReviewMetadata(),
                attachment != null,
                attachment == null ? null : attachment.getOriginalFilename(),
                attachment == null ? null : attachment.getContentType(),
                category == null ? null : category.getId(),
                parentCategory == null ? null : parentCategory.getId(),
                parentCategoryName,
                parentCategoryName == null ? categoryName : parentCategoryName + " / " + categoryName,
                invoice,
                idOf(expense.getPerson()),
                nameOf(expense.getPerson()),
                idOf(expense.getCreatedBy()),
                nameOf(expense.getCreatedBy()),
                expense.getCreatedAt(),
                idOf(expense.getUpdatedBy()),
                nameOf(expense.getUpdatedBy()),
                expense.getUpdatedAt()
        );
    }

    static Long idOf(User user) {
        return user == null ? null : user.getId();
    }

    static String nameOf(User user) {
        return user == null ? null : user.getName();
    }

    public List<ExpenseResponseDTO> toResponseDTOs(List<Expense> expenses) {
        return expenses.stream()
                .map(this::toResponseDTO)
                .toList();
    }
}
