package pt.finances.management;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import pt.finances.management.security.JwtService;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.HashMap;
import java.util.Map;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Issue #105: dark mode. Each user has their own theme (System, Light or Dark), saved on their login so it is the
 * same on every device; the other members of a shared account keep theirs (INV-ID-6).
 */
@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:theme-preference-integration")
@AutoConfigureMockMvc
class ThemePreferenceApiIntegrationTests {

    private static final String PASSWORD = "StrongPassword123!";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private ObjectMapper objectMapper;

    private String ownerToken;

    @BeforeEach
    void setUp() throws Exception {
        jdbcTemplate.update("DELETE FROM CHANGE_LOG");
        jdbcTemplate.update("DELETE FROM ACCOUNT_INVITE");
        jdbcTemplate.update("DELETE FROM FINANCE_UNIT");
        jdbcTemplate.update("UPDATE USERS SET ACCOUNT_OWNER_ID = NULL");
        jdbcTemplate.update("DELETE FROM USERS");

        register("José", "jose@example.com", null).andExpect(status().isCreated());
        ownerToken = jwtService.generateToken("jose@example.com");
    }

    @Test
    void aNewUserFollowsTheSystemTheme() throws Exception {
        mockMvc.perform(get("/api/auth/me").header("Authorization", bearer(ownerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.theme").value("SYSTEM"));
    }

    @Test
    void theChosenThemeIsInTheAnswerAndInMe() throws Exception {
        setTheme(ownerToken, "{\"theme\":\"DARK\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("jose@example.com"))
                .andExpect(jsonPath("$.theme").value("DARK"));

        mockMvc.perform(get("/api/auth/me").header("Authorization", bearer(ownerToken)))
                .andExpect(jsonPath("$.theme").value("DARK"));
    }

    @Test
    void theChosenThemeComesWithTheLoginOnAnotherDevice() throws Exception {
        setTheme(ownerToken, "{\"theme\":\"LIGHT\"}").andExpect(status().isOk());

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("email", "jose@example.com", "password", PASSWORD))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.theme").value("LIGHT"));
    }

    @Test
    void eachMemberOfASharedAccountHasTheirOwnTheme() throws Exception {
        String memberToken = joinAs("Ana", "ana@example.com");

        setTheme(ownerToken, "{\"theme\":\"DARK\"}").andExpect(status().isOk());

        mockMvc.perform(get("/api/auth/me").header("Authorization", bearer(memberToken)))
                .andExpect(jsonPath("$.theme").value("SYSTEM"));
    }

    @Test
    void anotherThemeIsRejected() throws Exception {
        setTheme(ownerToken, "{\"theme\":\"BLUE\"}").andExpect(status().isBadRequest());
    }

    @Test
    void aMissingThemeIsRejected() throws Exception {
        setTheme(ownerToken, "{}").andExpect(status().isBadRequest());
    }

    @Test
    void changingTheThemeIsNotInTheHistory() throws Exception {
        setTheme(ownerToken, "{\"theme\":\"DARK\"}").andExpect(status().isOk());

        mockMvc.perform(get("/api/history").header("Authorization", bearer(ownerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void theThemeCanOnlyBeChangedWhenSignedIn() throws Exception {
        mockMvc.perform(put("/api/auth/me/theme")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"theme\":\"DARK\"}"))
                .andExpect(status().isUnauthorized());
    }

    private ResultActions setTheme(String token, String body) throws Exception {
        return mockMvc.perform(put("/api/auth/me/theme")
                .header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private String joinAs(String name, String email) throws Exception {
        String invite = mockMvc.perform(post("/api/account/invites").header("Authorization", bearer(ownerToken)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        JsonNode token = objectMapper.readTree(invite).get("token");
        register(name, email, token.asString()).andExpect(status().isCreated());
        return jwtService.generateToken(email);
    }

    private ResultActions register(String name, String email, String inviteToken) throws Exception {
        Map<String, Object> request = new HashMap<>(Map.of("name", name, "email", email, "password", PASSWORD));
        if (inviteToken != null) {
            request.put("inviteToken", inviteToken);
        }
        return mockMvc.perform(post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(request)));
    }

    private String json(Map<String, ?> value) {
        return objectMapper.writeValueAsString(value);
    }

    private static String bearer(String token) {
        return "Bearer " + token;
    }
}
