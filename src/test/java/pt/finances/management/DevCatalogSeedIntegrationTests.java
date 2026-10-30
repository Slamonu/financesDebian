package pt.finances.management;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import pt.finances.management.invoice.parser.PortugueseNifValidator;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Loads data.sql plus the local-only default product catalog, exactly as the local H2 app does,
 * and checks that the catalog is consistent and that new rows can be created on the first attempt.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:dev-catalog-seed",
        "spring.jpa.hibernate.ddl-auto=none",
        "spring.sql.init.mode=always",
        "spring.jpa.defer-datasource-initialization=true",
        "spring.sql.init.data-locations=classpath:data.sql,classpath:seed/dev-catalog.sql"
})
@AutoConfigureMockMvc
class DevCatalogSeedIntegrationTests {

    private static final long TEST_USER_ID = 1L;
    private static final int EXPECTED_PRODUCTS = 115;
    private static final int EXPECTED_VENDORS = 16;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void seedLoadsTheFullCatalogForTheTestUser() {
        assertThat(count("SELECT COUNT(*) FROM PRODUCT WHERE USER_ID = ?")).isEqualTo(EXPECTED_PRODUCTS);
        assertThat(count("SELECT COUNT(*) FROM VENDOR WHERE USER_ID = ?")).isEqualTo(EXPECTED_VENDORS);
        assertThat(count("SELECT COUNT(*) FROM FINANCE_UNIT WHERE USER_ID = ? AND NAME = 'l'")).isEqualTo(1);

        assertThat(count("""
                SELECT COUNT(*) FROM PRODUCT p
                JOIN FINANCE_CATEGORY c ON c.ID = p.CATEGORY_ID
                WHERE p.USER_ID = ? AND (c.TYPE <> 'EXPENSE' OR c.PARENT_CATEGORY_ID IS NULL OR c.USER_ID <> p.USER_ID)
                """)).as("every product uses an expense subcategory of the same user").isZero();

        assertThat(count("""
                SELECT COUNT(*) FROM PRODUCT p
                JOIN FINANCE_UNIT u ON u.ID = p.UNIT_ID
                WHERE p.USER_ID = ? AND u.USER_ID <> p.USER_ID
                """)).as("every product uses a unit of the same user").isZero();

        assertThat(count("""
                SELECT COUNT(*) FROM PRODUCT
                WHERE USER_ID = ? AND (DEFAULT_UNIT_PRICE IS NULL OR DEFAULT_UNIT_PRICE <= 0)
                """)).as("every product has a positive default price").isZero();

        BigDecimal bananaPrice = jdbcTemplate.queryForObject("""
                SELECT p.DEFAULT_UNIT_PRICE FROM PRODUCT p
                JOIN FINANCE_UNIT u ON u.ID = p.UNIT_ID
                WHERE p.USER_ID = ? AND p.NAME = 'Banana' AND u.NAME = 'kg'
                """, BigDecimal.class, TEST_USER_ID);
        assertThat(bananaPrice).isEqualByComparingTo("1.29");
    }

    @Test
    void seededVendorNifsAreValidPortugueseNifs() {
        PortugueseNifValidator validator = new PortugueseNifValidator();
        List<String> nifs = jdbcTemplate.queryForList(
                "SELECT NIF FROM VENDOR WHERE USER_ID = ? AND NIF IS NOT NULL", String.class, TEST_USER_ID);

        assertThat(nifs).isNotEmpty().allSatisfy(nif -> assertThat(validator.isValid(nif)).as(nif).isTrue());
    }

    @Test
    @DirtiesContext(methodMode = DirtiesContext.MethodMode.AFTER_METHOD)
    void newCategoriesUnitsVendorsAndProductsAreCreatedOnTheFirstAttempt() throws Exception {
        String token = login();

        String categoryResponse = mockMvc.perform(post("/api/categories")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "Categoria de teste", "type": "EXPENSE", "parentCategoryId": null}
                                """))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        long rootId = objectMapper.readTree(categoryResponse).get("id").asLong();

        String subcategoryResponse = mockMvc.perform(post("/api/categories")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "Subcategoria de teste", "type": "EXPENSE", "parentCategoryId": %d}
                                """.formatted(rootId)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        long subcategoryId = objectMapper.readTree(subcategoryResponse).get("id").asLong();

        String unitResponse = mockMvc.perform(post("/api/units")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "ml"}
                                """))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        long unitId = objectMapper.readTree(unitResponse).get("id").asLong();

        mockMvc.perform(post("/api/vendors")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "Loja de teste", "nif": null, "location": "Porto"}
                                """))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/products")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "Produto de teste", "categoryId": %d, "unitId": %d, "defaultUnitPrice": 1.25}
                                """.formatted(subcategoryId, unitId)))
                .andExpect(status().isCreated());

        assertThat(count("SELECT COUNT(*) FROM PRODUCT WHERE USER_ID = ?")).isEqualTo(EXPECTED_PRODUCTS + 1);
    }

    private int count(String sql) {
        Integer value = jdbcTemplate.queryForObject(sql, Integer.class, TEST_USER_ID);
        return value == null ? 0 : value;
    }

    private String login() throws Exception {
        String response = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email": "test@example.com", "password": "TestPassword123!"}
                                """))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).get("accessToken").asString();
    }
}
