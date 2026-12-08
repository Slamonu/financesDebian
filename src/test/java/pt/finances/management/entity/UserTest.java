package pt.finances.management.entity;

import org.junit.jupiter.api.Test;
import pt.finances.management.enums.ThemePreference;

import static org.assertj.core.api.Assertions.assertThat;

/** Issue #105: a new User follows the phone or PC setting until they choose a theme (INV-ID-6). */
class UserTest {

    @Test
    void aNewUserFollowsTheSystemTheme() {
        assertThat(User.builder().name("José").email("jose@example.com").build().getThemePreference())
                .isEqualTo(ThemePreference.SYSTEM);
    }
}
