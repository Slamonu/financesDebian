package pt.finances.management;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import pt.finances.management.entity.FinanceCategory;
import pt.finances.management.entity.User;
import pt.finances.management.enums.CategoryType;
import pt.finances.management.repository.ExpenseRepository;
import pt.finances.management.repository.FinanceCategoryRepository;
import pt.finances.management.repository.FinanceUnitRepository;
import pt.finances.management.repository.ProfitRepository;
import pt.finances.management.repository.UserRepository;
import pt.finances.management.security.JwtService;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:auth-integration")
@AutoConfigureMockMvc
class AuthenticationApiIntegrationTests {

    private static final String RAW_PASSWORD = "StrongPassword123!";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private ExpenseRepository expenseRepository;

    @Autowired
    private ProfitRepository profitRepository;

    @Autowired
    private FinanceCategoryRepository categoryRepository;

    @Autowired
    private FinanceUnitRepository unitRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        profitRepository.deleteAll();
        expenseRepository.deleteAll();
        categoryRepository.deleteAllInBatch();
        unitRepository.deleteAllInBatch();
        userRepository.deleteAll();
    }

    @Test
    void validRegistrationReturnsTokenSavesEncodedPasswordAndDefaultRole() throws Exception {
        String response = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerJson("John Smith", "John@Example.com", RAW_PASSWORD)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.user.id").exists())
                .andExpect(jsonPath("$.user.name").value("John Smith"))
                .andExpect(jsonPath("$.user.email").value("john@example.com"))
                .andExpect(jsonPath("$.user.role").value("ROLE_USER"))
                .andExpect(jsonPath("$.user.password").doesNotExist())
                .andReturn()
                .getResponse()
                .getContentAsString();

        User savedUser = userRepository.findByEmailIgnoreCase("john@example.com").orElseThrow();
        assertThat(savedUser.getPassword()).isNotEqualTo(RAW_PASSWORD);
        assertThat(passwordEncoder.matches(RAW_PASSWORD, savedUser.getPassword())).isTrue();
        assertThat(savedUser.getRole()).isEqualTo("ROLE_USER");
        assertThat(response).doesNotContain(RAW_PASSWORD, savedUser.getPassword(), "password");
    }

    @Test
    void registrationCreatesTheDefaultUnitsOnce() throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerJson("John Smith", "john@example.com", RAW_PASSWORD)))
                .andExpect(status().isCreated());

        User savedUser = userRepository.findByEmailIgnoreCase("john@example.com").orElseThrow();
        assertThat(unitRepository.findAllByUserIdOrderByNameAsc(savedUser.getId()))
                .extracting(unit -> unit.getName())
                .containsExactly("g", "kg", "un.");
    }

    @Test
    void duplicateRegistrationReturnsConflictAndIsCaseInsensitive() throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerJson("John Smith", "John@Example.com", RAW_PASSWORD)))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerJson("John Again", "john@example.com", RAW_PASSWORD)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("An account with this email already exists"));
    }

    @Test
    void invalidRegistrationRequestsReturnBadRequest() throws Exception {
        assertBadRegistration(registerJson("", "john@example.com", RAW_PASSWORD));
        assertBadRegistration(registerJson("John Smith", "not-an-email", RAW_PASSWORD));
        assertBadRegistration(registerJson("John Smith", "john@example.com", ""));
        assertBadRegistration(registerJson("John Smith", "john@example.com", "short"));
    }

    @Test
    void registrationRequestCannotAssignAdminRole() throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "John Smith",
                                  "email": "john@example.com",
                                  "password": "StrongPassword123!",
                                  "role": "ROLE_ADMIN"
                                }
                                """))
                .andExpect(status().isBadRequest());

        assertThat(userRepository.findByEmailIgnoreCase("john@example.com")).isEmpty();
    }

    @Test
    void validLoginReturnsTokenAndSafeUserData() throws Exception {
        saveUser("John Smith", "john@example.com", RAW_PASSWORD);

        String response = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson("john@example.com", RAW_PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.user.name").value("John Smith"))
                .andExpect(jsonPath("$.user.email").value("john@example.com"))
                .andExpect(jsonPath("$.user.role").value("ROLE_USER"))
                .andExpect(jsonPath("$.user.password").doesNotExist())
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThat(response).doesNotContain(RAW_PASSWORD, "password");
    }

    @Test
    void wrongPasswordAndUnknownEmailReturnSameUnauthorizedMessage() throws Exception {
        saveUser("John Smith", "john@example.com", RAW_PASSWORD);

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson("john@example.com", "WrongPassword123!")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid email or password"));

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson("unknown@example.com", "WrongPassword123!")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid email or password"));
    }

    @Test
    void invalidLoginRequestsReturnBadRequest() throws Exception {
        assertBadLogin(loginJson("", RAW_PASSWORD));
        assertBadLogin(loginJson("not-an-email", RAW_PASSWORD));
        assertBadLogin(loginJson("john@example.com", ""));
    }

    @Test
    void validTokenAllowsProtectedEndpointAndRegistrationTokenWorksImmediately() throws Exception {
        String registrationResponse = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerJson("John Smith", "john@example.com", RAW_PASSWORD)))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();

        String accessToken = extractAccessToken(registrationResponse);

        mockMvc.perform(get("/api/expenses").header("Authorization", bearer(accessToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));

        FinanceCategory groceries = categoryRepository.save(FinanceCategory.builder()
                .name("Groceries")
                .type(CategoryType.EXPENSE)
                .user(userRepository.findByEmailIgnoreCase("john@example.com").orElseThrow())
                .build());
        mockMvc.perform(post("/api/expenses")
                        .header("Authorization", bearer(accessToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "amount": 45.90,
                                  "date": "2026-07-24",
                                  "categoryId": %d
                                }
                                """.formatted(groceries.getId())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.category").value("Groceries"));

        Long ownerId = expenseRepository.findAll().getFirst().getUser().getId();
        Long registeredUserId = userRepository.findByEmailIgnoreCase("john@example.com").orElseThrow().getId();
        assertThat(ownerId).isEqualTo(registeredUserId);
    }

    @Test
    void currentUserEndpointReturnsSafeUserDataForValidToken() throws Exception {
        saveUser("John Smith", "john@example.com", RAW_PASSWORD);
        String accessToken = jwtService.generateToken("john@example.com");

        mockMvc.perform(get("/api/auth/me").header("Authorization", bearer(accessToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("John Smith"))
                .andExpect(jsonPath("$.email").value("john@example.com"))
                .andExpect(jsonPath("$.role").value("ROLE_USER"))
                .andExpect(jsonPath("$.password").doesNotExist());

        mockMvc.perform(get("/api/auth/me"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void protectedEndpointsRejectMissingInvalidMalformedExpiredAndWrongSignatureTokens() throws Exception {
        saveUser("John Smith", "john@example.com", RAW_PASSWORD);

        mockMvc.perform(get("/api/expenses"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/expenses").header("Authorization", "Bearer invalid-token"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/expenses").header("Authorization", "Token invalid-token"))
                .andExpect(status().isUnauthorized());

        String validToken = jwtService.generateToken("john@example.com");
        String wrongSignatureToken = validToken.substring(0, validToken.length() - 1)
                + (validToken.endsWith("a") ? "b" : "a");
        mockMvc.perform(get("/api/expenses").header("Authorization", bearer(wrongSignatureToken)))
                .andExpect(status().isUnauthorized());

        JwtService shortLivedJwtService = new JwtService(objectMapper, "test-signing-secret-with-at-least-thirty-two-bytes", 1);
        String expiredToken = shortLivedJwtService.generateToken("john@example.com");
        Thread.sleep(1200);
        mockMvc.perform(get("/api/expenses").header("Authorization", bearer(expiredToken)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void authEndpointsArePublicAndFinanceEndpointsRemainProtected() throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerJson("John Smith", "john@example.com", RAW_PASSWORD)))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson("john@example.com", RAW_PASSWORD)))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/profits"))
                .andExpect(status().isUnauthorized());
    }

    private void assertBadRegistration(String requestBody) throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody))
                .andExpect(status().isBadRequest());
    }

    private void assertBadLogin(String requestBody) throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody))
                .andExpect(status().isBadRequest());
    }

    private User saveUser(String name, String email, String rawPassword) {
        return userRepository.save(User.builder()
                .name(name)
                .email(email)
                .password(passwordEncoder.encode(rawPassword))
                .role("ROLE_USER")
                .build());
    }

    private String registerJson(String name, String email, String password) {
        return """
                {
                  "name": "%s",
                  "email": "%s",
                  "password": "%s"
                }
                """.formatted(name, email, password);
    }

    private String loginJson(String email, String password) {
        return """
                {
                  "email": "%s",
                  "password": "%s"
                }
                """.formatted(email, password);
    }

    private String bearer(String token) {
        return "Bearer " + token;
    }

    private String extractAccessToken(String response) throws Exception {
        return objectMapper.readTree(response).get("accessToken").asString();
    }
}
