package pt.finances.management.demo;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.finances.management.entity.User;
import pt.finances.management.exception.ResourceNotFoundException;
import pt.finances.management.repository.UserRepository;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.Locale;
import java.util.Optional;

/**
 * The demo account (#96): an ordinary account full of sample data that visitors open with Try the demo on the login
 * page, and that is emptied and filled again every night.
 *
 * <p>The reset deletes data, so it only ever works on the demo account: it refuses to run unless the demo email ends
 * in {@code .invalid} (a domain reserved so that no real address can have it) and the demo user owns its account.</p>
 */
@Service
public class DemoAccountService {

    private static final Logger log = LoggerFactory.getLogger(DemoAccountService.class);
    private static final String RESERVED_DOMAIN = ".invalid";

    private final boolean enabled;
    private final String email;
    private final String name;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final DemoDataEraser eraser;
    private final DemoDataSeeder seeder;

    public DemoAccountService(@Value("${demo.enabled:false}") boolean enabled,
                              @Value("${demo.email:demo@my-wallet.invalid}") String email,
                              @Value("${demo.name:Demo}") String name,
                              UserRepository userRepository,
                              PasswordEncoder passwordEncoder,
                              DemoDataEraser eraser,
                              DemoDataSeeder seeder) {
        this.enabled = enabled;
        this.email = email.trim().toLowerCase(Locale.ROOT);
        this.name = name;
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.eraser = eraser;
        this.seeder = seeder;
    }

    public boolean isEnabled() {
        return enabled;
    }

    /** The user Try the demo signs in as; 404 while the demo is off. */
    @Transactional
    public User signInUser() {
        if (!enabled) {
            throw new ResourceNotFoundException("Not found");
        }
        return ensureSeeded();
    }

    /** The demo user; created and filled with sample data if it doesn't exist yet. */
    @Transactional
    public User ensureSeeded() {
        requireReservedEmail();
        Optional<User> existing = userRepository.findByEmailIgnoreCase(email);
        if (existing.isPresent()) {
            return existing.get();
        }
        User created = createDemoUser();
        seeder.seed(created);
        log.info("Created the demo account {}", email);
        return created;
    }

    /** Empties the demo account (with the people who joined it) and fills it again. Does nothing while the demo is off. */
    @Transactional
    public void reset() {
        if (!enabled) {
            return;
        }
        requireReservedEmail();
        User demo = userRepository.findByEmailIgnoreCase(email).orElseGet(this::createDemoUser);
        if (demo.getAccountOwner() != null) {
            throw new IllegalStateException("The demo user " + email + " belongs to another account, so it is not reset");
        }
        eraser.erase(demo);
        seeder.seed(demo);
        log.info("Reset the demo account {}", email);
    }

    private void requireReservedEmail() {
        if (!email.endsWith(RESERVED_DOMAIN)) {
            throw new IllegalStateException("The demo email must end in " + RESERVED_DOMAIN
                    + " so that the reset can never delete a real account; it is " + email);
        }
    }

    /** 32 random bytes as 43 Base64 characters, inside BCrypt's 72-byte limit. */
    private static String randomPassword() {
        byte[] bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private User createDemoUser() {
        return userRepository.save(User.builder()
                .name(name)
                .email(email)
                // Nobody knows this password: the demo account is only opened through Try the demo.
                .password(passwordEncoder.encode(randomPassword()))
                .role("ROLE_USER")
                .build());
    }
}
