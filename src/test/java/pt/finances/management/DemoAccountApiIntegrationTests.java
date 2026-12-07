package pt.finances.management;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import pt.finances.management.demo.DemoAccountService;
import pt.finances.management.entity.Expense;
import pt.finances.management.entity.ExpenseInvoiceAttachment;
import pt.finances.management.entity.FinanceCategory;
import pt.finances.management.entity.FinanceUnit;
import pt.finances.management.entity.InvoiceProduct;
import pt.finances.management.entity.InvoiceProductDocument;
import pt.finances.management.entity.Product;
import pt.finances.management.entity.Profit;
import pt.finances.management.entity.User;
import pt.finances.management.entity.Vendor;
import pt.finances.management.enums.CategoryType;
import pt.finances.management.repository.ExpenseInvoiceAttachmentRepository;
import pt.finances.management.repository.ExpenseRepository;
import pt.finances.management.repository.FinanceCategoryRepository;
import pt.finances.management.repository.FinanceUnitRepository;
import pt.finances.management.repository.InvoiceProductDocumentRepository;
import pt.finances.management.repository.ProductRepository;
import pt.finances.management.repository.ProfitRepository;
import pt.finances.management.repository.UserRepository;
import pt.finances.management.repository.VendorRepository;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * #96: the demo account, with the demo turned on. Every test starts from a fresh reset.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:demo-account",
        "demo.enabled=true"
})
@AutoConfigureMockMvc
class DemoAccountApiIntegrationTests {

    private static final String DEMO_EMAIL = "demo@my-wallet.invalid";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private DemoAccountService demoAccountService;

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
    private ProductRepository productRepository;

    @Autowired
    private VendorRepository vendorRepository;

    @Autowired
    private InvoiceProductDocumentRepository documentRepository;

    @Autowired
    private ExpenseInvoiceAttachmentRepository attachmentRepository;

    @BeforeEach
    void startFromTheDemoData() {
        demoAccountService.reset();
    }

    @Test
    void tryTheDemoSignsInToTheDemoAccount() throws Exception {
        mockMvc.perform(post("/api/auth/demo"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.user.email").value(DEMO_EMAIL));
    }

    @Test
    void theLoginPageShowsTryTheDemo() throws Exception {
        mockMvc.perform(get("/login"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("id=\"tryDemo\"")));
    }

    @Test
    void theDemoAccountHoldsMonthsOfSampleDataUpToToday() {
        Long demoId = demoUser().getId();
        List<Expense> expenses = expenseRepository.findAllByUserIdOrderByDateDescIdDesc(demoId);

        assertThat(expenses).hasSizeGreaterThan(50);
        assertThat(expenses.getFirst().getDate()).isBeforeOrEqualTo(LocalDate.now());
        assertThat(expenses.getLast().getDate()).isBefore(LocalDate.now().minusMonths(4));
        assertThat(expenses).filteredOn(expense -> expense.getInvoiceProductDocument() != null).hasSize(1);
        assertThat(profitRepository.findAllByUserIdOrderByDateDescIdDesc(demoId)).hasSizeGreaterThanOrEqualTo(5);
        assertThat(productRepository.findAllByUserIdOrderByNameAsc(demoId)).hasSize(10);
        assertThat(vendorRepository.findAllByUserIdOrderByNameAsc(demoId)).hasSize(3);
        assertThat(documentRepository.findAllByUserIdOrderByUploadedAtDescIdDesc(demoId)).hasSize(2);
    }

    @Test
    void resetDropsWhatVisitorsAddedAndBringsBackTheSampleData() {
        User demo = demoUser();
        int seeded = expenseRepository.findAllByUserIdOrderByDateDescIdDesc(demo.getId()).size();
        FinanceCategory category = categoryRepository
                .findAllByUserIdAndTypeOrderByParentCategoryIdAscNameAsc(demo.getId(), CategoryType.EXPENSE).getFirst();
        expenseRepository.save(expense(demo, demo, category, "Added by a visitor"));

        demoAccountService.reset();

        List<Expense> after = expenseRepository.findAllByUserIdOrderByDateDescIdDesc(demo.getId());
        assertThat(after).hasSize(seeded);
        assertThat(after).extracting(Expense::getDescription).doesNotContain("Added by a visitor");
    }

    @Test
    void resetRemovesAnInvoiceAttachmentAVisitorAddedToADemoExpense() {
        User demo = demoUser();
        Expense expense = expenseRepository.findAllByUserIdOrderByDateDescIdDesc(demo.getId()).getFirst();
        byte[] png = {(byte) 0x89, 'P', 'N', 'G', 0x0d, 0x0a, 0x1a, 0x0a};
        Long attachmentId = attachmentRepository.save(ExpenseInvoiceAttachment.builder()
                .expense(expense)
                .originalFilename("receipt.png")
                .contentType("image/png")
                .sizeBytes(png.length)
                .uploadedAt(Instant.now())
                .data(png)
                .build()).getId();

        demoAccountService.reset();

        assertThat(attachmentRepository.findById(attachmentId)).isEmpty();
    }

    @Test
    void resetRemovesPeopleWhoJoinedTheDemoAccountAndWhatTheyRecorded() {
        User demo = demoUser();
        User visitor = userRepository.save(User.builder()
                .name("Visitor")
                .email("visitor-" + UUID.randomUUID() + "@example.com")
                .password("{noop}password")
                .role("ROLE_USER")
                .accountOwner(demo)
                .build());
        FinanceCategory category = categoryRepository
                .findAllByUserIdAndTypeOrderByParentCategoryIdAscNameAsc(demo.getId(), CategoryType.EXPENSE).getFirst();
        expenseRepository.save(expense(demo, visitor, category, "Recorded by a visitor"));

        demoAccountService.reset();

        assertThat(userRepository.findByEmailIgnoreCase(visitor.getEmail())).isEmpty();
    }

    @Test
    void resetNeverTouchesAnotherAccount() {
        User real = userRepository.save(User.builder()
                .name("Real User")
                .email("real-" + UUID.randomUUID() + "@example.com")
                .password("{noop}password")
                .role("ROLE_USER")
                .build());
        FinanceUnit unit = unitRepository.save(FinanceUnit.builder().name("kg").user(real).build());
        FinanceCategory groceries = categoryRepository.save(FinanceCategory.builder()
                .name("Groceries").type(CategoryType.EXPENSE).user(real).build());
        FinanceCategory fruit = categoryRepository.save(FinanceCategory.builder()
                .name("Fruit").type(CategoryType.EXPENSE).user(real).parentCategory(groceries).build());
        FinanceCategory salary = categoryRepository.save(FinanceCategory.builder()
                .name("Salary").type(CategoryType.INCOME).user(real).build());
        Product apples = productRepository.save(Product.builder()
                .name("Apples").category(fruit).unit(unit).defaultUnitPrice(new BigDecimal("1.8900")).user(real).build());
        Vendor market = vendorRepository.save(Vendor.builder().name("Market").user(real).build());
        expenseRepository.save(expense(real, real, fruit, "Real expense"));
        profitRepository.save(Profit.builder()
                .amount(new BigDecimal("1000.00")).date(LocalDate.now()).category("Salary").financeCategory(salary)
                .user(real).person(real).createdBy(real).createdAt(Instant.now()).build());
        documentRepository.save(invoice(real, market, apples));

        demoAccountService.reset();

        Long id = real.getId();
        assertThat(userRepository.findByEmailIgnoreCase(real.getEmail())).isPresent();
        assertThat(expenseRepository.findAllByUserIdOrderByDateDescIdDesc(id)).hasSize(1);
        assertThat(profitRepository.findAllByUserIdOrderByDateDescIdDesc(id)).hasSize(1);
        assertThat(categoryRepository.findAllByUserIdOrderByTypeAscParentCategoryIdAscNameAsc(id)).hasSize(3);
        assertThat(unitRepository.findAllByUserIdOrderByNameAsc(id)).hasSize(1);
        assertThat(productRepository.findAllByUserIdOrderByNameAsc(id)).hasSize(1);
        assertThat(vendorRepository.findAllByUserIdOrderByNameAsc(id)).hasSize(1);
        assertThat(documentRepository.findAllByUserIdOrderByUploadedAtDescIdDesc(id)).hasSize(1);
    }

    private User demoUser() {
        return userRepository.findByEmailIgnoreCase(DEMO_EMAIL).orElseThrow();
    }

    private static Expense expense(User accountOwner, User person, FinanceCategory category, String description) {
        return Expense.builder()
                .amount(new BigDecimal("12.50"))
                .date(LocalDate.now())
                .category(category.getName())
                .financeCategory(category)
                .description(description)
                .user(accountOwner)
                .person(person)
                .createdBy(person)
                .createdAt(Instant.now())
                .build();
    }

    private static InvoiceProductDocument invoice(User owner, Vendor vendor, Product product) {
        byte[] pdf = "%PDF-1.4\n%%EOF\n".getBytes(StandardCharsets.US_ASCII);
        InvoiceProductDocument document = InvoiceProductDocument.builder()
                .user(owner)
                .vendor(vendor)
                .purchaseDate(LocalDate.now())
                .originalFilename("receipt.pdf")
                .contentType("application/pdf")
                .sizeBytes(pdf.length)
                .uploadedAt(Instant.now())
                .data(pdf)
                .build();
        document.getProducts().add(InvoiceProduct.builder()
                .document(document)
                .product(product)
                .lineNumber(1)
                .name("Apples")
                .quantity(new BigDecimal("1.0000"))
                .unit("kg")
                .unitPrice(new BigDecimal("1.8900"))
                .totalPrice(new BigDecimal("1.89"))
                .build());
        return document;
    }
}
