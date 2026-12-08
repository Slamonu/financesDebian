package pt.finances.management.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.finances.management.dto.CreateProfitRequestDTO;
import pt.finances.management.dto.ProfitResponseDTO;
import pt.finances.management.entity.FinanceCategory;
import pt.finances.management.entity.Profit;
import pt.finances.management.entity.User;
import pt.finances.management.enums.CategoryType;
import pt.finances.management.enums.ChangeEntityType;
import pt.finances.management.exception.ResourceNotFoundException;
import pt.finances.management.mapper.ProfitMapper;
import pt.finances.management.repository.ProfitRepository;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
public class ProfitService {

    private final CurrentUserService currentUserService;
    private final ProfitRepository profitRepository;
    private final ProfitMapper profitMapper;
    private final CategoryService categoryService;
    private final AccountService accountService;
    private final ChangeHistoryService changeHistoryService;

    public ProfitService(CurrentUserService currentUserService,
                         ProfitRepository profitRepository,
                         ProfitMapper profitMapper,
                         CategoryService categoryService,
                         AccountService accountService,
                         ChangeHistoryService changeHistoryService) {
        this.currentUserService = currentUserService;
        this.profitRepository = profitRepository;
        this.profitMapper = profitMapper;
        this.categoryService = categoryService;
        this.accountService = accountService;
        this.changeHistoryService = changeHistoryService;
    }

    @Transactional(readOnly = true)
    public List<ProfitResponseDTO> getCurrentUserProfits() {
        User user = currentUserService.getAccountOwner();
        return profitMapper.toResponseDTOs(profitRepository.findAllByUserIdOrderByDateDescIdDesc(user.getId()));
    }

    /**
     * Creates an income. A request whose client request id the account already used is a retry: it returns the
     * income that request created and saves nothing (#101, INV-LED-23).
     */
    @Transactional
    public ProfitResponseDTO createProfitForCurrentUser(CreateProfitRequestDTO request) {
        User user = currentUserService.getAccountOwner();
        String clientRequestId = ClientRequestIds.normalize(request.getClientRequestId());
        if (clientRequestId != null) {
            Optional<Profit> created = profitRepository.findByUserIdAndClientRequestId(user.getId(), clientRequestId);
            if (created.isPresent()) {
                return profitMapper.toResponseDTO(created.get());
            }
        }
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
        // The income is for a member of the account: the signed-in user unless personId names another (INV-LED-20).
        User signedIn = currentUserService.getCurrentUser();
        profit.setPerson(request.getPersonId() == null ? signedIn : accountService.requireMember(user, request.getPersonId()));
        profit.setClientRequestId(clientRequestId);
        profit.setCreatedBy(signedIn);
        profit.setCreatedAt(Instant.now().truncatedTo(ChronoUnit.MILLIS));
        Profit saved = profitRepository.save(profit);
        changeHistoryService.recordCreated(ChangeEntityType.INCOME, saved.getId(),
                ChangeSnapshots.incomeLabel(saved), ChangeSnapshots.income(saved));
        return profitMapper.toResponseDTO(saved);
    }

    @Transactional(readOnly = true)
    public ProfitResponseDTO getCurrentUserProfitById(Long profitId) {
        User user = currentUserService.getAccountOwner();
        return profitRepository.findByIdAndUserId(profitId, user.getId())
                .map(profitMapper::toResponseDTO)
                .orElseThrow(() -> new ResourceNotFoundException("Profit not found"));
    }

    @Transactional
    public ProfitResponseDTO updateProfitForCurrentUser(Long profitId, CreateProfitRequestDTO request) {
        User user = currentUserService.getAccountOwner();
        Profit profit = profitRepository.findByIdAndUserId(profitId, user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Profit not found"));
        Map<String, String> before = ChangeSnapshots.income(profit);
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
        if (request.getPersonId() != null) {
            profit.setPerson(accountService.requireMember(user, request.getPersonId()));
        }

        Map<String, String> after = ChangeSnapshots.income(profit);
        if (!before.equals(after)) {
            profit.setUpdatedBy(currentUserService.getCurrentUser());
            profit.setUpdatedAt(Instant.now().truncatedTo(ChronoUnit.MILLIS));
            changeHistoryService.recordUpdated(ChangeEntityType.INCOME, profit.getId(),
                    ChangeSnapshots.incomeLabel(profit), before, after);
        }
        return profitMapper.toResponseDTO(profit);
    }

    @Transactional
    public void deleteProfitForCurrentUser(Long profitId) {
        User user = currentUserService.getAccountOwner();
        Profit profit = profitRepository.findByIdAndUserId(profitId, user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Profit not found"));
        Map<String, String> before = ChangeSnapshots.income(profit);
        String label = ChangeSnapshots.incomeLabel(profit);
        profitRepository.delete(profit);
        changeHistoryService.recordDeleted(ChangeEntityType.INCOME, profit.getId(), label, before);
    }

    private String normalizeDescription(String description) {
        if (description == null) {
            return null;
        }
        String normalizedDescription = description.trim();
        return normalizedDescription.isBlank() ? null : normalizedDescription;
    }
}
