package pt.finances.management;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import pt.finances.management.entity.User;
import pt.finances.management.repository.UserRepository;
import pt.finances.management.security.JwtService;

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * #95: a query parameter or path variable that cannot be converted to its type answers 400 with a clear
 * message, not 500 "Unexpected server error".
 */
@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:request-parameter-errors")
@AutoConfigureMockMvc
class RequestParameterErrorApiIntegrationTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JwtService jwtService;

    private String token;

    @BeforeEach
    void setUp() {
        User user = userRepository.save(User.builder()
                .email("request-parameters-" + UUID.randomUUID() + "@example.com")
                .password("{noop}password")
                .name("Request Parameters User")
                .build());
        token = jwtService.generateToken(user.getEmail());
    }

    @Test
    void unknownCategoryTypeIsABadRequestThatListsTheAcceptedTypes() throws Exception {
        mockMvc.perform(get("/api/categories")
                        .param("type", "PROFIT")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid value for type: must be one of EXPENSE, INCOME"))
                .andExpect(jsonPath("$.path").value("/api/categories"));
    }

    @Test
    void textInsteadOfACategoryIdIsABadRequest() throws Exception {
        mockMvc.perform(delete("/api/categories/{categoryId}", "abc")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid value for categoryId"));
    }

    @Test
    void knownCategoryTypeStillWorks() throws Exception {
        mockMvc.perform(get("/api/categories")
                        .param("type", "INCOME")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk());
    }

    private static String bearer(String token) {
        return "Bearer " + token;
    }
}
