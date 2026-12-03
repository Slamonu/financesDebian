package pt.finances.management;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import pt.finances.management.entity.User;
import pt.finances.management.entity.Vendor;
import pt.finances.management.repository.ExpenseRepository;
import pt.finances.management.repository.FinanceCategoryRepository;
import pt.finances.management.repository.FinanceUnitRepository;
import pt.finances.management.repository.InvoiceProductDocumentRepository;
import pt.finances.management.repository.ProfitRepository;
import pt.finances.management.repository.UserRepository;
import pt.finances.management.repository.VendorRepository;
import pt.finances.management.security.JwtService;

import java.nio.charset.StandardCharsets;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Creating an expense from a saved purchase invoice (issue #87): the expense keeps the invoice detail,
 * its amount is the invoice total, an invoice backs at most one expense, and a used invoice can't be deleted.
 */
@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:expense-from-invoice-api")
@AutoConfigureMockMvc
class ExpenseFromInvoiceApiIntegrationTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private ExpenseRepository expenseRepository;

    @Autowired
    private ProfitRepository profitRepository;

    @Autowired
    private InvoiceProductDocumentRepository documentRepository;

    @Autowired
    private VendorRepository vendorRepository;

    @Autowired
    private FinanceCategoryRepository categoryRepository;

    @Autowired
    private FinanceUnitRepository unitRepository;

    @Autowired
    private JwtService jwtService;

    private Vendor currentVendor;
    private String currentUserToken;
    private String otherUserToken;

    @BeforeEach
    void setUp() {
        // data.sql seeds expenses, incomes and categories; expenses go before the invoices they reference.
        profitRepository.deleteAll();
        expenseRepository.deleteAll();
        documentRepository.deleteAll();
        vendorRepository.deleteAllInBatch();
        categoryRepository.deleteAllInBatch();
        unitRepository.deleteAllInBatch();
        userRepository.deleteAll();

        User currentUser = userRepository.save(User.builder()
                .email("current@example.com")
                .password("{noop}password")
                .name("Current User")
                .build());
        User otherUser = userRepository.save(User.builder()
                .email("other@example.com")
                .password("{noop}password")
                .name("Other User")
                .build());
        currentVendor = vendorRepository.save(Vendor.builder().name("Mercadona").user(currentUser).build());
        currentUserToken = jwtService.generateToken(currentUser.getEmail());
        otherUserToken = jwtService.generateToken(otherUser.getEmail());
    }

    @Test
    void expenseCreatedFromAnInvoiceKeepsTheInvoiceLinesAndTotal() throws Exception {
        long invoiceId = storeMercadonaInvoice();

        mockMvc.perform(post("/api/expenses")
                        .header("Authorization", bearer(currentUserToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(expenseFromInvoice(invoiceId, "1.00")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.amount").value(5.61))
                .andExpect(jsonPath("$.invoice.documentId").value(invoiceId))
                .andExpect(jsonPath("$.invoice.vendorName").value("Mercadona"))
                .andExpect(jsonPath("$.invoice.purchaseDate").value("2025-08-31"))
                .andExpect(jsonPath("$.invoice.total").value(5.61))
                .andExpect(jsonPath("$.invoice.lines", hasSize(2)))
                .andExpect(jsonPath("$.invoice.lines[0].name").value("Melancia"))
                .andExpect(jsonPath("$.invoice.lines[1].name").value("Romã"))
                .andExpect(jsonPath("$.invoice.lines[1].quantity").value(0.51))
                .andExpect(jsonPath("$.invoice.lines[1].unit").value("kg"));

        mockMvc.perform(get("/api/expenses").header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].invoice.vendorName").value("Mercadona"))
                .andExpect(jsonPath("$[0].invoice.lines", hasSize(2)));
    }

    @Test
    void purchaseInvoiceListShowsTheTotalAndTheExpenseCreatedFromIt() throws Exception {
        long invoiceId = storeMercadonaInvoice();

        mockMvc.perform(get("/api/invoice-products").header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].total").value(5.61))
                .andExpect(jsonPath("$[0].expenseId").doesNotExist());

        long expenseId = createExpenseFrom(invoiceId);

        mockMvc.perform(get("/api/invoice-products").header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].expenseId").value(expenseId));
    }

    @Test
    void anInvoiceBacksAtMostOneExpense() throws Exception {
        long invoiceId = storeMercadonaInvoice();
        createExpenseFrom(invoiceId);

        mockMvc.perform(post("/api/expenses")
                        .header("Authorization", bearer(currentUserToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(expenseFromInvoice(invoiceId, "5.61")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("This purchase invoice already has an expense"));
    }

    @Test
    void anotherUsersInvoiceCannotBackAnExpense() throws Exception {
        long invoiceId = storeMercadonaInvoice();

        mockMvc.perform(post("/api/expenses")
                        .header("Authorization", bearer(otherUserToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(expenseFromInvoice(invoiceId, "5.61")))
                .andExpect(status().isNotFound());
    }

    @Test
    void editingAnInvoiceExpenseKeepsTheInvoiceTotalAsAmount() throws Exception {
        long expenseId = createExpenseFrom(storeMercadonaInvoice());

        mockMvc.perform(put("/api/expenses/" + expenseId)
                        .header("Authorization", bearer(currentUserToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"amount": 99.99, "date": "2025-09-01", "category": "Supermercado", "description": "Compras"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.amount").value(5.61))
                .andExpect(jsonPath("$.date").value("2025-09-01"))
                .andExpect(jsonPath("$.description").value("Compras"))
                .andExpect(jsonPath("$.invoice.documentId").exists());
    }

    @Test
    void anInvoiceUsedByAnExpenseCannotBeDeletedUntilTheExpenseIsGone() throws Exception {
        long invoiceId = storeMercadonaInvoice();
        long expenseId = createExpenseFrom(invoiceId);

        mockMvc.perform(delete("/api/invoice-products/" + invoiceId).header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("This purchase invoice is used by an expense. Delete that expense first."));

        mockMvc.perform(delete("/api/expenses/" + expenseId).header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isNoContent());

        mockMvc.perform(delete("/api/invoice-products/" + invoiceId).header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isNoContent());
    }

    @Test
    void plainExpensesStillWorkWithoutAnInvoice() throws Exception {
        mockMvc.perform(post("/api/expenses")
                        .header("Authorization", bearer(currentUserToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"amount": 12.50, "date": "2025-08-30", "category": "Restauração"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.amount").value(12.5))
                .andExpect(jsonPath("$.invoice").doesNotExist());
    }

    private long storeMercadonaInvoice() throws Exception {
        String body = mockMvc.perform(multipart("/api/invoice-products")
                        .file(new MockMultipartFile("file", "talao.pdf", MediaType.APPLICATION_PDF_VALUE,
                                "%PDF-1.4".getBytes(StandardCharsets.UTF_8)))
                        .file(new MockMultipartFile("products", "", MediaType.TEXT_PLAIN_VALUE, """
                                [
                                  {"name": "Melancia", "quantity": 1, "unit": "un.", "unitPrice": 4.08},
                                  {"name": "Romã", "quantity": 0.510, "unit": "kg", "unitPrice": 3.00}
                                ]
                                """.getBytes(StandardCharsets.UTF_8)))
                        .param("vendorId", String.valueOf(currentVendor.getId()))
                        .param("purchaseDate", "2025-08-31")
                        .header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return ((Number) JsonPath.read(body, "$.id")).longValue();
    }

    private long createExpenseFrom(long invoiceId) throws Exception {
        String body = mockMvc.perform(post("/api/expenses")
                        .header("Authorization", bearer(currentUserToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(expenseFromInvoice(invoiceId, "5.61")))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return ((Number) JsonPath.read(body, "$.id")).longValue();
    }

    private static String expenseFromInvoice(long invoiceId, String amount) {
        return """
                {"amount": %s, "date": "2025-08-31", "category": "Supermercado", "description": "Mercadona",
                 "invoiceProductDocumentId": %d}
                """.formatted(amount, invoiceId);
    }

    private static String bearer(String token) {
        return "Bearer " + token;
    }
}
