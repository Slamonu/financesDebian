package pt.finances.management;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;
import pt.finances.management.entity.FinanceCategory;
import pt.finances.management.entity.FinanceUnit;
import pt.finances.management.entity.User;
import pt.finances.management.enums.CategoryType;
import pt.finances.management.repository.FinanceCategoryRepository;
import pt.finances.management.repository.FinanceUnitRepository;
import pt.finances.management.repository.ProductRepository;
import pt.finances.management.repository.UserRepository;
import pt.finances.management.security.JwtService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:products-api")
@AutoConfigureMockMvc
class ProductApiIntegrationTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private FinanceCategoryRepository categoryRepository;

    @Autowired
    private FinanceUnitRepository unitRepository;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private ObjectMapper objectMapper;

    private User currentUser;
    private User otherUser;
    private FinanceCategory currentCategory;
    private FinanceCategory otherCategory;
    private FinanceUnit currentUnit;
    private FinanceUnit otherUnit;
    private String currentUserToken;
    private String otherUserToken;

    @BeforeEach
    void setUp() {
        productRepository.deleteAllInBatch();
        categoryRepository.deleteAllInBatch();
        unitRepository.deleteAllInBatch();
        userRepository.deleteAll();

        currentUser = userRepository.save(User.builder()
                .email("current-products@example.com")
                .password("{noop}password")
                .name("Current User")
                .build());
        otherUser = userRepository.save(User.builder()
                .email("other-products@example.com")
                .password("{noop}password")
                .name("Other User")
                .build());
        currentCategory = categoryRepository.save(category("Groceries", CategoryType.EXPENSE, currentUser));
        otherCategory = categoryRepository.save(category("Hardware", CategoryType.EXPENSE, otherUser));
        currentUnit = unitRepository.save(unit("kg", currentUser));
        otherUnit = unitRepository.save(unit("box", otherUser));
        currentUserToken = jwtService.generateToken(currentUser.getEmail());
        otherUserToken = jwtService.generateToken(otherUser.getEmail());
    }

    @Test
    void authenticatedUserCreatesListsUpdatesAndDeletesOwnProduct() throws Exception {
        String response = mockMvc.perform(post("/api/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Authorization", bearer(currentUserToken))
                        .content("""
                                {
                                  "name": "Rice",
                                  "categoryId": %d,
                                  "unitId": %d,
                                  "defaultUnitPrice": 1.25,
                                  "notes": "Pantry staple"
                                }
                                """.formatted(currentCategory.getId(), currentUnit.getId())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Rice"))
                .andExpect(jsonPath("$.categoryId").value(currentCategory.getId()))
                .andExpect(jsonPath("$.categoryName").value("Groceries"))
                .andExpect(jsonPath("$.unitId").value(currentUnit.getId()))
                .andExpect(jsonPath("$.unitName").value("kg"))
                .andExpect(jsonPath("$.defaultUnitPrice").value(1.25))
                .andExpect(jsonPath("$.notes").value("Pantry staple"))
                .andReturn()
                .getResponse()
                .getContentAsString();

        Long productId = objectMapper.readTree(response).get("id").asLong();

        mockMvc.perform(get("/api/products")
                        .header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(productId))
                .andExpect(jsonPath("$[0].name").value("Rice"));

        mockMvc.perform(put("/api/products/{productId}", productId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Authorization", bearer(currentUserToken))
                        .content("""
                                {
                                  "name": "Brown rice",
                                  "categoryId": %d,
                                  "unitId": %d,
                                  "defaultUnitPrice": 1.50,
                                  "notes": "Whole grain"
                                }
                                """.formatted(currentCategory.getId(), currentUnit.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Brown rice"))
                .andExpect(jsonPath("$.defaultUnitPrice").value(1.50))
                .andExpect(jsonPath("$.notes").value("Whole grain"));

        mockMvc.perform(delete("/api/products/{productId}", productId)
                        .header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isNoContent());

        assertThat(productRepository.findById(productId)).isEmpty();
    }

    @Test
    void productReferencesMustBelongToCurrentUserAndUseExpenseCategory() throws Exception {
        FinanceCategory incomeCategory = categoryRepository.save(category("Salary", CategoryType.INCOME, currentUser));

        mockMvc.perform(post("/api/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Authorization", bearer(currentUserToken))
                        .content("""
                                {"name":"Hammer","categoryId":%d,"unitId":%d}
                                """.formatted(otherCategory.getId(), currentUnit.getId())))
                .andExpect(status().isNotFound());

        mockMvc.perform(post("/api/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Authorization", bearer(currentUserToken))
                        .content("""
                                {"name":"Hammer","categoryId":%d,"unitId":%d}
                                """.formatted(currentCategory.getId(), otherUnit.getId())))
                .andExpect(status().isNotFound());

        mockMvc.perform(post("/api/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Authorization", bearer(currentUserToken))
                        .content("""
                                {"name":"Salary product","categoryId":%d,"unitId":%d}
                                """.formatted(incomeCategory.getId(), currentUnit.getId())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Product category must be an expense category"));
    }

    @Test
    void usersOnlySeeTheirOwnProducts() throws Exception {
        mockMvc.perform(post("/api/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Authorization", bearer(currentUserToken))
                        .content("""
                                {"name":"Rice","categoryId":%d,"unitId":%d}
                                """.formatted(currentCategory.getId(), currentUnit.getId())))
                .andExpect(status().isCreated());

        mockMvc.perform(get("/api/products")
                        .header("Authorization", bearer(otherUserToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void categoryUsedByAProductCannotBeDeletedAndThePageIsToldWhy() throws Exception {
        createRice();

        mockMvc.perform(delete("/api/categories/{categoryId}", currentCategory.getId())
                        .header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Category is used by catalog products"));

        assertThat(categoryRepository.findById(currentCategory.getId())).isPresent();
    }

    @Test
    void unitUsedByAProductCannotBeDeletedAndThePageIsToldWhy() throws Exception {
        createRice();

        mockMvc.perform(delete("/api/units/{unitId}", currentUnit.getId())
                        .header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Unit is used by catalog products"));

        assertThat(unitRepository.findById(currentUnit.getId())).isPresent();
    }

    private void createRice() throws Exception {
        mockMvc.perform(post("/api/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Authorization", bearer(currentUserToken))
                        .content("""
                                {"name":"Rice","categoryId":%d,"unitId":%d}
                                """.formatted(currentCategory.getId(), currentUnit.getId())))
                .andExpect(status().isCreated());
    }

    @Test
    void unauthenticatedProductAccessIsRejected() throws Exception {
        mockMvc.perform(get("/api/products"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isUnauthorized());
    }

    private FinanceCategory category(String name, CategoryType type, User user) {
        return FinanceCategory.builder()
                .name(name)
                .type(type)
                .user(user)
                .build();
    }

    private FinanceUnit unit(String name, User user) {
        return FinanceUnit.builder()
                .name(name)
                .user(user)
                .build();
    }

    private String bearer(String token) {
        return "Bearer " + token;
    }
}
