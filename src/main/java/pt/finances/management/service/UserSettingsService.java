package pt.finances.management.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.finances.management.dto.UserResponseDTO;
import pt.finances.management.entity.User;
import pt.finances.management.enums.ThemePreference;
import pt.finances.management.mapper.UserMapper;
import pt.finances.management.repository.UserRepository;

/**
 * Settings of the signed-in User only (#105). The theme is a display setting, not Account data: the other Members
 * keep theirs and changing it writes no change-history entry (INV-ID-6).
 */
@Service
public class UserSettingsService {

    static final String THEME_REQUIRED_MESSAGE = "Choose a theme";

    private final CurrentUserService currentUserService;
    private final UserRepository userRepository;
    private final UserMapper userMapper;

    public UserSettingsService(CurrentUserService currentUserService,
                               UserRepository userRepository,
                               UserMapper userMapper) {
        this.currentUserService = currentUserService;
        this.userRepository = userRepository;
        this.userMapper = userMapper;
    }

    @Transactional
    public UserResponseDTO updateTheme(ThemePreference theme) {
        if (theme == null) {
            throw new IllegalArgumentException(THEME_REQUIRED_MESSAGE);
        }
        User user = currentUserService.getCurrentUser();
        user.setThemePreference(theme);
        return userMapper.toResponseDTO(userRepository.save(user));
    }
}
