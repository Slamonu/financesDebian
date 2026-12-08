package pt.finances.management.mapper;

import org.junit.jupiter.api.Test;
import pt.finances.management.entity.User;
import pt.finances.management.enums.ThemePreference;

import static org.assertj.core.api.Assertions.assertThat;

/** Issue #105: the user sent to the pages carries their theme. */
class UserMapperTest {

    private final UserMapper mapper = new UserMapper();

    @Test
    void theUserCarriesTheirTheme() {
        User user = User.builder().id(1L).name("José").email("jose@example.com").role("ROLE_USER")
                .themePreference(ThemePreference.LIGHT).build();

        assertThat(mapper.toResponseDTO(user).theme()).isEqualTo(ThemePreference.LIGHT);
    }
}
