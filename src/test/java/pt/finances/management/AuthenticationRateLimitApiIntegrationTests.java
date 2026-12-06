package pt.finances.management;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import pt.finances.management.entity.User;
import pt.finances.management.repository.UserRepository;

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * #13: login and register are rate limited. Small limits here (2 failed logins per account, 4 per address,
 * 2 registrations per address); every test uses its own client addresses and accounts, because the limiter keeps
 * its counts for the whole test class.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:auth-rate-limit",
        "security.rate-limit.enabled=true",
        "security.rate-limit.login-failures-per-account=2",
        "security.rate-limit.login-failures-per-address=4",
        "security.rate-limit.login-window-minutes=15",
        "security.rate-limit.registrations-per-address=2",
        "security.rate-limit.registration-window-minutes=60"
})
@AutoConfigureMockMvc
class AuthenticationRateLimitApiIntegrationTests {

    private static final String PASSWORD = "StrongPassword123!";
    private static final String WRONG_PASSWORD = "WrongPassword123!";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    void afterTwoFailedLoginsEvenTheRightPasswordIsRefusedWith429AndRetryAfter() throws Exception {
        String email = existingUser();
        login("10.13.1.1", email, WRONG_PASSWORD).andExpect(status().isUnauthorized());
        login("10.13.1.1", email, WRONG_PASSWORD).andExpect(status().isUnauthorized());

        login("10.13.1.2", email, PASSWORD)
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.message").value("Too many attempts. Try again in 15 minutes."));
    }

    @Test
    void anotherAccountFromAnotherAddressCanStillLogIn() throws Exception {
        String locked = existingUser();
        String other = existingUser();
        login("10.13.2.1", locked, WRONG_PASSWORD);
        login("10.13.2.1", locked, WRONG_PASSWORD);

        login("10.13.2.2", other, PASSWORD).andExpect(status().isOk());
    }

    @Test
    void aSuccessfulLoginResetsTheAccountFailures() throws Exception {
        String email = existingUser();
        login("10.13.3.1", email, WRONG_PASSWORD).andExpect(status().isUnauthorized());
        login("10.13.3.1", email, PASSWORD).andExpect(status().isOk());
        login("10.13.3.1", email, WRONG_PASSWORD).andExpect(status().isUnauthorized());

        login("10.13.3.1", email, PASSWORD).andExpect(status().isOk());
    }

    @Test
    void tooManyFailuresFromOneAddressBlockEveryAccountFromThatAddress() throws Exception {
        for (int i = 0; i < 4; i++) {
            login("10.13.4.1", "nobody-" + i + "@example.com", WRONG_PASSWORD).andExpect(status().isUnauthorized());
        }

        login("10.13.4.1", existingUser(), PASSWORD).andExpect(status().isTooManyRequests());
    }

    @Test
    void theThirdRegistrationFromOneAddressIsRefused() throws Exception {
        register("10.13.5.1").andExpect(status().isCreated());
        register("10.13.5.1").andExpect(status().isCreated());

        register("10.13.5.1")
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"));
    }

    private String existingUser() {
        String email = "rate-limit-" + UUID.randomUUID() + "@example.com";
        userRepository.save(User.builder()
                .name("Rate Limit User")
                .email(email)
                .password(passwordEncoder.encode(PASSWORD))
                .role("ROLE_USER")
                .build());
        return email;
    }

    private ResultActions login(String address, String email, String password) throws Exception {
        return mockMvc.perform(post("/api/auth/login")
                .with(from(address))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"email": "%s", "password": "%s"}
                        """.formatted(email, password)));
    }

    private ResultActions register(String address) throws Exception {
        return mockMvc.perform(post("/api/auth/register")
                .with(from(address))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"name": "New User", "email": "%s", "password": "%s"}
                        """.formatted("new-" + UUID.randomUUID() + "@example.com", PASSWORD)));
    }

    private static RequestPostProcessor from(String address) {
        return request -> {
            request.setRemoteAddr(address);
            return request;
        };
    }
}
