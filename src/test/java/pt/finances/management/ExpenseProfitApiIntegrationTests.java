package pt.finances.management;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import pt.finances.management.entity.Expense;
import pt.finances.management.entity.FinanceCategory;
import pt.finances.management.entity.FinanceUnit;
import pt.finances.management.entity.Profit;
import pt.finances.management.entity.User;
import pt.finances.management.enums.CategoryType;
import pt.finances.management.repository.ExpenseRepository;
import pt.finances.management.repository.ExpenseInvoiceAttachmentRepository;
import pt.finances.management.repository.FinanceCategoryRepository;
import pt.finances.management.repository.FinanceUnitRepository;
import pt.finances.management.repository.ProfitRepository;
import pt.finances.management.repository.UserRepository;
import pt.finances.management.security.JwtService;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:api-integration")
@AutoConfigureMockMvc
class ExpenseProfitApiIntegrationTests {

    /** PNG signature + bytes: uploads are recognised by their content (#15). */
    private static final byte[] PNG_RECEIPT = {
            (byte) 0x89, 'P', 'N', 'G', 0x0d, 0x0a, 0x1a, 0x0a, 'i', 'n', 'v', 'o', 'i', 'c', 'e'};

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private ExpenseRepository expenseRepository;

    @Autowired
    private ExpenseInvoiceAttachmentRepository attachmentRepository;

    @Autowired
    private ProfitRepository profitRepository;

    @Autowired
    private FinanceCategoryRepository categoryRepository;

    @Autowired
    private FinanceUnitRepository unitRepository;

    @Autowired
    private JwtService jwtService;

    private final ObjectMapper objectMapper = new ObjectMapper();


    private User currentUser;
    private User otherUser;
    private String currentUserToken;

    @BeforeEach
    void setUp() {
        profitRepository.deleteAll();
        attachmentRepository.deleteAll();
        expenseRepository.deleteAll();
        categoryRepository.deleteAllInBatch();
        unitRepository.deleteAllInBatch();
        userRepository.deleteAll();

        currentUser = userRepository.save(User.builder()
                .email("current@example.com")
                .password("{noop}password")
                .name("Current User")
                .build());
        otherUser = userRepository.save(User.builder()
                .email("other@example.com")
                .password("{noop}password")
                .name("Other User")
                .build());
        currentUserToken = jwtService.generateToken(currentUser.getEmail());
    }

    @Test
    void authenticatedUserRetrievesOnlyTheirOwnExpenses() throws Exception {
        expenseRepository.save(expense("Groceries", "45.90", LocalDate.of(2026, 7, 23), currentUser));
        expenseRepository.save(expense("Fuel", "20.00", LocalDate.of(2026, 7, 24), otherUser));

        mockMvc.perform(get("/api/expenses").header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].category").value("Groceries"));
    }

    @Test
    void pageRoutesRenderAndRootRedirectsToLogin() throws Exception {
        mockMvc.perform(get("/"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));

        mockMvc.perform(get("/login"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/dashboard"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("id=\"transactionsTableBody\" data-row-limit=\"5\"")))
                .andExpect(content().string(containsString("My transactions")))
                .andExpect(content().string(org.hamcrest.Matchers.not(containsString("id=\"expensesTableBody\" data-row-limit=\"5\""))))
                .andExpect(content().string(org.hamcrest.Matchers.not(containsString("id=\"profitsTableBody\" data-row-limit=\"5\""))));

        mockMvc.perform(get("/expenses"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("id=\"expenseCategorySelect\"")))
                .andExpect(content().string(containsString("id=\"expenseSubcategorySelect\"")))
                .andExpect(content().string(containsString("id=\"expenseDescription\"")))
                .andExpect(content().string(org.hamcrest.Matchers.not(containsString("id=\"expenseNewCategory\""))))
                .andExpect(content().string(containsString("id=\"expenseFilterCategorySelect\"")))
                .andExpect(content().string(containsString("id=\"expenseFilterSubcategorySelect\"")))
                .andExpect(content().string(containsString("id=\"expenseDateFrom\"")))
                .andExpect(content().string(containsString("id=\"expenseDateTo\"")))
                .andExpect(content().string(containsString("id=\"expenseAmountMin\"")))
                .andExpect(content().string(containsString("id=\"expenseAmountMax\"")))
                .andExpect(content().string(containsString("id=\"expensesPageSize\"")))
                .andExpect(content().string(containsString("id=\"expensesTableTotal\"")))
                .andExpect(content().string(containsString("data-record-type=\"EXPENSE\" data-actions=\"true\"")))
                .andExpect(content().string(containsString("Actions")))
                .andExpect(content().string(containsString("<section class=\"panel span-3\">")))
                .andExpect(content().string(containsString("data-page-info-for=\"expensesTableBody\"")));

        mockMvc.perform(get("/incomes"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("id=\"profitCategorySelect\"")))
                .andExpect(content().string(containsString("id=\"profitSubcategorySelect\"")))
                .andExpect(content().string(containsString("id=\"profitDescription\"")))
                .andExpect(content().string(org.hamcrest.Matchers.not(containsString("id=\"profitNewCategory\""))))
                .andExpect(content().string(containsString("id=\"profitFilterCategorySelect\"")))
                .andExpect(content().string(containsString("id=\"profitFilterSubcategorySelect\"")))
                .andExpect(content().string(containsString("id=\"profitDateFrom\"")))
                .andExpect(content().string(containsString("id=\"profitDateTo\"")))
                .andExpect(content().string(containsString("id=\"profitAmountMin\"")))
                .andExpect(content().string(containsString("id=\"profitAmountMax\"")))
                .andExpect(content().string(containsString("id=\"profitsPageSize\"")))
                .andExpect(content().string(containsString("id=\"profitsTableTotal\"")))
                .andExpect(content().string(containsString("data-record-type=\"INCOME\" data-actions=\"true\"")))
                .andExpect(content().string(containsString("Actions")))
                .andExpect(content().string(containsString("<section class=\"panel span-3\">")))
                .andExpect(content().string(containsString("data-page-info-for=\"profitsTableBody\"")));

        mockMvc.perform(get("/categories"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("id=\"expenseCategoryForm\"")))
                .andExpect(content().string(containsString("id=\"incomeCategoryForm\"")))
                .andExpect(content().string(containsString("id=\"categoriesSearchInput\"")))
                .andExpect(content().string(containsString("id=\"expenseParentCategorySelect\"")))
                .andExpect(content().string(containsString("id=\"incomeParentCategorySelect\"")))
                .andExpect(content().string(containsString("id=\"unitForm\"")))
                .andExpect(content().string(containsString("id=\"unitsTableBody\"")))
                .andExpect(content().string(containsString("id=\"expenseCategoriesTableBody\"")))
                .andExpect(content().string(containsString("id=\"incomeCategoriesTableBody\"")))
                .andExpect(content().string(org.hamcrest.Matchers.not(containsString("??category.parent_en??"))));

        mockMvc.perform(get("/products"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("id=\"productForm\"")))
                .andExpect(content().string(containsString("id=\"productCategoryPicker\"")))
                .andExpect(content().string(containsString("/js/category-picker.js")))
                .andExpect(content().string(containsString("id=\"productUnitSelect\"")))
                .andExpect(content().string(containsString("id=\"productsTableBody\"")))
                .andExpect(content().string(containsString("/js/products.js")));

        mockMvc.perform(get("/vendors"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("id=\"vendorForm\"")))
                .andExpect(content().string(containsString("id=\"vendorsTableBody\"")))
                .andExpect(content().string(containsString("/js/vendors.js")));

        mockMvc.perform(get("/workspace"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/dashboard"));
    }

    @Test
    void languageSelectionLocalizesLoginAndBranding() throws Exception {
        mockMvc.perform(get("/login").param("lang", "pt"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Minha Carteira")))
                .andExpect(content().string(containsString("MC")))
                .andExpect(content().string(containsString("Criar conta")));

        mockMvc.perform(get("/invoice-products").param("lang", "pt"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Produtos da fatura")))
                .andExpect(content().string(containsString("Adicionar produto")))
                .andExpect(content().string(containsString("Guardar produtos da fatura")));

        mockMvc.perform(get("/categories").param("lang", "pt"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Unidades")))
                .andExpect(content().string(containsString("Criar unidade")));

        mockMvc.perform(get("/products").param("lang", "pt"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Produtos")))
                .andExpect(content().string(containsString("Criar produto")));

        mockMvc.perform(get("/login").param("lang", "en"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("My Wallet")))
                .andExpect(content().string(containsString("MW")))
                .andExpect(content().string(containsString("Create account")));
    }

    @Test
    void languageSelectionLocalizesSidebarMarks() throws Exception {
        mockMvc.perform(get("/dashboard").param("lang", "pt"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("<span class=\"nav-icon\">P</span>")))
                .andExpect(content().string(containsString("<span class=\"nav-icon\">D</span>")))
                .andExpect(content().string(containsString("<span class=\"nav-icon\">R</span>")))
                .andExpect(content().string(containsString("<span class=\"nav-icon\">C</span>")))
                .andExpect(content().string(containsString("<span class=\"nav-icon\">S</span>")));

        mockMvc.perform(get("/dashboard").param("lang", "en"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("<span class=\"nav-icon\">D</span>")))
                .andExpect(content().string(containsString("<span class=\"nav-icon\">E</span>")))
                .andExpect(content().string(containsString("<span class=\"nav-icon\">I</span>")))
                .andExpect(content().string(containsString("<span class=\"nav-icon\">C</span>")))
                .andExpect(content().string(containsString("<span class=\"nav-icon\">L</span>")));
    }

    @Test
    void authenticatedUserManagesOnlyTheirOwnCategories() throws Exception {
        categoryRepository.save(category("Groceries", CategoryType.EXPENSE, currentUser));
        categoryRepository.save(category("Fuel", CategoryType.EXPENSE, otherUser));
        categoryRepository.save(category("Salary", CategoryType.INCOME, currentUser));

        mockMvc.perform(get("/api/categories")
                        .param("type", "EXPENSE")
                        .header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].name").value("Groceries"))
                .andExpect(jsonPath("$[0].type").value("EXPENSE"));
    }

    @Test
    void validCategoryCreationReturnsCreatedAndAssignsAuthenticatedUser() throws Exception {
        mockMvc.perform(post("/api/categories")
                        .header("Authorization", bearer(currentUserToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Subscriptions",
                                  "type": "EXPENSE"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").exists())
                .andExpect(jsonPath("$.name").value("Subscriptions"))
                .andExpect(jsonPath("$.type").value("EXPENSE"));

        assertThat(categoryRepository.findAll())
                .singleElement()
                .satisfies(category -> {
                    assertThat(category.getUser().getId()).isEqualTo(currentUser.getId());
                    assertThat(category.getName()).isEqualTo("Subscriptions");
                    assertThat(category.getType()).isEqualTo(CategoryType.EXPENSE);
                });
    }

    @Test
    void validSubcategoryCreationReturnsParentMetadata() throws Exception {
        FinanceCategory parentCategory = categoryRepository.save(category("Groceries", CategoryType.EXPENSE, currentUser));

        mockMvc.perform(post("/api/categories")
                        .header("Authorization", bearer(currentUserToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Fruit",
                                  "type": "EXPENSE",
                                  "parentCategoryId": %d
                                }
                                """.formatted(parentCategory.getId())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Fruit"))
                .andExpect(jsonPath("$.type").value("EXPENSE"))
                .andExpect(jsonPath("$.parentCategoryId").value(parentCategory.getId()))
                .andExpect(jsonPath("$.parentCategoryName").value("Groceries"))
                .andExpect(jsonPath("$.categoryPath").value("Groceries / Fruit"));
    }

    @Test
    void duplicateCategoryForSameUserAndTypeReturnsConflict() throws Exception {
        categoryRepository.save(category("Groceries", CategoryType.EXPENSE, currentUser));

        mockMvc.perform(post("/api/categories")
                        .header("Authorization", bearer(currentUserToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "groceries",
                                  "type": "EXPENSE"
                                }
                                """))
                .andExpect(status().isConflict());
    }

    @Test
    void duplicateSubcategoryUnderSameParentReturnsConflict() throws Exception {
        FinanceCategory parentCategory = categoryRepository.save(category("Groceries", CategoryType.EXPENSE, currentUser));
        categoryRepository.save(category("Fruit", CategoryType.EXPENSE, currentUser, parentCategory));

        mockMvc.perform(post("/api/categories")
                        .header("Authorization", bearer(currentUserToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "fruit",
                                  "type": "EXPENSE",
                                  "parentCategoryId": %d
                                }
                                """.formatted(parentCategory.getId())))
                .andExpect(status().isConflict());
    }

    @Test
    void renamingACategoryShowsTheNewNameOnItsRecordsOnly() throws Exception {
        FinanceCategory category = categoryRepository.save(category("Old name", CategoryType.EXPENSE, currentUser));
        expenseRepository.save(expense("Old name", "12.50", LocalDate.of(2026, 7, 10), currentUser));
        expenseRepository.save(expense("Old name", "22.50", LocalDate.of(2026, 7, 10), otherUser));

        mockMvc.perform(put("/api/categories/{categoryId}", category.getId())
                        .header("Authorization", bearer(currentUserToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "New name",
                                  "type": "EXPENSE"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("New name"));

        mockMvc.perform(get("/api/expenses").header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].category").value("New name"));
        mockMvc.perform(get("/api/expenses").header("Authorization", bearer(jwtService.generateToken(otherUser.getEmail()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].category").value("Old name"));
    }

    // ---- #52: transactions reference their category by id only (INV-LED-7, INV-LED-11)

    @Test
    void anExpenseWithoutACategoryIdIsRefusedAndCreatesNoCategory() throws Exception {
        mockMvc.perform(post("/api/expenses")
                        .header("Authorization", bearer(currentUserToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\": 4.50, \"date\": \"2026-07-23\", \"category\": \"Brand new\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Choose a category"));

        assertThat(categoryRepository.findAll()).isEmpty();
    }

    @Test
    void anIncomeWithoutACategoryIdIsRefused() throws Exception {
        mockMvc.perform(post("/api/profits")
                        .header("Authorization", bearer(currentUserToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\": 100.00, \"date\": \"2026-07-23\", \"category\": \"Salary\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Choose a category"));
    }

    @Test
    void anExpenseUpdateWithoutACategoryIdIsRefused() throws Exception {
        Expense expense = expenseRepository.save(expense("Groceries", "45.90", LocalDate.of(2026, 7, 23), currentUser));

        mockMvc.perform(put("/api/expenses/{expenseId}", expense.getId())
                        .header("Authorization", bearer(currentUserToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\": 45.90, \"date\": \"2026-07-23\", \"category\": \"Groceries\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Choose a category"));
    }

    @Test
    void renamingASubcategoryLeavesASubcategoryOfTheSameNameElsewhereAlone() throws Exception {
        FinanceCategory food = categoryRepository.save(category("Alimentação", CategoryType.EXPENSE, currentUser));
        FinanceCategory transport = categoryRepository.save(category("Transportes", CategoryType.EXPENSE, currentUser));
        FinanceCategory foodOther = categoryRepository.save(category("Outros", CategoryType.EXPENSE, currentUser, food));
        FinanceCategory transportOther = categoryRepository.save(category("Outros", CategoryType.EXPENSE, currentUser, transport));
        expenseRepository.save(Expense.builder().amount(new BigDecimal("3.00")).date(LocalDate.of(2026, 7, 23))
                .financeCategory(transportOther).user(currentUser).person(currentUser).createdBy(currentUser).build());

        mockMvc.perform(put("/api/categories/{categoryId}", foodOther.getId())
                        .header("Authorization", bearer(currentUserToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"Diversos\", \"type\": \"EXPENSE\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/expenses").header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].categoryPath").value("Transportes / Outros"));
    }

    @Test
    void aCategoryCanBeDeletedWhileAnotherCategoryWithItsNameIsUsed() throws Exception {
        FinanceCategory food = categoryRepository.save(category("Alimentação", CategoryType.EXPENSE, currentUser));
        FinanceCategory transport = categoryRepository.save(category("Transportes", CategoryType.EXPENSE, currentUser));
        FinanceCategory foodOther = categoryRepository.save(category("Outros", CategoryType.EXPENSE, currentUser, food));
        FinanceCategory transportOther = categoryRepository.save(category("Outros", CategoryType.EXPENSE, currentUser, transport));
        expenseRepository.save(Expense.builder().amount(new BigDecimal("3.00")).date(LocalDate.of(2026, 7, 23))
                .financeCategory(transportOther).user(currentUser).person(currentUser).createdBy(currentUser).build());

        mockMvc.perform(delete("/api/categories/{categoryId}", foodOther.getId())
                        .header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isNoContent());
    }

    @Test
    void categoryDeleteIsRejectedWhenRecordsStillUseIt() throws Exception {
        FinanceCategory category = categoryRepository.save(category("Groceries", CategoryType.EXPENSE, currentUser));
        expenseRepository.save(expense("Groceries", "45.90", LocalDate.of(2026, 7, 23), currentUser));

        mockMvc.perform(delete("/api/categories/{categoryId}", category.getId())
                        .header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isConflict());

        assertThat(categoryRepository.findById(category.getId())).isPresent();
    }

    @Test
    void categoryDeleteIsRejectedWhenCategoryHasSubcategories() throws Exception {
        FinanceCategory parentCategory = categoryRepository.save(category("Groceries", CategoryType.EXPENSE, currentUser));
        categoryRepository.save(category("Fruit", CategoryType.EXPENSE, currentUser, parentCategory));

        mockMvc.perform(delete("/api/categories/{categoryId}", parentCategory.getId())
                        .header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isConflict());

        assertThat(categoryRepository.findById(parentCategory.getId())).isPresent();
    }

    @Test
    void unusedCategoryCanBeDeleted() throws Exception {
        FinanceCategory category = categoryRepository.save(category("Unused", CategoryType.INCOME, currentUser));

        mockMvc.perform(delete("/api/categories/{categoryId}", category.getId())
                        .header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isNoContent());

        assertThat(categoryRepository.findById(category.getId())).isEmpty();
    }

    @Test
    void unauthenticatedCategoryAccessIsRejected() throws Exception {
        mockMvc.perform(get("/api/categories"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/categories")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Groceries",
                                  "type": "EXPENSE"
                                }
                                """))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void amountWithMoreThanTwoDecimalsIsRejectedInsteadOfRounded() throws Exception {
        mockMvc.perform(post("/api/expenses")
                        .header("Authorization", bearer(currentUserToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "amount": 10.005,
                                  "date": "2026-07-23",
                                  "category": "Groceries",
                                  "description": "Three decimals"
                                }
                                """))
                .andExpect(status().isBadRequest());

        assertThat(expenseRepository.findAll()).isEmpty();
    }

    @Test
    void authenticatedUserManagesOnlyTheirOwnUnits() throws Exception {
        unitRepository.save(unit("l", currentUser));
        unitRepository.save(unit("box", otherUser));

        mockMvc.perform(get("/api/units").header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].name").value("l"));
    }

    @Test
    void unitListingNeverCreatesUnits() throws Exception {
        mockMvc.perform(get("/api/units").header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));

        assertThat(unitRepository.findAllByUserIdOrderByNameAsc(currentUser.getId())).isEmpty();
    }

    @Test
    void deletedDefaultUnitStaysDeleted() throws Exception {
        unitRepository.save(unit("un.", currentUser));
        FinanceUnit kilograms = unitRepository.save(unit("kg", currentUser));
        unitRepository.save(unit("g", currentUser));

        mockMvc.perform(delete("/api/units/{unitId}", kilograms.getId())
                        .header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/units").header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].name").value(org.hamcrest.Matchers.containsInAnyOrder("g", "un.")));
    }

    @Test
    void validUnitCreationUpdateAndDeleteUseAuthenticatedUser() throws Exception {
        String response = mockMvc.perform(post("/api/units")
                        .header("Authorization", bearer(currentUserToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "box"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").exists())
                .andExpect(jsonPath("$.name").value("box"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        long unitId = objectMapper.readTree(response).get("id").asLong();

        assertThat(unitRepository.findAll())
                .singleElement()
                .satisfies(unit -> {
                    assertThat(unit.getUser().getId()).isEqualTo(currentUser.getId());
                    assertThat(unit.getName()).isEqualTo("box");
                });

        mockMvc.perform(put("/api/units/{unitId}", unitId)
                        .header("Authorization", bearer(currentUserToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "kg"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("kg"));

        mockMvc.perform(delete("/api/units/{unitId}", unitId)
                        .header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isNoContent());

        assertThat(unitRepository.findById(unitId)).isEmpty();
    }

    @Test
    void duplicateUnitForSameUserReturnsConflict() throws Exception {
        unitRepository.save(unit("un", currentUser));

        mockMvc.perform(post("/api/units")
                        .header("Authorization", bearer(currentUserToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "UN"
                                }
                                """))
                .andExpect(status().isConflict());
    }

    @Test
    void unauthenticatedUnitAccessIsRejected() throws Exception {
        mockMvc.perform(get("/api/units"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/units")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "un"
                                }
                                """))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void userWithNoExpensesReceivesEmptyList() throws Exception {
        expenseRepository.save(expense("Fuel", "20.00", LocalDate.of(2026, 7, 24), otherUser));

        mockMvc.perform(get("/api/expenses").header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void validExpenseCreationReturnsCreatedAndAssignsAuthenticatedUser() throws Exception {
        mockMvc.perform(post("/api/expenses")
                        .header("Authorization", bearer(currentUserToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "amount": 45.90,
                                  "date": "2026-07-23",
                                  "categoryId": %d,
                                  "description": "TV"
                                }
                                """.formatted(categoryId("Groceries", CategoryType.EXPENSE))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").exists())
                .andExpect(jsonPath("$.amount").value(45.90))
                .andExpect(jsonPath("$.date").value("2026-07-23"))
                .andExpect(jsonPath("$.category").value("Groceries"))
                .andExpect(jsonPath("$.description").value("TV"));

        Expense savedExpense = expenseRepository.findAll().getFirst();
        assertThat(savedExpense.getUser().getId()).isEqualTo(currentUser.getId());
        assertThat(savedExpense.getDescription()).isEqualTo("TV");
    }

    // ---- #100: ask before saving an expense like one already recorded (INV-LED-22)

    @Test
    void anExpenseLikeOneAlreadyRecordedIsAConflictWithACode() throws Exception {
        postGroceries("2026-07-23", null).andExpect(status().isCreated());

        postGroceries("2026-07-23", null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("POSSIBLE_DUPLICATE_EXPENSE"))
                .andExpect(jsonPath("$.message").value("A similar expense is already recorded: same person, date and amount"));

        assertThat(expenseRepository.findAll()).hasSize(1);
    }

    @Test
    void anExpenseLikeOneAlreadyRecordedIsSavedWhenAllowed() throws Exception {
        postGroceries("2026-07-23", null).andExpect(status().isCreated());

        postGroceries("2026-07-23", true).andExpect(status().isCreated());

        assertThat(expenseRepository.findAll()).hasSize(2);
    }

    @Test
    void theSameAmountOnAnotherDayIsNotAPossibleDuplicate() throws Exception {
        postGroceries("2026-07-23", null).andExpect(status().isCreated());

        postGroceries("2026-07-24", null).andExpect(status().isCreated());
    }

    @Test
    void anotherUsersExpenseIsNotAPossibleDuplicate() throws Exception {
        expenseRepository.save(expense("Groceries", "45.90", LocalDate.of(2026, 7, 23), otherUser));

        postGroceries("2026-07-23", null).andExpect(status().isCreated());
    }

    @Test
    void otherConflictsCarryNoCode() throws Exception {
        categoryRepository.save(category("Groceries", CategoryType.EXPENSE, currentUser));

        mockMvc.perform(post("/api/categories")
                        .header("Authorization", bearer(currentUserToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "Groceries", "type": "EXPENSE"}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").doesNotExist());
    }

    // ---- #101: a retried create returns the record it created (INV-LED-23)

    private static final String REQUEST_ID = "3f1c2a9e-8b7d-4c6e-9a5f-0e1d2c3b4a59";

    @Test
    void aRetriedExpenseCreateReturnsTheExpenseItCreated() throws Exception {
        String first = postWithRequestId("/api/expenses", currentUserToken, REQUEST_ID)
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        Object expenseId = com.jayway.jsonpath.JsonPath.read(first, "$.id");

        postWithRequestId("/api/expenses", currentUserToken, REQUEST_ID.toUpperCase(java.util.Locale.ROOT))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(expenseId));

        assertThat(expenseRepository.findAll()).hasSize(1);
    }

    @Test
    void aRetriedIncomeCreateReturnsTheIncomeItCreated() throws Exception {
        String first = postWithRequestId("/api/profits", currentUserToken, REQUEST_ID)
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        Object profitId = com.jayway.jsonpath.JsonPath.read(first, "$.id");

        postWithRequestId("/api/profits", currentUserToken, REQUEST_ID)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(profitId));

        assertThat(profitRepository.findAll()).hasSize(1);
    }

    @Test
    void theSameClientRequestIdInAnotherAccountCreatesItsOwnExpense() throws Exception {
        postWithRequestId("/api/expenses", currentUserToken, REQUEST_ID).andExpect(status().isCreated());

        postWithRequestId("/api/expenses", jwtService.generateToken(otherUser.getEmail()), REQUEST_ID)
                .andExpect(status().isCreated());

        assertThat(expenseRepository.findAll()).hasSize(2);
    }

    @Test
    void aClientRequestIdThatIsNotAUuidIsRejected() throws Exception {
        postWithRequestId("/api/expenses", currentUserToken, "retry-1")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("clientRequestId")));
        postWithRequestId("/api/profits", currentUserToken, "retry-1")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("clientRequestId")));
    }

    private org.springframework.test.web.servlet.ResultActions postWithRequestId(String path, String token,
                                                                                  String clientRequestId) throws Exception {
        boolean income = path.equals("/api/profits");
        User user = token.equals(currentUserToken) ? currentUser : otherUser;
        long categoryId = rootCategory(income ? "Salary" : "Groceries",
                income ? CategoryType.INCOME : CategoryType.EXPENSE, user).getId();
        return mockMvc.perform(post(path)
                .header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"amount\": 45.90, \"date\": \"2026-07-23\", \"categoryId\": " + categoryId
                        + ", \"clientRequestId\": \"" + clientRequestId + "\"}"));
    }

    private org.springframework.test.web.servlet.ResultActions postGroceries(String date, Boolean allowDuplicate)
            throws Exception {
        String allow = allowDuplicate == null ? "" : ", \"allowDuplicate\": " + allowDuplicate;
        return mockMvc.perform(post("/api/expenses")
                .header("Authorization", bearer(currentUserToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"amount\": 45.90, \"date\": \"" + date + "\", \"categoryId\": "
                        + categoryId("Groceries", CategoryType.EXPENSE) + allow + "}"));
    }

    @Test
    void reviewedInvoiceMetadataSurvivesExpenseCreateAndReload() throws Exception {
        String reviewMetadata = objectMapper.writeValueAsString(Map.of(
                "version", 3,
                "documentReviewState", "CONFIRMED",
                "lineItemsReviewState", "CONFIRMED",
                "reviewedInvoice", Map.of(
                        "merchant", "Continente",
                        "date", "2026-09-06",
                        "totals", Map.of(
                                "invoiceTotal", "86.42",
                                "reviewedItemsTotal", "6.27",
                                "difference", "80.15"
                        ),
                        "reviewedLineItems", List.of(
                                mapWithNulls(
                                        "id", "review-item-1",
                                        "description", "Leite Mimosa",
                                        "quantity", "2",
                                        "unitPrice", "1.89",
                                        "finalAmount", "3.78",
                                        "source", "MANUALLY_ENTERED",
                                        "extractedLineItemId", null,
                                        "confidence", null
                                ),
                                mapWithNulls(
                                        "id", "review-item-2",
                                        "description", "Arroz",
                                        "quantity", "1",
                                        "unitPrice", "2.49",
                                        "finalAmount", "2.49",
                                        "source", "MANUALLY_ENTERED",
                                        "extractedLineItemId", null,
                                        "confidence", null
                                )
                        )
                ),
                "extractionRun", Map.of(
                        "immutable", true,
                        "extractedLineItems", List.of()
                )
        ));
        String request = objectMapper.writeValueAsString(Map.of(
                "amount", "86.42",
                "date", "2026-09-06",
                "categoryId", categoryId("Groceries", CategoryType.EXPENSE),
                "description", "Continente",
                "invoiceReviewMetadata", reviewMetadata
        ));

        String response = mockMvc.perform(post("/api/expenses")
                        .header("Authorization", bearer(currentUserToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.invoiceReviewMetadata").value(containsString("\"reviewedLineItems\"")))
                .andExpect(jsonPath("$.invoiceReviewMetadata").value(containsString("\"MANUALLY_ENTERED\"")))
                .andReturn()
                .getResponse()
                .getContentAsString();

        long expenseId = objectMapper.readTree(response).get("id").asLong();

        mockMvc.perform(get("/api/expenses/{expenseId}", expenseId).header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.invoiceReviewMetadata").value(containsString("\"extractedLineItems\":[]")))
                .andExpect(jsonPath("$.invoiceReviewMetadata").value(containsString("\"extractedLineItemId\":null")))
                .andExpect(jsonPath("$.invoiceReviewMetadata").value(containsString("\"confidence\":null")));
    }

    @Test
    void reviewedInvoiceExpenseCanStoreAndRetrieveOriginalInvoiceAttachment() throws Exception {
        String reviewMetadata = objectMapper.writeValueAsString(Map.of(
                "version", 3,
                "documentReviewState", "CONFIRMED",
                "lineItemsReviewState", "CONFIRMED",
                "reviewedInvoice", Map.of(
                        "reviewedLineItems", List.of(mapWithNulls(
                                "id", "review-item-1",
                                "description", "Leite Mimosa",
                                "source", "MANUALLY_ENTERED",
                                "extractedLineItemId", null,
                                "confidence", null
                        ))
                ),
                "extractionRun", Map.of(
                        "immutable", true,
                        "extractedLineItems", List.of()
                )
        ));
        String request = objectMapper.writeValueAsString(Map.of(
                "amount", "3.78",
                "date", "2026-09-06",
                "categoryId", categoryId("Groceries", CategoryType.EXPENSE),
                "description", "Continente",
                "invoiceReviewMetadata", reviewMetadata
        ));
        String response = mockMvc.perform(post("/api/expenses")
                        .header("Authorization", bearer(currentUserToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        long expenseId = objectMapper.readTree(response).get("id").asLong();

        MockMultipartFile file = new MockMultipartFile(
                "file",
                "receipt.png",
                "image/png",
                PNG_RECEIPT
        );

        mockMvc.perform(multipart("/api/expenses/{expenseId}/invoice-attachment", expenseId)
                        .file(file)
                        .header("Authorization", bearer(currentUserToken))
                        .contentType(MediaType.MULTIPART_FORM_DATA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hasInvoiceAttachment").value(true))
                .andExpect(jsonPath("$.invoiceAttachmentFilename").value("receipt.png"))
                .andExpect(jsonPath("$.invoiceAttachmentContentType").value("image/png"));

        mockMvc.perform(get("/api/expenses/{expenseId}", expenseId).header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hasInvoiceAttachment").value(true));

        mockMvc.perform(get("/api/expenses/{expenseId}/invoice-attachment", expenseId)
                        .header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isOk())
                .andExpect(content().bytes(PNG_RECEIPT));
    }

    @Test
    void anAttachmentOfSeveralKilobytesIsStored() throws Exception {
        long expenseId = expenseRepository.save(expense("Groceries", "45.90", LocalDate.of(2026, 7, 23), currentUser)).getId();
        MockMultipartFile receipt = new MockMultipartFile("file", "receipt.png", "image/png",
                Arrays.copyOf(PNG_RECEIPT, 64 * 1024));

        mockMvc.perform(multipart("/api/expenses/{expenseId}/invoice-attachment", expenseId)
                        .file(receipt)
                        .header("Authorization", bearer(currentUserToken))
                        .contentType(MediaType.MULTIPART_FORM_DATA))
                .andExpect(status().isOk());
    }

    @Test
    void attachmentIsStoredAndServedWithTheTypeDetectedFromItsContent() throws Exception {
        long expenseId = expenseRepository.save(expense("Groceries", "45.90", LocalDate.of(2026, 7, 23), currentUser)).getId();
        MockMultipartFile pdfCalledAnImage = new MockMultipartFile("file", "receipt.png", "image/png",
                "%PDF-1.4 receipt".getBytes());

        mockMvc.perform(multipart("/api/expenses/{expenseId}/invoice-attachment", expenseId)
                        .file(pdfCalledAnImage)
                        .header("Authorization", bearer(currentUserToken))
                        .contentType(MediaType.MULTIPART_FORM_DATA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.invoiceAttachmentContentType").value("application/pdf"));

        mockMvc.perform(get("/api/expenses/{expenseId}/invoice-attachment", expenseId)
                        .header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isOk())
                .andExpect(content().contentType("application/pdf"));
    }

    @Test
    void reviewRecordThatIsNotAJsonObjectIsRejected() throws Exception {
        mockMvc.perform(post("/api/expenses")
                        .header("Authorization", bearer(currentUserToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "amount": 12.30,
                                  "date": "2026-07-23",
                                  "categoryId": %d,
                                  "invoiceReviewMetadata": "<script>not a review</script>"
                                }
                                """.formatted(categoryId("Groceries", CategoryType.EXPENSE))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invoice review record must be a JSON object"));

        assertThat(expenseRepository.findAll()).isEmpty();
    }

    @Test
    void reviewedInvoiceMetadataAllowsSaveWithoutProducts() throws Exception {
        String reviewMetadata = objectMapper.writeValueAsString(Map.of(
                "version", 3,
                "documentReviewState", "CONFIRMED",
                "lineItemsReviewState", "UNREVIEWED",
                "reviewedInvoice", Map.of(
                        "merchant", "Continente",
                        "date", "2026-09-06",
                        "reviewedLineItems", List.of()
                ),
                "extractionRun", Map.of(
                        "immutable", true,
                        "extractedLineItems", List.of()
                )
        ));
        String request = objectMapper.writeValueAsString(Map.of(
                "amount", "86.42",
                "date", "2026-09-06",
                "categoryId", categoryId("Groceries", CategoryType.EXPENSE),
                "description", "Continente",
                "invoiceReviewMetadata", reviewMetadata
        ));

        mockMvc.perform(post("/api/expenses")
                        .header("Authorization", bearer(currentUserToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.invoiceReviewMetadata").value(containsString("\"lineItemsReviewState\":\"UNREVIEWED\"")))
                .andExpect(jsonPath("$.invoiceReviewMetadata").value(containsString("\"reviewedLineItems\":[]")));
    }

    @Test
    void expenseCreationCanUseOwnedSubcategory() throws Exception {
        FinanceCategory parentCategory = categoryRepository.save(category("Groceries", CategoryType.EXPENSE, currentUser));
        FinanceCategory subcategory = categoryRepository.save(category("Fruit", CategoryType.EXPENSE, currentUser, parentCategory));

        mockMvc.perform(post("/api/expenses")
                        .header("Authorization", bearer(currentUserToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "amount": 12.50,
                                  "date": "2026-07-23",
                                  "category": "Fruit",
                                  "categoryId": %d
                                }
                                """.formatted(subcategory.getId())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.category").value("Fruit"))
                .andExpect(jsonPath("$.categoryId").value(subcategory.getId()))
                .andExpect(jsonPath("$.parentCategoryId").value(parentCategory.getId()))
                .andExpect(jsonPath("$.parentCategory").value("Groceries"))
                .andExpect(jsonPath("$.categoryPath").value("Groceries / Fruit"));

        Expense savedExpense = expenseRepository.findAllByUserIdOrderByDateDescIdDesc(currentUser.getId()).getFirst();
        assertThat(savedExpense.getFinanceCategory().getId()).isEqualTo(subcategory.getId());
    }

    @Test
    void userCanUpdateOwnedExpense() throws Exception {
        FinanceCategory category = categoryRepository.save(category("Transport", CategoryType.EXPENSE, currentUser));
        Expense expense = expenseRepository.save(expense("Groceries", "45.90", LocalDate.of(2026, 7, 23), currentUser));

        mockMvc.perform(put("/api/expenses/{expenseId}", expense.getId())
                        .header("Authorization", bearer(currentUserToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "amount": 12.30,
                                  "date": "2026-07-24",
                                  "category": "Transport",
                                  "description": "Train",
                                  "categoryId": %d
                                }
                                """.formatted(category.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(expense.getId()))
                .andExpect(jsonPath("$.amount").value(12.30))
                .andExpect(jsonPath("$.date").value("2026-07-24"))
                .andExpect(jsonPath("$.category").value("Transport"))
                .andExpect(jsonPath("$.description").value("Train"))
                .andExpect(jsonPath("$.categoryId").value(category.getId()));

        Expense updatedExpense = expenseRepository.findByIdAndUserId(expense.getId(), currentUser.getId()).orElseThrow();
        assertThat(updatedExpense.getAmount()).isEqualByComparingTo("12.30");
        assertThat(updatedExpense.getDate()).isEqualTo(LocalDate.of(2026, 7, 24));
        assertThat(updatedExpense.getDescription()).isEqualTo("Train");
        assertThat(updatedExpense.getFinanceCategory().getId()).isEqualTo(category.getId());
    }

    @Test
    void updatingAnotherUsersExpenseReturnsNotFoundAndDoesNotModifyIt() throws Exception {
        Expense expense = expenseRepository.save(expense("Fuel", "20.00", LocalDate.of(2026, 7, 24), otherUser));

        mockMvc.perform(put("/api/expenses/{expenseId}", expense.getId())
                        .header("Authorization", bearer(currentUserToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "amount": 12.30,
                                  "date": "2026-07-25",
                                  "category": "Transport"
                                }
                                """))
                .andExpect(status().isNotFound());

        assertThat(expenseRepository.findByIdAndUserId(expense.getId(), otherUser.getId()))
                .hasValueSatisfying(savedExpense -> {
                    assertThat(savedExpense.getAmount()).isEqualByComparingTo("20.00");
                    assertThat(savedExpense.getDate()).isEqualTo(LocalDate.of(2026, 7, 24));
                    assertThat(savedExpense.getFinanceCategory().getId())
                            .isEqualTo(rootCategory("Fuel", CategoryType.EXPENSE, otherUser).getId());
                });
    }

    @Test
    void updateExpenseRequestCannotSelectAnotherOwner() throws Exception {
        Expense expense = expenseRepository.save(expense("Groceries", "45.90", LocalDate.of(2026, 7, 23), currentUser));

        mockMvc.perform(put("/api/expenses/{expenseId}", expense.getId())
                        .header("Authorization", bearer(currentUserToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "amount": 15.00,
                                  "date": "2026-07-23",
                                  "category": "Lunch",
                                  "userId": %d,
                                  "ownerId": %d,
                                  "email": "other@example.com"
                                }
                                """.formatted(otherUser.getId(), otherUser.getId())))
                .andExpect(status().isBadRequest());

        assertThat(expenseRepository.findByIdAndUserId(expense.getId(), currentUser.getId()))
                .hasValueSatisfying(savedExpense -> assertThat(savedExpense.getFinanceCategory().getId())
                        .isEqualTo(categoryId("Groceries", CategoryType.EXPENSE)));
    }

    @Test
    void userCanDeleteOwnedExpense() throws Exception {
        Expense expense = expenseRepository.save(expense("Groceries", "45.90", LocalDate.of(2026, 7, 23), currentUser));

        mockMvc.perform(delete("/api/expenses/{expenseId}", expense.getId())
                        .header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isNoContent());

        assertThat(expenseRepository.findById(expense.getId())).isEmpty();
    }

    @Test
    void deletingAnotherUsersExpenseReturnsNotFoundAndDoesNotDeleteIt() throws Exception {
        Expense expense = expenseRepository.save(expense("Fuel", "20.00", LocalDate.of(2026, 7, 24), otherUser));

        mockMvc.perform(delete("/api/expenses/{expenseId}", expense.getId())
                        .header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isNotFound());

        assertThat(expenseRepository.findById(expense.getId())).isPresent();
    }

    @Test
    void expenseRequestCannotSelectAnotherOwner() throws Exception {
        mockMvc.perform(post("/api/expenses")
                        .header("Authorization", bearer(currentUserToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "amount": 15.00,
                                  "date": "2026-07-23",
                                  "category": "Lunch",
                                  "userId": %d,
                                  "ownerId": %d,
                                  "email": "other@example.com"
                                }
                                """.formatted(otherUser.getId(), otherUser.getId())))
                .andExpect(status().isBadRequest());

        assertThat(expenseRepository.findAll()).isEmpty();
    }

    @Test
    void expenseRequestCannotSelectAnotherOwnerWithSnakeCaseFields() throws Exception {
        mockMvc.perform(post("/api/expenses")
                        .header("Authorization", bearer(currentUserToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "amount": 15.00,
                                  "date": "2026-07-23",
                                  "category": "Lunch",
                                  "user_id": %d,
                                  "owner_id": %d
                                }
                                """.formatted(otherUser.getId(), otherUser.getId())))
                .andExpect(status().isBadRequest());

        assertThat(expenseRepository.findAll()).isEmpty();
    }

    @Test
    void invalidExpenseAmountsAreRejected() throws Exception {
        assertInvalidExpense("""
                {
                  "amount": 0,
                  "date": "2026-07-23",
                  "category": "Groceries"
                }
                """);
        assertInvalidExpense("""
                {
                  "amount": -1,
                  "date": "2026-07-23",
                  "category": "Groceries"
                }
                """);
        assertInvalidExpense("""
                {
                  "date": "2026-07-23",
                  "category": "Groceries"
                }
                """);
    }

    @Test
    void invalidExpenseDateAndCategoryAreRejected() throws Exception {
        assertInvalidExpense("""
                {
                  "amount": 45.90,
                  "category": "Groceries"
                }
                """);
        assertInvalidExpense("""
                {
                  "amount": 45.90,
                  "date": "2026-07-23",
                  "category": "   "
                }
                """);
    }

    @Test
    void userCanRetrieveOwnedExpense() throws Exception {
        Expense expense = expenseRepository.save(expense("Groceries", "45.90", LocalDate.of(2026, 7, 23), currentUser));

        mockMvc.perform(get("/api/expenses/{expenseId}", expense.getId()).header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(expense.getId()))
                .andExpect(jsonPath("$.amount").value(45.90))
                .andExpect(jsonPath("$.date").value("2026-07-23"))
                .andExpect(jsonPath("$.category").value("Groceries"));
    }

    @Test
    void nonexistentExpenseReturnsNotFound() throws Exception {
        mockMvc.perform(get("/api/expenses/{expenseId}", 999999L).header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isNotFound());
    }

    @Test
    void anotherUsersExpenseReturnsNotFound() throws Exception {
        Expense expense = expenseRepository.save(expense("Fuel", "20.00", LocalDate.of(2026, 7, 24), otherUser));

        mockMvc.perform(get("/api/expenses/{expenseId}", expense.getId()).header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isNotFound());
    }

    @Test
    void unauthenticatedExpenseAccessIsRejected() throws Exception {
        mockMvc.perform(get("/api/expenses"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/expenses/{expenseId}", 1L))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/expenses")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "amount": 45.90,
                                  "date": "2026-07-23",
                                  "category": "Groceries"
                                }
                                """))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(put("/api/expenses/{expenseId}", 1L)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "amount": 45.90,
                                  "date": "2026-07-23",
                                  "category": "Groceries"
                                }
                                """))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(delete("/api/expenses/{expenseId}", 1L))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void authenticatedUserRetrievesOnlyTheirOwnProfits() throws Exception {
        profitRepository.save(profit("Salary", "2500.00", LocalDate.of(2026, 7, 1), currentUser));
        profitRepository.save(profit("Bonus", "100.00", LocalDate.of(2026, 7, 2), otherUser));

        mockMvc.perform(get("/api/profits").header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].category").value("Salary"));
    }

    @Test
    void userWithNoProfitsReceivesEmptyList() throws Exception {
        profitRepository.save(profit("Bonus", "100.00", LocalDate.of(2026, 7, 2), otherUser));

        mockMvc.perform(get("/api/profits").header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void validProfitCreationReturnsCreatedAndAssignsAuthenticatedUser() throws Exception {
        mockMvc.perform(post("/api/profits")
                        .header("Authorization", bearer(currentUserToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "amount": 2500.00,
                                  "date": "2026-07-01",
                                  "categoryId": %d,
                                  "description": "July salary"
                                }
                                """.formatted(categoryId("Salary", CategoryType.INCOME))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").exists())
                .andExpect(jsonPath("$.amount").value(2500.00))
                .andExpect(jsonPath("$.date").value("2026-07-01"))
                .andExpect(jsonPath("$.category").value("Salary"))
                .andExpect(jsonPath("$.description").value("July salary"));

        Profit savedProfit = profitRepository.findAll().getFirst();
        assertThat(savedProfit.getUser().getId()).isEqualTo(currentUser.getId());
        assertThat(savedProfit.getDescription()).isEqualTo("July salary");
    }

    @Test
    void profitCreationCanUseOwnedSubcategory() throws Exception {
        FinanceCategory parentCategory = categoryRepository.save(category("Refunds", CategoryType.INCOME, currentUser));
        FinanceCategory subcategory = categoryRepository.save(category("Shopping refund", CategoryType.INCOME, currentUser, parentCategory));

        mockMvc.perform(post("/api/profits")
                        .header("Authorization", bearer(currentUserToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "amount": 19.90,
                                  "date": "2026-07-01",
                                  "category": "Shopping refund",
                                  "categoryId": %d
                                }
                                """.formatted(subcategory.getId())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.category").value("Shopping refund"))
                .andExpect(jsonPath("$.categoryId").value(subcategory.getId()))
                .andExpect(jsonPath("$.parentCategoryId").value(parentCategory.getId()))
                .andExpect(jsonPath("$.parentCategory").value("Refunds"))
                .andExpect(jsonPath("$.categoryPath").value("Refunds / Shopping refund"));

        Profit savedProfit = profitRepository.findAllByUserIdOrderByDateDescIdDesc(currentUser.getId()).getFirst();
        assertThat(savedProfit.getFinanceCategory().getId()).isEqualTo(subcategory.getId());
    }

    @Test
    void userCanUpdateOwnedProfit() throws Exception {
        FinanceCategory category = categoryRepository.save(category("Bonus", CategoryType.INCOME, currentUser));
        Profit profit = profitRepository.save(profit("Salary", "2500.00", LocalDate.of(2026, 7, 1), currentUser));

        mockMvc.perform(put("/api/profits/{profitId}", profit.getId())
                        .header("Authorization", bearer(currentUserToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "amount": 300.00,
                                  "date": "2026-07-02",
                                  "category": "Bonus",
                                  "description": "Referral",
                                  "categoryId": %d
                                }
                                """.formatted(category.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(profit.getId()))
                .andExpect(jsonPath("$.amount").value(300.00))
                .andExpect(jsonPath("$.date").value("2026-07-02"))
                .andExpect(jsonPath("$.category").value("Bonus"))
                .andExpect(jsonPath("$.description").value("Referral"))
                .andExpect(jsonPath("$.categoryId").value(category.getId()));

        Profit updatedProfit = profitRepository.findByIdAndUserId(profit.getId(), currentUser.getId()).orElseThrow();
        assertThat(updatedProfit.getAmount()).isEqualByComparingTo("300.00");
        assertThat(updatedProfit.getDate()).isEqualTo(LocalDate.of(2026, 7, 2));
        assertThat(updatedProfit.getDescription()).isEqualTo("Referral");
        assertThat(updatedProfit.getFinanceCategory().getId()).isEqualTo(category.getId());
    }

    @Test
    void updatingAnotherUsersProfitReturnsNotFoundAndDoesNotModifyIt() throws Exception {
        Profit profit = profitRepository.save(profit("Bonus", "100.00", LocalDate.of(2026, 7, 2), otherUser));

        mockMvc.perform(put("/api/profits/{profitId}", profit.getId())
                        .header("Authorization", bearer(currentUserToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "amount": 300.00,
                                  "date": "2026-07-03",
                                  "category": "Salary"
                                }
                                """))
                .andExpect(status().isNotFound());

        assertThat(profitRepository.findByIdAndUserId(profit.getId(), otherUser.getId()))
                .hasValueSatisfying(savedProfit -> {
                    assertThat(savedProfit.getAmount()).isEqualByComparingTo("100.00");
                    assertThat(savedProfit.getDate()).isEqualTo(LocalDate.of(2026, 7, 2));
                    assertThat(savedProfit.getFinanceCategory().getId())
                            .isEqualTo(rootCategory("Bonus", CategoryType.INCOME, otherUser).getId());
                });
    }

    @Test
    void updateProfitRequestCannotSelectAnotherOwner() throws Exception {
        Profit profit = profitRepository.save(profit("Salary", "2500.00", LocalDate.of(2026, 7, 1), currentUser));

        mockMvc.perform(put("/api/profits/{profitId}", profit.getId())
                        .header("Authorization", bearer(currentUserToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "amount": 150.00,
                                  "date": "2026-07-01",
                                  "category": "Bonus",
                                  "userId": %d,
                                  "ownerId": %d,
                                  "email": "other@example.com"
                                }
                                """.formatted(otherUser.getId(), otherUser.getId())))
                .andExpect(status().isBadRequest());

        assertThat(profitRepository.findByIdAndUserId(profit.getId(), currentUser.getId()))
                .hasValueSatisfying(savedProfit -> assertThat(savedProfit.getFinanceCategory().getId())
                        .isEqualTo(categoryId("Salary", CategoryType.INCOME)));
    }

    @Test
    void userCanDeleteOwnedProfit() throws Exception {
        Profit profit = profitRepository.save(profit("Salary", "2500.00", LocalDate.of(2026, 7, 1), currentUser));

        mockMvc.perform(delete("/api/profits/{profitId}", profit.getId())
                        .header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isNoContent());

        assertThat(profitRepository.findById(profit.getId())).isEmpty();
    }

    @Test
    void deletingAnotherUsersProfitReturnsNotFoundAndDoesNotDeleteIt() throws Exception {
        Profit profit = profitRepository.save(profit("Bonus", "100.00", LocalDate.of(2026, 7, 2), otherUser));

        mockMvc.perform(delete("/api/profits/{profitId}", profit.getId())
                        .header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isNotFound());

        assertThat(profitRepository.findById(profit.getId())).isPresent();
    }

    @Test
    void profitRequestCannotSelectAnotherOwner() throws Exception {
        mockMvc.perform(post("/api/profits")
                        .header("Authorization", bearer(currentUserToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "amount": 150.00,
                                  "date": "2026-07-01",
                                  "category": "Bonus",
                                  "userId": %d,
                                  "ownerId": %d,
                                  "email": "other@example.com"
                                }
                                """.formatted(otherUser.getId(), otherUser.getId())))
                .andExpect(status().isBadRequest());

        assertThat(profitRepository.findAll()).isEmpty();
    }

    @Test
    void invalidProfitRequestsAreRejected() throws Exception {
        assertInvalidProfit("""
                {
                  "amount": 0,
                  "date": "2026-07-01",
                  "category": "Salary"
                }
                """);
        assertInvalidProfit("""
                {
                  "amount": -1,
                  "date": "2026-07-01",
                  "category": "Salary"
                }
                """);
        assertInvalidProfit("""
                {
                  "date": "2026-07-01",
                  "category": "Salary"
                }
                """);
        assertInvalidProfit("""
                {
                  "amount": 2500.00,
                  "category": "Salary"
                }
                """);
        assertInvalidProfit("""
                {
                  "amount": 2500.00,
                  "date": "2026-07-01",
                  "category": "   "
                }
                """);
    }

    @Test
    void userCanRetrieveOwnedProfit() throws Exception {
        Profit profit = profitRepository.save(profit("Salary", "2500.00", LocalDate.of(2026, 7, 1), currentUser));

        mockMvc.perform(get("/api/profits/{profitId}", profit.getId()).header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(profit.getId()))
                .andExpect(jsonPath("$.amount").value(2500.00))
                .andExpect(jsonPath("$.date").value("2026-07-01"))
                .andExpect(jsonPath("$.category").value("Salary"));
    }

    @Test
    void nonexistentProfitReturnsNotFound() throws Exception {
        mockMvc.perform(get("/api/profits/{profitId}", 999999L).header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isNotFound());
    }

    @Test
    void anotherUsersProfitReturnsNotFound() throws Exception {
        Profit profit = profitRepository.save(profit("Bonus", "100.00", LocalDate.of(2026, 7, 2), otherUser));

        mockMvc.perform(get("/api/profits/{profitId}", profit.getId()).header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isNotFound());
    }

    @Test
    void unauthenticatedProfitAccessIsRejected() throws Exception {
        mockMvc.perform(get("/api/profits"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/profits/{profitId}", 1L))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/profits")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "amount": 2500.00,
                                  "date": "2026-07-01",
                                  "category": "Salary"
                                }
                                """))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(put("/api/profits/{profitId}", 1L)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "amount": 2500.00,
                                  "date": "2026-07-01",
                                  "category": "Salary"
                                }
                                """))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(delete("/api/profits/{profitId}", 1L))
                .andExpect(status().isUnauthorized());
    }

    private void assertInvalidExpense(String requestBody) throws Exception {
        mockMvc.perform(post("/api/expenses")
                        .header("Authorization", bearer(currentUserToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody))
                .andExpect(status().isBadRequest());
    }

    private void assertInvalidProfit(String requestBody) throws Exception {
        mockMvc.perform(post("/api/profits")
                        .header("Authorization", bearer(currentUserToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody))
                .andExpect(status().isBadRequest());
    }

    private String bearer(String token) {
        return "Bearer " + token;
    }

    /** An expense of {@code user} in the root EXPENSE category named {@code category}, created if needed (#52). */
    private Expense expense(String category, String amount, LocalDate date, User user) {
        return Expense.builder()
                .amount(new BigDecimal(amount))
                .date(date)
                .financeCategory(rootCategory(category, CategoryType.EXPENSE, user))
                .user(user)
                .person(user)
                .createdBy(user)
                .build();
    }

    /** An income of {@code user} in the root INCOME category named {@code category}, created if needed (#52). */
    private Profit profit(String category, String amount, LocalDate date, User user) {
        return Profit.builder()
                .amount(new BigDecimal(amount))
                .date(date)
                .financeCategory(rootCategory(category, CategoryType.INCOME, user))
                .user(user)
                .person(user)
                .createdBy(user)
                .build();
    }

    private FinanceCategory category(String name, CategoryType type, User user) {
        return category(name, type, user, null);
    }

    /** The root category of {@code user} with that name and type, saved first if it doesn't exist yet. */
    private FinanceCategory rootCategory(String name, CategoryType type, User user) {
        return categoryRepository.findByUserIdAndTypeAndParentCategoryIsNullAndNameIgnoreCase(user.getId(), type, name)
                .orElseGet(() -> categoryRepository.save(category(name, type, user)));
    }

    /** The id of the current user's root category with that name and type, saved first if needed. */
    private long categoryId(String name, CategoryType type) {
        return rootCategory(name, type, currentUser).getId();
    }

    private FinanceCategory category(String name, CategoryType type, User user, FinanceCategory parentCategory) {
        return FinanceCategory.builder()
                .name(name)
                .type(type)
                .parentCategory(parentCategory)
                .user(user)
                .build();
    }

    private FinanceUnit unit(String name, User user) {
        return FinanceUnit.builder()
                .name(name)
                .user(user)
                .build();
    }

    private Map<String, Object> mapWithNulls(Object... keyValues) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int index = 0; index < keyValues.length; index += 2) {
            map.put((String) keyValues[index], keyValues[index + 1]);
        }
        return map;
    }

}
