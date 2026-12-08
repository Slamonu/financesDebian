package pt.finances.management;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import pt.finances.management.entity.FinanceCategory;
import pt.finances.management.entity.FinanceUnit;
import pt.finances.management.entity.Product;
import pt.finances.management.entity.User;
import pt.finances.management.entity.Vendor;
import pt.finances.management.enums.CategoryType;
import pt.finances.management.repository.FinanceCategoryRepository;
import pt.finances.management.repository.FinanceUnitRepository;
import pt.finances.management.service.UnitService;
import pt.finances.management.repository.InvoiceProductDocumentRepository;
import pt.finances.management.repository.InvoiceProductRepository;
import pt.finances.management.repository.ProductRepository;
import pt.finances.management.repository.UserRepository;
import pt.finances.management.repository.VendorRepository;
import pt.finances.management.security.JwtService;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:product-purchases-api")
@AutoConfigureMockMvc
class ProductPurchaseHistoryApiIntegrationTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private FinanceCategoryRepository categoryRepository;

    @Autowired
    private FinanceUnitRepository unitRepository;

    @Autowired
    private UnitService unitService;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private VendorRepository vendorRepository;

    @Autowired
    private InvoiceProductDocumentRepository documentRepository;

    @Autowired
    private InvoiceProductRepository invoiceProductRepository;

    @Autowired
    private JwtService jwtService;

    private User currentUser;
    private Product banana;
    private Product otherUsersBanana;
    private Vendor continente;
    private Vendor mercadona;
    private String token;

    @BeforeEach
    void setUp() {
        documentRepository.deleteAll();
        productRepository.deleteAllInBatch();
        vendorRepository.deleteAllInBatch();
        categoryRepository.deleteAllInBatch();
        unitRepository.deleteAllInBatch();
        userRepository.deleteAll();

        currentUser = userRepository.save(User.builder()
                .email("current-purchases@example.com")
                .password("{noop}password")
                .name("Current User")
                .build());
        User otherUser = userRepository.save(User.builder()
                .email("other-purchases@example.com")
                .password("{noop}password")
                .name("Other User")
                .build());
        // Registration gives every user the default units (#53); these users are saved directly.
        unitService.createDefaultUnits(currentUser);
        unitService.createDefaultUnits(otherUser);
        banana = productRepository.save(product("Banana", currentUser));
        otherUsersBanana = productRepository.save(product("Banana", otherUser));
        continente = vendorRepository.save(Vendor.builder().name("Continente").user(currentUser).build());
        mercadona = vendorRepository.save(Vendor.builder().name("Mercadona").user(currentUser).build());
        token = jwtService.generateToken(currentUser.getEmail());
    }

    @Test
    void purchaseLinesAreLinkedByNameAndSummarisedPerVendor() throws Exception {
        saveInvoice(continente, "2026-06-13", """
                [{"name":"banana","quantity":1.9,"unit":"kg","unitPrice":1.29},
                 {"name":"Something not in the catalog","quantity":1,"unit":"un.","unitPrice":2.00}]
                """).andExpect(status().isCreated())
                .andExpect(jsonPath("$.products[0].productId").value(banana.getId()))
                .andExpect(jsonPath("$.products[1].productId").doesNotExist());
        saveInvoice(mercadona, "2026-04-26", """
                [{"name":"Banana","quantity":1,"unit":"kg","unitPrice":1.40,"discountAmount":0.10}]
                """).andExpect(status().isCreated());
        saveInvoice(continente, "2026-05-01", """
                [{"name":"BANANA","quantity":1,"unit":"kg","unitPrice":1.19}]
                """).andExpect(status().isCreated());

        mockMvc.perform(get("/api/products").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].name").value("Banana"))
                .andExpect(jsonPath("$[0].purchases", hasSize(2)))
                .andExpect(jsonPath("$[0].purchases[0].vendorName").value("Continente"))
                .andExpect(jsonPath("$[0].purchases[0].purchaseCount").value(2))
                .andExpect(jsonPath("$[0].purchases[0].lastPurchaseDate").value("2026-06-13"))
                .andExpect(jsonPath("$[0].purchases[0].lastUnitPrice").value(1.29))
                .andExpect(jsonPath("$[0].purchases[0].lastPricePaidPerUnit").value(1.29))
                .andExpect(jsonPath("$[0].purchases[0].unit").value("kg"))
                .andExpect(jsonPath("$[0].purchases[1].vendorName").value("Mercadona"))
                .andExpect(jsonPath("$[0].purchases[1].purchaseCount").value(1))
                .andExpect(jsonPath("$[0].purchases[1].lastUnitPrice").value(1.40))
                .andExpect(jsonPath("$[0].purchases[1].lastPricePaidPerUnit").value(1.3));
    }

    @Test
    void foreignProductIdIsRejectedAndDeletingAProductUnlinksItsLines() throws Exception {
        saveInvoice(continente, "2026-06-13", """
                [{"productId":%d,"name":"Banana","quantity":1,"unit":"kg","unitPrice":1.29}]
                """.formatted(otherUsersBanana.getId()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Product not found"));

        saveInvoice(continente, "2026-06-13", """
                [{"productId":%d,"name":"Bananas da Madeira","quantity":1,"unit":"kg","unitPrice":1.29}]
                """.formatted(banana.getId()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.products[0].productId").value(banana.getId()));

        mockMvc.perform(delete("/api/products/{productId}", banana.getId()).header("Authorization", "Bearer " + token))
                .andExpect(status().isNoContent());

        assertThat(invoiceProductRepository.findAll())
                .singleElement()
                .satisfies(line -> assertThat(line.getProduct()).isNull());
    }

    /** Each saved receipt is a different file: the same file can't be saved twice in one account (#17). */
    private int savedReceipts;

    private ResultActions saveInvoice(Vendor vendor, String purchaseDate, String productsJson) throws Exception {
        byte[] receipt = ("%PDF-1.4 receipt " + (++savedReceipts)).getBytes(StandardCharsets.UTF_8);
        return mockMvc.perform(multipart("/api/invoice-products")
                .file(new MockMultipartFile("file", "receipt.pdf", MediaType.APPLICATION_PDF_VALUE, receipt))
                .file(new MockMultipartFile("products", "", MediaType.TEXT_PLAIN_VALUE, productsJson.getBytes(StandardCharsets.UTF_8)))
                .param("vendorId", String.valueOf(vendor.getId()))
                .param("purchaseDate", purchaseDate)
                .header("Authorization", "Bearer " + token));
    }

    private Product product(String name, User user) {
        FinanceCategory category = categoryRepository.save(FinanceCategory.builder()
                .name("Fruta " + user.getEmail())
                .type(CategoryType.EXPENSE)
                .user(user)
                .build());
        FinanceUnit unit = unitRepository.findByUserIdAndNameIgnoreCase(user.getId(), "kg")
                .orElseGet(() -> unitRepository.save(FinanceUnit.builder().name("kg").user(user).build()));
        return Product.builder()
                .name(name)
                .category(category)
                .unit(unit)
                .user(user)
                .build();
    }
}
