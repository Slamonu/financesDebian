package pt.finances.management.service;

import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import pt.finances.management.entity.User;
import pt.finances.management.exception.InvalidAuthenticationException;
import pt.finances.management.repository.UserRepository;
import pt.finances.management.security.AppUserDetails;

@Service
public class CurrentUserService {

    private final UserRepository userRepository;

    public CurrentUserService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    /**
     * The owner of the signed-in user's account (#94): its id scopes every record the caller can see or change.
     * For an account owner this is the signed-in user itself; for a member who joined with an invite, the owner.
     */
    public User getAccountOwner() {
        return getCurrentUser().accountOwnerOrSelf();
    }

    /** The signed-in user: who is making the change. Use {@link #getAccountOwner()} to scope data. */
    public User getCurrentUser() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();

        if (authentication == null
                || !authentication.isAuthenticated()
                || authentication instanceof AnonymousAuthenticationToken) {
            throw new InvalidAuthenticationException("Authentication is required");
        }

        Object principal = authentication.getPrincipal();
        if (principal instanceof AppUserDetails appUserDetails) {
            return userRepository.findById(appUserDetails.getId())
                    .orElseThrow(() -> new InvalidAuthenticationException("Authenticated user was not found"));
        }

        String name = authentication.getName();
        if (name == null || name.isBlank()) {
            throw new InvalidAuthenticationException("Invalid authenticated principal");
        }

        return userRepository.findByEmailIgnoreCase(name)
                .orElseThrow(() -> new InvalidAuthenticationException("Authenticated user was not found"));
    }
}
