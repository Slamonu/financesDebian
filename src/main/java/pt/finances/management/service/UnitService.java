package pt.finances.management.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.finances.management.dto.UnitRequestDTO;
import pt.finances.management.dto.UnitResponseDTO;
import pt.finances.management.entity.FinanceUnit;
import pt.finances.management.entity.User;
import pt.finances.management.enums.ChangeEntityType;
import pt.finances.management.exception.ConflictException;
import pt.finances.management.exception.ResourceNotFoundException;
import pt.finances.management.repository.FinanceUnitRepository;
import pt.finances.management.repository.ProductRepository;

import java.util.List;
import java.util.Map;
import java.util.Locale;

@Service
public class UnitService {

    private static final List<String> DEFAULT_UNITS = List.of("un.", "kg", "g");

    private final CurrentUserService currentUserService;
    private final FinanceUnitRepository unitRepository;
    private final ProductRepository productRepository;
    private final ChangeHistoryService changeHistoryService;

    public UnitService(CurrentUserService currentUserService,
                       FinanceUnitRepository unitRepository,
                       ProductRepository productRepository,
                       ChangeHistoryService changeHistoryService) {
        this.currentUserService = currentUserService;
        this.unitRepository = unitRepository;
        this.productRepository = productRepository;
        this.changeHistoryService = changeHistoryService;
    }

    /**
     * Gives a newly registered User the default units, once (INV-CAT-3, #53). After that they are ordinary units:
     * they can be renamed or deleted, and nothing re-creates them.
     */
    @Transactional
    public void createDefaultUnits(User user) {
        unitRepository.saveAll(DEFAULT_UNITS.stream()
                .map(name -> FinanceUnit.builder()
                        .name(name)
                        .user(user)
                        .build())
                .toList());
    }

    @Transactional(readOnly = true)
    public List<UnitResponseDTO> getCurrentUserUnits() {
        User user = currentUserService.getAccountOwner();
        return unitRepository.findAllByUserIdOrderByNameAsc(user.getId()).stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional
    public UnitResponseDTO createUnitForCurrentUser(UnitRequestDTO request) {
        User user = currentUserService.getAccountOwner();
        String name = normalizeName(request.getName());
        unitRepository.findByUserIdAndNameIgnoreCase(user.getId(), name)
                .ifPresent(existingUnit -> {
                    throw new ConflictException("Unit already exists");
                });
        FinanceUnit unit = unitRepository.save(FinanceUnit.builder()
                .name(name)
                .user(user)
                .build());
        changeHistoryService.recordCreated(ChangeEntityType.UNIT, unit.getId(), unit.getName(),
                ChangeSnapshots.unit(unit));
        return toResponse(unit);
    }

    @Transactional
    public UnitResponseDTO updateUnitForCurrentUser(Long unitId, UnitRequestDTO request) {
        User user = currentUserService.getAccountOwner();
        FinanceUnit unit = unitRepository.findByIdAndUserId(unitId, user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Unit not found"));
        String name = normalizeName(request.getName());
        unitRepository.findByUserIdAndNameIgnoreCase(user.getId(), name)
                .filter(existingUnit -> !existingUnit.getId().equals(unit.getId()))
                .ifPresent(existingUnit -> {
                    throw new ConflictException("Unit already exists");
                });
        Map<String, String> before = ChangeSnapshots.unit(unit);
        unit.setName(name);
        changeHistoryService.recordUpdated(ChangeEntityType.UNIT, unit.getId(), unit.getName(),
                before, ChangeSnapshots.unit(unit));
        return toResponse(unit);
    }

    @Transactional
    public void deleteUnitForCurrentUser(Long unitId) {
        User user = currentUserService.getAccountOwner();
        FinanceUnit unit = unitRepository.findByIdAndUserId(unitId, user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Unit not found"));
        if (productRepository.existsByUserIdAndUnitId(user.getId(), unit.getId())) {
            throw new ConflictException("Unit is used by catalog products");
        }
        unitRepository.delete(unit);
        changeHistoryService.recordDeleted(ChangeEntityType.UNIT, unit.getId(), unit.getName(),
                ChangeSnapshots.unit(unit));
    }

    private UnitResponseDTO toResponse(FinanceUnit unit) {
        return new UnitResponseDTO(unit.getId(), unit.getName());
    }

    private String normalizeName(String name) {
        String normalizedName = name == null ? "" : name.trim();
        if (normalizedName.isBlank()) {
            throw new IllegalArgumentException("Unit name is required");
        }
        return normalizedName.toLowerCase(Locale.ROOT);
    }
}
