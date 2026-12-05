package pt.finances.management.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import pt.finances.management.entity.FinanceUnit;
import pt.finances.management.entity.User;
import pt.finances.management.repository.FinanceUnitRepository;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyIterable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Unit tests for default units (#53): created once, at registration; listing units never writes.
 */
class UnitServiceTest {

    private static final long USER_ID = 1L;

    private final CurrentUserService currentUserService = mock(CurrentUserService.class);
    private final FinanceUnitRepository unitRepository = mock(FinanceUnitRepository.class);
    private final UnitService service = new UnitService(currentUserService, unitRepository);

    private final List<FinanceUnit> saved = new ArrayList<>();

    private User user;

    @BeforeEach
    void setUp() {
        user = new User();
        user.setId(USER_ID);
        when(currentUserService.getCurrentUser()).thenReturn(user);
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

    private List<String> savedUnitNames() {
        return saved.stream().map(FinanceUnit::getName).toList();
    }
}
