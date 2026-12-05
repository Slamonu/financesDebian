package pt.finances.management.mapper;

import org.springframework.stereotype.Component;
import pt.finances.management.dto.CreateProfitRequestDTO;
import pt.finances.management.dto.ProfitResponseDTO;
import pt.finances.management.entity.FinanceCategory;
import pt.finances.management.entity.Profit;
import pt.finances.management.entity.User;

import java.util.List;

@Component
public class ProfitMapper {

    public Profit toEntity(CreateProfitRequestDTO request, User user) {
        return Profit.builder()
                .amount(request.getAmount())
                .date(request.getDate())
                .category(request.getCategory())
                .description(request.getDescription())
                .user(user)
                .build();
    }

    public ProfitResponseDTO toResponseDTO(Profit profit) {
        FinanceCategory category = profit.getFinanceCategory();
        FinanceCategory parentCategory = category == null ? null : category.getParentCategory();
        String categoryName = category == null ? profit.getCategory() : category.getName();
        String parentCategoryName = parentCategory == null ? null : parentCategory.getName();
        return new ProfitResponseDTO(
                profit.getId(),
                profit.getAmount(),
                profit.getDate(),
                categoryName,
                profit.getDescription(),
                category == null ? null : category.getId(),
                parentCategory == null ? null : parentCategory.getId(),
                parentCategoryName,
                parentCategoryName == null ? categoryName : parentCategoryName + " / " + categoryName,
                ExpenseMapper.idOf(profit.getPerson()),
                ExpenseMapper.nameOf(profit.getPerson()),
                ExpenseMapper.idOf(profit.getCreatedBy()),
                ExpenseMapper.nameOf(profit.getCreatedBy()),
                profit.getCreatedAt(),
                ExpenseMapper.idOf(profit.getUpdatedBy()),
                ExpenseMapper.nameOf(profit.getUpdatedBy()),
                profit.getUpdatedAt()
        );
    }

    public List<ProfitResponseDTO> toResponseDTOs(List<Profit> profits) {
        return profits.stream()
                .map(this::toResponseDTO)
                .toList();
    }
}
