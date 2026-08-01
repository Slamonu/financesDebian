package pt.finances.management.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.finances.management.dto.CreateProfitRequestDTO;
import pt.finances.management.dto.ProfitResponseDTO;
import pt.finances.management.entity.FinanceCategory;
import pt.finances.management.entity.Profit;
import pt.finances.management.entity.User;
import pt.finances.management.enums.CategoryType;
import pt.finances.management.exception.ResourceNotFoundException;
import pt.finances.management.mapper.ProfitMapper;
import pt.finances.management.repository.ProfitRepository;

import java.util.List;

@Service
public class ProfitService {

    private final CurrentUserService currentUserService;
    private final ProfitRepository profitRepository;
    private final ProfitMapper profitMapper;
    private final CategoryService categoryService;

    public ProfitService(CurrentUserService currentUserService,
                         ProfitRepository profitRepository,
                         ProfitMapper profitMapper,
                         CategoryService categoryService) {
        this.currentUserService = currentUserService;
        this.profitRepository = profitRepository;
        this.profitMapper = profitMapper;
        this.categoryService = categoryService;
    }

    @Transactional(readOnly = true)
    public List<ProfitResponseDTO> getCurrentUserProfits() {
        User user = currentUserService.getCurrentUser();
        return profitMapper.toResponseDTOs(profitRepository.findAllByUserIdOrderByDateDescIdDesc(user.getId()));
    }

    @Transactional
    public ProfitResponseDTO createProfitForCurrentUser(CreateProfitRequestDTO request) {
        User user = currentUserService.getCurrentUser();
        FinanceCategory category = categoryService.resolveCategoryForTransaction(
                user,
                CategoryType.INCOME,
                request.getCategoryId(),
                request.getCategory()
        );
        request.setCategory(category.getName());
        request.setDescription(normalizeDescription(request.getDescription()));
        Profit profit = profitMapper.toEntity(request, user);
        profit.setFinanceCategory(category);
        return profitMapper.toResponseDTO(profitRepository.save(profit));
    }

    @Transactional(readOnly = true)
    public ProfitResponseDTO getCurrentUserProfitById(Long profitId) {
        User user = currentUserService.getCurrentUser();
        return profitRepository.findByIdAndUserId(profitId, user.getId())
                .map(profitMapper::toResponseDTO)
                .orElseThrow(() -> new ResourceNotFoundException("Profit not found"));
    }

    @Transactional
    public ProfitResponseDTO updateProfitForCurrentUser(Long profitId, CreateProfitRequestDTO request) {
        User user = currentUserService.getCurrentUser();
        Profit profit = profitRepository.findByIdAndUserId(profitId, user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Profit not found"));
        FinanceCategory category = categoryService.resolveCategoryForTransaction(
                user,
                CategoryType.INCOME,
                request.getCategoryId(),
                request.getCategory()
        );

        profit.setAmount(request.getAmount());
        profit.setDate(request.getDate());
        profit.setCategory(category.getName());
        profit.setDescription(normalizeDescription(request.getDescription()));
        profit.setFinanceCategory(category);

        return profitMapper.toResponseDTO(profit);
    }

    @Transactional
    public void deleteProfitForCurrentUser(Long profitId) {
        User user = currentUserService.getCurrentUser();
        Profit profit = profitRepository.findByIdAndUserId(profitId, user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Profit not found"));
        profitRepository.delete(profit);
    }

    private String normalizeDescription(String description) {
        if (description == null) {
            return null;
        }
        String normalizedDescription = description.trim();
        return normalizedDescription.isBlank() ? null : normalizedDescription;
    }
}
