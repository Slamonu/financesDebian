package pt.finances.management.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import pt.finances.management.entity.FinanceUnit;
import pt.finances.management.entity.User;
import pt.finances.management.repository.FinanceUnitRepository;
import pt.finances.management.repository.ProductRepository;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import pt.finances.management.enums.ChangeEntityType;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyIterable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Unit tests for units: defaults created once, at registration, and listing never writes (#53); a unit used by a
 * catalog product can't be deleted (#55).
 */
class UnitServiceTest {

    private static final long USER_ID = 1L;

    private final CurrentUserService currentUserService = mock(CurrentUserService.class);
    private final ChangeHistoryService changeHistoryService = mock(ChangeHistoryService.class);
    private final FinanceUnitRepository unitRepository = mock(FinanceUnitRepository.class);
    private final ProductRepository productRepository = mock(ProductRepository.class);
    private final UnitService service = new UnitService(currentUserService, unitRepository, productRepository,
            changeHistoryService);

    private final List<FinanceUnit> saved = new ArrayList<>();

    private User user;

    @BeforeEach
    void setUp() {
        user = new User();
        user.setId(USER_ID);
        when(currentUserService.getAccountOwner()).thenReturn(user);
        when(unitRepository.findAllByUserIdOrderByNameAsc(USER_ID)).thenReturn(List.of());
        when(unitRepository.save(any(FinanceUnit.class))).thenAnswer(invocation -> {
            FinanceUnit unit = invocation.getArgument(0);
            saved.add(unit);
            return unit;
        });
        when(unitRepository.saveAll(anyIterable())).thenAnswer(invocation -> {
            Iterable<FinanceUnit> units = invocation.getArgument(0);
            units.forEach(saved::add);
            return saved;
        });
    }

    @Test
    void listingUnitsSavesNothing() {
        service.getCurrentUserUnits();

        assertThat(saved).isEmpty();
    }

    @Test
    void registrationDefaultsAreUnKgAndG() {
        service.createDefaultUnits(user);

        assertThat(savedUnitNames()).containsExactly("un.", "kg", "g");
    }

    @Test
    void registrationDefaultsBelongToTheNewUser() {
        service.createDefaultUnits(user);

        assertThat(saved).extracting(unit -> unit.getUser().getId()).containsOnly(USER_ID);
    }

    @Test
    void aUnitUsedByACatalogProductCannotBeDeleted() {
        FinanceUnit kilograms = FinanceUnit.builder().id(7L).name("kg").user(user).build();
        when(unitRepository.findByIdAndUserId(7L, USER_ID)).thenReturn(Optional.of(kilograms));
        when(productRepository.existsByUserIdAndUnitId(USER_ID, 7L)).thenReturn(true);

        assertThatThrownBy(() -> service.deleteUnitForCurrentUser(7L))
                .hasMessage("Unit is used by catalog products");
    }

    private List<String> savedUnitNames() {
        return saved.stream().map(FinanceUnit::getName).toList();
    }

    @Test
    void aNewUnitIsInTheHistory() {
        pt.finances.management.dto.UnitRequestDTO request = new pt.finances.management.dto.UnitRequestDTO();
        request.setName("L");

        service.createUnitForCurrentUser(request);

        org.mockito.Mockito.verify(changeHistoryService).recordCreated(org.mockito.ArgumentMatchers.eq(ChangeEntityType.UNIT),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.eq("l"), org.mockito.ArgumentMatchers.anyMap());
    }

    @Test
    void theRegistrationDefaultsAreNotInTheHistory() {
        service.createDefaultUnits(user);

        org.mockito.Mockito.verifyNoInteractions(changeHistoryService);
    }
}
