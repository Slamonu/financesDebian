package pt.finances.management.demo;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;
import pt.finances.management.entity.User;
import pt.finances.management.exception.ResourceNotFoundException;
import pt.finances.management.repository.UserRepository;

import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * #96: the nightly reset of the demo account. It deletes only the demo account, so it refuses to run unless the demo
 * email is in the reserved .invalid domain and the demo user owns its account.
 */
class DemoAccountServiceTest {

    private static final String DEMO_EMAIL = "demo@my-wallet.invalid";

    private final UserRepository userRepository = mock(UserRepository.class);
    private final PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);
    private final DemoDataEraser eraser = mock(DemoDataEraser.class);
    private final DemoDataSeeder seeder = mock(DemoDataSeeder.class);

    private User demoUser;

    @BeforeEach
    void setUp() {
        demoUser = new User();
        demoUser.setId(7L);
        demoUser.setEmail(DEMO_EMAIL);
        when(userRepository.findByEmailIgnoreCase(DEMO_EMAIL)).thenReturn(Optional.of(demoUser));
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(passwordEncoder.encode(anyString())).thenReturn("{bcrypt}encoded");
    }

    @Test
    void resetErasesTheDemoAccount() {
        service(true, DEMO_EMAIL).reset();

        verify(eraser).erase(demoUser);
    }

    @Test
    void resetFillsTheDemoAccountAgain() {
        service(true, DEMO_EMAIL).reset();

        verify(seeder).seed(demoUser);
    }

    @Test
    void resetRefusesAnEmailOutsideTheReservedInvalidDomain() {
        DemoAccountService service = service(true, "jose@example.com");

        assertThatThrownBy(service::reset)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(".invalid");
    }

    @Test
    void resetErasesNothingWhenTheEmailIsNotReserved() {
        when(userRepository.findByEmailIgnoreCase("jose@example.com")).thenReturn(Optional.of(demoUser));

        catchThrowable(service(true, "jose@example.com")::reset);

        verify(eraser, never()).erase(any());
    }

    @Test
    void resetErasesNothingWhenTheDemoUserBelongsToAnotherAccount() {
        User owner = new User();
        owner.setId(1L);
        demoUser.setAccountOwner(owner);

        catchThrowable(service(true, DEMO_EMAIL)::reset);

        verify(eraser, never()).erase(any());
    }

    @Test
    void resetDoesNothingWhileTheDemoIsOff() {
        service(false, DEMO_EMAIL).reset();

        verify(eraser, never()).erase(any());
    }

    @Test
    void ensureSeededCreatesTheDemoUserWhenItDoesNotExist() {
        when(userRepository.findByEmailIgnoreCase(DEMO_EMAIL)).thenReturn(Optional.empty());

        service(true, DEMO_EMAIL).ensureSeeded();

        verify(userRepository).save(argThat(user -> DEMO_EMAIL.equals(user.getEmail())));
    }

    @Test
    void theDemoPasswordFitsInsideBcryptsSeventyTwoByteLimit() {
        when(userRepository.findByEmailIgnoreCase(DEMO_EMAIL)).thenReturn(Optional.empty());
        AtomicReference<String> rawPassword = new AtomicReference<>("");
        when(passwordEncoder.encode(anyString())).thenAnswer(invocation -> {
            rawPassword.set(invocation.getArgument(0));
            return "{bcrypt}encoded";
        });

        service(true, DEMO_EMAIL).ensureSeeded();

        assertThat(rawPassword.get().getBytes(StandardCharsets.UTF_8)).hasSizeLessThanOrEqualTo(72);
    }

    @Test
    void ensureSeededLeavesAnExistingDemoAccountAsItIs() {
        service(true, DEMO_EMAIL).ensureSeeded();

        verify(seeder, never()).seed(any());
    }

    @Test
    void signingInIsRefusedWhileTheDemoIsOff() {
        DemoAccountService service = service(false, DEMO_EMAIL);

        assertThatThrownBy(service::signInUser).isInstanceOf(ResourceNotFoundException.class);
    }

    private DemoAccountService service(boolean enabled, String email) {
        return new DemoAccountService(enabled, email, "Demo", userRepository, passwordEncoder, eraser, seeder);
    }
}
