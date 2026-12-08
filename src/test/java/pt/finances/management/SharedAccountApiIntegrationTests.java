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
import pt.finances.management.entity.AccountInvite;
import pt.finances.management.entity.FinanceCategory;
import pt.finances.management.enums.CategoryType;
import pt.finances.management.repository.AccountInviteRepository;
import pt.finances.management.repository.FinanceCategoryRepository;
import pt.finances.management.repository.UserRepository;
import pt.finances.management.security.JwtService;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Issue #94: a shared account. The owner invites someone with a one-time link; whoever registers with it gets their
 * own login into the same data. Every expense and income has a Person and keeps who created and last edited it, and
 * every change is in the account's history.
 */
@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:shared-account-integration")
@AutoConfigureMockMvc
class SharedAccountApiIntegrationTests {

    private static final String PASSWORD = "StrongPassword123!";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private AccountInviteRepository inviteRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private FinanceCategoryRepository categoryRepository;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private ObjectMapper objectMapper;

    private String ownerToken;
    private Long ownerId;

    @BeforeEach
    void setUp() throws Exception {
        jdbcTemplate.update("DELETE FROM CHANGE_LOG");
        jdbcTemplate.update("DELETE FROM ACCOUNT_INVITE");
        jdbcTemplate.update("DELETE FROM EXPENSE");
        jdbcTemplate.update("DELETE FROM PROFIT");
        jdbcTemplate.update("DELETE FROM FINANCE_CATEGORY WHERE PARENT_CATEGORY_ID IS NOT NULL");
        jdbcTemplate.update("DELETE FROM FINANCE_CATEGORY");
        jdbcTemplate.update("DELETE FROM FINANCE_UNIT");
        jdbcTemplate.update("UPDATE USERS SET ACCOUNT_OWNER_ID = NULL");
        jdbcTemplate.update("DELETE FROM USERS");

        JsonNode owner = register("José", "jose@example.com", null).get("user");
        ownerId = owner.get("id").asLong();
        ownerToken = jwtService.generateToken("jose@example.com");
    }

    @Test
    void theOwnerCreatesAOneTimeInviteThatExpiresInSevenDays() throws Exception {
        JsonNode invite = createInvite(ownerToken);

        mockMvc.perform(get("/api/account/invites").header("Authorization", bearer(ownerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(invite.get("id").asLong()))
                .andExpect(jsonPath("$[0].token").doesNotExist())
                .andExpect(jsonPath("$[0].expiresAt").value(
                        Instant.parse(invite.get("createdAt").asString()).plus(7, ChronoUnit.DAYS).toString()));
    }

    @Test
    void onlyAHashOfTheInviteTokenIsStored() throws Exception {
        String token = createInvite(ownerToken).get("token").asString();

        AccountInvite stored = inviteRepository.findAll().getFirst();
        org.assertj.core.api.Assertions.assertThat(stored.getTokenHash()).hasSize(64).isNotEqualTo(token);
    }

    @Test
    void registeringWithAnInviteJoinsTheInvitersAccount() throws Exception {
        String token = createInvite(ownerToken).get("token").asString();

        registerRequest("Ana", "ana@example.com", token)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.user.name").value("Ana"))
                .andExpect(jsonPath("$.user.accountOwner").value(false));

        mockMvc.perform(get("/api/account/members").header("Authorization", bearer(ownerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].name").value("José"))
                .andExpect(jsonPath("$[0].accountOwner").value(true))
                .andExpect(jsonPath("$[0].you").value(true))
                .andExpect(jsonPath("$[1].name").value("Ana"))
                .andExpect(jsonPath("$[1].accountOwner").value(false))
                .andExpect(jsonPath("$[1].you").value(false));
    }

    @Test
    void aMemberSeesTheMembersWithThemselvesMarked() throws Exception {
        String anaToken = joinAs("Ana", "ana@example.com");

        mockMvc.perform(get("/api/account/members").header("Authorization", bearer(anaToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("José"))
                .andExpect(jsonPath("$[0].you").value(false))
                .andExpect(jsonPath("$[1].name").value("Ana"))
                .andExpect(jsonPath("$[1].you").value(true));
    }

    @Test
    void whoAmISaysWhetherTheUserOwnsTheAccount() throws Exception {
        String anaToken = joinAs("Ana", "ana@example.com");

        mockMvc.perform(get("/api/auth/me").header("Authorization", bearer(ownerToken)))
                .andExpect(jsonPath("$.accountOwner").value(true));
        mockMvc.perform(get("/api/auth/me").header("Authorization", bearer(anaToken)))
                .andExpect(jsonPath("$.name").value("Ana"))
                .andExpect(jsonPath("$.accountOwner").value(false));
    }

    @Test
    void anInviteWorksOnlyOnce() throws Exception {
        String token = createInvite(ownerToken).get("token").asString();
        registerRequest("Ana", "ana@example.com", token).andExpect(status().isCreated());

        registerRequest("Rita", "rita@example.com", token)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("This invite link is invalid, already used or expired"));
    }

    @Test
    void anExpiredInviteIsRejected() throws Exception {
        String token = createInvite(ownerToken).get("token").asString();
        jdbcTemplate.update("UPDATE ACCOUNT_INVITE SET EXPIRES_AT = ?", java.sql.Timestamp.from(Instant.now().minusSeconds(60)));

        registerRequest("Ana", "ana@example.com", token)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("This invite link is invalid, already used or expired"));
    }

    @Test
    void aRevokedInviteIsRejectedAndNoLongerPending() throws Exception {
        JsonNode invite = createInvite(ownerToken);
        mockMvc.perform(delete("/api/account/invites/{id}", invite.get("id").asLong())
                        .header("Authorization", bearer(ownerToken)))
                .andExpect(status().isNoContent());

        registerRequest("Ana", "ana@example.com", invite.get("token").asString())
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/account/invites").header("Authorization", bearer(ownerToken)))
                .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void anUnknownInviteIsRejectedAndNoAccountIsCreated() throws Exception {
        registerRequest("Ana", "ana@example.com", "not-a-real-token")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("This invite link is invalid, already used or expired"));

        org.assertj.core.api.Assertions.assertThat(userRepository.findByEmailIgnoreCase("ana@example.com")).isEmpty();
    }

    @Test
    void aMemberCannotManageInvites() throws Exception {
        String anaToken = joinAs("Ana", "ana@example.com");

        mockMvc.perform(post("/api/account/invites").header("Authorization", bearer(anaToken)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Only the account owner can manage invites"));
        mockMvc.perform(get("/api/account/invites").header("Authorization", bearer(anaToken)))
                .andExpect(status().isForbidden());
    }

    @Test
    void aMemberDoesNotGetDefaultUnitsOfTheirOwn() throws Exception {
        String anaToken = joinAs("Ana", "ana@example.com");

        mockMvc.perform(get("/api/units").header("Authorization", bearer(anaToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(3)));
    }

    @Test
    void bothMembersSeeAndEditTheSameRecords() throws Exception {
        String anaToken = joinAs("Ana", "ana@example.com");
        long expenseId = createExpense(anaToken, Map.of("amount", 12.5, "date", "2026-12-01", "categoryId", expenseCategory("Supermercado")))
                .get("id").asLong();

        mockMvc.perform(get("/api/expenses").header("Authorization", bearer(ownerToken)))
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(expenseId));
        mockMvc.perform(put("/api/expenses/{id}", expenseId)
                        .header("Authorization", bearer(ownerToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("amount", 13.0, "date", "2026-12-01", "categoryId", expenseCategory("Supermercado")))))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/categories").header("Authorization", bearer(ownerToken)))
                .andExpect(jsonPath("$[?(@.name == 'Supermercado')]", hasSize(1)));
    }

    @Test
    void aNewExpenseIsForWhoeverRecordsItAndSaysWhoCreatedIt() throws Exception {
        String anaToken = joinAs("Ana", "ana@example.com");

        mockMvc.perform(post("/api/expenses")
                        .header("Authorization", bearer(anaToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("amount", 12.5, "date", "2026-12-01", "categoryId", expenseCategory("Supermercado")))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.personName").value("Ana"))
                .andExpect(jsonPath("$.createdByName").value("Ana"))
                .andExpect(jsonPath("$.createdAt", notNullValue()))
                .andExpect(jsonPath("$.updatedByName", nullValue()))
                .andExpect(jsonPath("$.updatedAt", nullValue()));
    }

    @Test
    void anIncomeCanBeRecordedForAnotherMember() throws Exception {
        joinAs("Ana", "ana@example.com");
        long anaId = userRepository.findByEmailIgnoreCase("ana@example.com").orElseThrow().getId();

        mockMvc.perform(post("/api/profits")
                        .header("Authorization", bearer(ownerToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("amount", 1200, "date", "2026-12-01", "categoryId", incomeCategory("Salário"), "personId", anaId))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.personId").value(anaId))
                .andExpect(jsonPath("$.personName").value("Ana"))
                .andExpect(jsonPath("$.createdByName").value("José"));
    }

    @Test
    void someoneOutsideTheAccountCannotBeThePerson() throws Exception {
        register("Stranger", "stranger@example.com", null);
        long strangerId = userRepository.findByEmailIgnoreCase("stranger@example.com").orElseThrow().getId();

        mockMvc.perform(post("/api/expenses")
                        .header("Authorization", bearer(ownerToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("amount", 5, "date", "2026-12-01", "categoryId", expenseCategory("Café"), "personId", strangerId))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Choose a person from this account"));
    }

    @Test
    void anEditSaysWhoChangedItAndWhenAndCanChangeThePerson() throws Exception {
        String anaToken = joinAs("Ana", "ana@example.com");
        long expenseId = createExpense(anaToken, Map.of("amount", 12.5, "date", "2026-12-01", "categoryId", expenseCategory("Supermercado")))
                .get("id").asLong();

        mockMvc.perform(put("/api/expenses/{id}", expenseId)
                        .header("Authorization", bearer(ownerToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("amount", 12.5, "date", "2026-12-01", "categoryId", expenseCategory("Supermercado"), "personId", ownerId))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.personName").value("José"))
                .andExpect(jsonPath("$.createdByName").value("Ana"))
                .andExpect(jsonPath("$.updatedByName").value("José"))
                .andExpect(jsonPath("$.updatedAt", notNullValue()));
    }

    @Test
    void anEditThatChangesNothingKeepsTheRecordUnedited() throws Exception {
        long expenseId = createExpense(ownerToken, Map.of("amount", 12.5, "date", "2026-12-01", "categoryId", expenseCategory("Supermercado")))
                .get("id").asLong();

        mockMvc.perform(put("/api/expenses/{id}", expenseId)
                        .header("Authorization", bearer(ownerToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("amount", 12.5, "date", "2026-12-01", "categoryId", expenseCategory("Supermercado")))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.updatedByName", nullValue()));
    }

    @Test
    void anotherAccountSeesNoneOfTheSharedRecords() throws Exception {
        joinAs("Ana", "ana@example.com");
        createExpense(ownerToken, Map.of("amount", 12.5, "date", "2026-12-01", "categoryId", expenseCategory("Supermercado")));
        register("Stranger", "stranger@example.com", null);
        String strangerToken = jwtService.generateToken("stranger@example.com");

        mockMvc.perform(get("/api/expenses").header("Authorization", bearer(strangerToken)))
                .andExpect(jsonPath("$", hasSize(0)));
        mockMvc.perform(get("/api/account/members").header("Authorization", bearer(strangerToken)))
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].name").value("Stranger"));
        mockMvc.perform(get("/api/history").header("Authorization", bearer(strangerToken)))
                .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void theHistorySaysWhoDidWhatAndWhenNewestFirst() throws Exception {
        String anaToken = joinAs("Ana", "ana@example.com");
        long expenseId = createExpense(anaToken, Map.of("amount", 12.5, "date", "2026-12-01", "categoryId", expenseCategory("Supermercado"),
                "description", "Mercadona")).get("id").asLong();
        mockMvc.perform(put("/api/expenses/{id}", expenseId)
                        .header("Authorization", bearer(ownerToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("amount", 13.0, "date", "2026-12-01", "categoryId", expenseCategory("Supermercado"),
                                "description", "Mercadona"))))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/history").param("entityType", "expense").header("Authorization", bearer(anaToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].action").value("UPDATED"))
                .andExpect(jsonPath("$[0].actorName").value("José"))
                .andExpect(jsonPath("$[0].entityId").value(expenseId))
                .andExpect(jsonPath("$[0].entityLabel").value("2026-12-01 · Mercadona"))
                .andExpect(jsonPath("$[0].occurredAt", notNullValue()))
                .andExpect(jsonPath("$[0].changes", hasSize(1)))
                .andExpect(jsonPath("$[0].changes[0].field").value("amount"))
                .andExpect(jsonPath("$[0].changes[0].before").value("12.50"))
                .andExpect(jsonPath("$[0].changes[0].after").value("13.00"))
                .andExpect(jsonPath("$[1].action").value("CREATED"))
                .andExpect(jsonPath("$[1].actorName").value("Ana"));
    }

    @Test
    void theHistoryCanBeFilteredByPerson() throws Exception {
        String anaToken = joinAs("Ana", "ana@example.com");
        long anaId = userRepository.findByEmailIgnoreCase("ana@example.com").orElseThrow().getId();
        createExpense(anaToken, Map.of("amount", 12.5, "date", "2026-12-01", "categoryId", expenseCategory("Supermercado")));
        createExpense(ownerToken, Map.of("amount", 40, "date", "2026-12-02", "categoryId", expenseCategory("Combustível")));

        mockMvc.perform(get("/api/history").param("personId", String.valueOf(anaId)).header("Authorization", bearer(ownerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].actorName", org.hamcrest.Matchers.everyItem(org.hamcrest.Matchers.is("Ana"))))
                .andExpect(jsonPath("$[?(@.entityType == 'MEMBER')]", hasSize(1)))
                .andExpect(jsonPath("$[?(@.entityType == 'EXPENSE')]", hasSize(1)));
    }

    @Test
    void theHistoryKeepsDeletedRecords() throws Exception {
        long expenseId = createExpense(ownerToken, Map.of("amount", 12.5, "date", "2026-12-01", "categoryId", expenseCategory("Supermercado")))
                .get("id").asLong();
        mockMvc.perform(delete("/api/expenses/{id}", expenseId).header("Authorization", bearer(ownerToken)))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/history").param("entityType", "EXPENSE").header("Authorization", bearer(ownerToken)))
                .andExpect(jsonPath("$[0].action").value("DELETED"))
                .andExpect(jsonPath("$[0].entityLabel").value("2026-12-01 · Supermercado"))
                .andExpect(jsonPath("$[0].changes[?(@.field == 'amount')].before").value(org.hamcrest.Matchers.contains("12.50")));
    }

    @Test
    void anUnknownKindOfRecordIsRejected() throws Exception {
        mockMvc.perform(get("/api/history").param("entityType", "BANANA").header("Authorization", bearer(ownerToken)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void accountAndHistoryNeedASignedInUser() throws Exception {
        mockMvc.perform(get("/api/account/members")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/history")).andExpect(status().isUnauthorized());
    }

    @Test
    void theAccountAndHistoryPagesRender() throws Exception {
        mockMvc.perform(get("/account")).andExpect(status().isOk());
        mockMvc.perform(get("/history")).andExpect(status().isOk());
    }

    private String joinAs(String name, String email) throws Exception {
        String token = createInvite(ownerToken).get("token").asString();
        registerRequest(name, email, token).andExpect(status().isCreated());
        return jwtService.generateToken(email);
    }

    private JsonNode createInvite(String token) throws Exception {
        String body = mockMvc.perform(post("/api/account/invites").header("Authorization", bearer(token)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body);
    }

    private JsonNode createExpense(String token, Map<String, Object> request) throws Exception {
        String body = mockMvc.perform(post("/api/expenses")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(request)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body);
    }

    private JsonNode register(String name, String email, String inviteToken) throws Exception {
        String body = registerRequest(name, email, inviteToken)
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body);
    }

    private ResultActions registerRequest(String name, String email, String inviteToken) throws Exception {
        Map<String, Object> request = new java.util.HashMap<>(Map.of("name", name, "email", email, "password", PASSWORD));
        if (inviteToken != null) {
            request.put("inviteToken", inviteToken);
        }
        return mockMvc.perform(post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(request)));
    }

    /** The id of the account's root EXPENSE category with that name, saved first if needed (#52). */
    private long expenseCategory(String name) {
        return rootCategory(name, CategoryType.EXPENSE);
    }

    /** The id of the account's root INCOME category with that name, saved first if needed (#52). */
    private long incomeCategory(String name) {
        return rootCategory(name, CategoryType.INCOME);
    }

    private long rootCategory(String name, CategoryType type) {
        return categoryRepository.findByUserIdAndTypeAndParentCategoryIsNullAndNameIgnoreCase(ownerId, type, name)
                .orElseGet(() -> categoryRepository.save(FinanceCategory.builder()
                        .name(name)
                        .type(type)
                        .user(userRepository.findById(ownerId).orElseThrow())
                        .build()))
                .getId();
    }

    private String json(Map<String, ?> value) {
        return objectMapper.writeValueAsString(value);
    }

    private static String bearer(String token) {
        return "Bearer " + token;
    }
}
