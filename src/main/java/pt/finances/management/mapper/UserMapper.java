package pt.finances.management.mapper;

import org.springframework.stereotype.Component;
import pt.finances.management.dto.UserResponseDTO;
import pt.finances.management.entity.User;

@Component
public class UserMapper {

    public UserResponseDTO toResponseDTO(User user) {
        return new UserResponseDTO(
                user.getId(),
                user.getName(),
                user.getEmail(),
                user.getRole(),
                user.getAccountOwner() == null,
                user.getThemePreference()
        );
    }
}
