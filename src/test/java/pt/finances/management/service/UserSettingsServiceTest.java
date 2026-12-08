package pt.finances.management.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import pt.finances.management.entity.User;
import pt.finances.management.enums.ThemePreference;
import pt.finances.management.mapper.UserMapper;
import pt.finances.management.repository.UserRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Issue #105: the signed-in user's own theme (INV-ID-6). */
class UserSettingsServiceTest {

    private final CurrentUserService currentUserService = mock(CurrentUserService.class);
    private final UserRepository userRepository = mock(UserRepository.class);
    private final UserSettingsService service =
            new UserSettingsService(currentUserService, userRepository, new UserMapper());

    private User user;

    @BeforeEach
    void setUp() {
        user = User.builder().id(1L).name("José").email("jose@example.com").role("ROLE_USER").build();
        when(currentUserService.getCurrentUser()).thenReturn(user);
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    void updateThemeSetsTheSignedInUsersTheme() {
        service.updateTheme(ThemePreference.DARK);

        assertThat(user.getThemePreference()).isEqualTo(ThemePreference.DARK);
    }

    @Test
    void updateThemeSavesTheSignedInUser() {
        service.updateTheme(ThemePreference.LIGHT);

        verify(userRepository).save(user);
    }

    @Test
    void updateThemeAnswersWithTheNewTheme() {
        assertThat(service.updateTheme(ThemePreference.DARK).theme()).isEqualTo(ThemePreference.DARK);
    }

    @Test
    void updateThemeRejectsAMissingTheme() {
        assertThatThrownBy(() -> service.updateTheme(null)).isInstanceOf(IllegalArgumentException.class);
    }
}
