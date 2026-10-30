package pt.finances.management;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import pt.finances.management.repository.ExpenseRepository;
import pt.finances.management.repository.ProfitRepository;
import pt.finances.management.repository.UserRepository;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:seed-data-integration",
        "spring.jpa.hibernate.ddl-auto=none",
        "spring.sql.init.mode=always",
        "spring.jpa.defer-datasource-initialization=true"
})
@AutoConfigureMockMvc
class SeedDataIntegrationTests {

    private static final String TEST_USER_EMAIL = "test@example.com";
    private static final String TEST_USER_PASSWORD = "TestPassword123!";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private ExpenseRepository expenseRepository;

    @Autowired
    private ProfitRepository profitRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void seededTestUserCanLoginAndAccessSeededExpenseAndProfitRecords() throws Exception {
        var testUser = userRepository.findByEmailIgnoreCase(TEST_USER_EMAIL).orElseThrow();

        assertThat(testUser.getName()).isEqualTo("Utilizador de Teste");
        assertThat(testUser.getRole()).isEqualTo("ROLE_USER");
        assertThat(testUser.getPassword()).isNotEqualTo(TEST_USER_PASSWORD);
        assertThat(passwordEncoder.matches(TEST_USER_PASSWORD, testUser.getPassword())).isTrue();
        assertThat(expenseRepository.findAllByUserIdOrderByDateDescIdDesc(testUser.getId())).hasSize(20);
        assertThat(profitRepository.findAllByUserIdOrderByDateDescIdDesc(testUser.getId())).hasSize(20);

        String loginResponse = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email": "test@example.com",
                                  "password": "TestPassword123!"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.user.email").value(TEST_USER_EMAIL))
                .andExpect(jsonPath("$.user.password").doesNotExist())
                .andReturn()
                .getResponse()
                .getContentAsString();

        String accessToken = objectMapper.readTree(loginResponse).get("accessToken").asString();

        mockMvc.perform(get("/api/expenses")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(20)))
                .andExpect(jsonPath("$[0].category").value("Fatura de serviços"))
                .andExpect(jsonPath("$[0].categoryPath").value("Serviços / Fatura de serviços"));

        mockMvc.perform(get("/api/profits")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(20)))
                .andExpect(jsonPath("$[0].category").value("Reembolso de serviços"))
                .andExpect(jsonPath("$[0].categoryPath").value("Reembolsos / Reembolso de serviços"));
    }

    @Test
    void testsLoadTheBaseSeedOnlyWithoutTheLocalProductCatalog() {
        Integer products = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM PRODUCT", Integer.class);
        Integer vendors = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM VENDOR", Integer.class);
        Integer litre = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM FINANCE_UNIT WHERE NAME = 'l'", Integer.class);

        assertThat(products).isZero();
        assertThat(vendors).isZero();
        assertThat(litre).isZero();
    }
}
