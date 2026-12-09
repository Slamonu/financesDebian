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
import pt.finances.management.repository.InvoiceProductDocumentRepository;
import pt.finances.management.repository.ProductRepository;
import pt.finances.management.repository.UserRepository;
import pt.finances.management.repository.VendorRepository;
import pt.finances.management.security.JwtService;
import pt.finances.management.service.UnitService;

import java.nio.charset.StandardCharsets;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Issue #111 (INV-PUR-11): saving a purchase invoice remembers, per vendor, which product each draft line was. */
@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:product-links-api")
@AutoConfigureMockMvc
class ProductLinkApiIntegrationTests {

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
    private JwtService jwtService;

    private Product chips;
    private Product otherChips;
    private Vendor mercadona;
    private Vendor continente;
    private Vendor otherUsersVendor;
    private String token;
    private int savedReceipts;

    @BeforeEach
    void setUp() {
        documentRepository.deleteAll();
        productRepository.deleteAll();
        vendorRepository.deleteAll();
        categoryRepository.deleteAllInBatch();
        unitRepository.deleteAllInBatch();
        userRepository.deleteAll();

        User currentUser = userRepository.save(User.builder()
                .email("links@example.com").password("{noop}password").name("Links User").build());
        User otherUser = userRepository.save(User.builder()
                .email("other-links@example.com").password("{noop}password").name("Other User").build());
        unitService.createDefaultUnits(currentUser);
        unitService.createDefaultUnits(otherUser);
        FinanceCategory snacks = categoryRepository.save(FinanceCategory.builder()
                .name("Snacks").type(CategoryType.EXPENSE).user(currentUser).build());
        chips = productRepository.save(product("Batata frita", snacks, currentUser));
        otherChips = productRepository.save(product("Batata frita light", snacks, currentUser));
        mercadona = vendorRepository.save(Vendor.builder().name("Mercadona Paços de Ferreira").user(currentUser).build());
        continente = vendorRepository.save(Vendor.builder().name("Continente").user(currentUser).build());
        otherUsersVendor = vendorRepository.save(Vendor.builder().name("Mercadona").user(otherUser).build());
        token = jwtService.generateToken(currentUser.getEmail());
    }

    @Test
    void savingADraftLineLinkedToTheCatalogRemembersIt() throws Exception {
        saveLine(mercadona, "Batata frita", "1 BATATA FRITA LIGHT").andExpect(status().isCreated());

        lookUp(mercadona, "BATATA FRITA LIGHT")
                .andExpect(jsonPath("$[0].productId").value(chips.getId()));
    }

    @Test
    void theLinkGivesTheProductName() throws Exception {
        saveLine(mercadona, "Batata frita", "1 BATATA FRITA LIGHT").andExpect(status().isCreated());

        lookUp(mercadona, "BATATA FRITA LIGHT")
                .andExpect(jsonPath("$[0].productName").value("Batata frita"));
    }

    @Test
    void theLinkAnswersWithTheTextAsAsked() throws Exception {
        saveLine(mercadona, "Batata frita", "1 BATATA FRITA LIGHT").andExpect(status().isCreated());

        lookUp(mercadona, "| batata frita light.")
                .andExpect(jsonPath("$[0].sourceName").value("| batata frita light."));
    }

    @Test
    void anotherVendorHasNoLink() throws Exception {
        saveLine(mercadona, "Batata frita", "1 BATATA FRITA LIGHT").andExpect(status().isCreated());

        lookUp(continente, "BATATA FRITA LIGHT").andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void aLineNotInTheCatalogIsNotRemembered() throws Exception {
        saveLine(mercadona, "Something else", "1 BATATA FRITA LIGHT").andExpect(status().isCreated());

        lookUp(mercadona, "BATATA FRITA LIGHT").andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void aLineTypedByHandIsNotRemembered() throws Exception {
        saveLine(mercadona, "Batata frita", null).andExpect(status().isCreated());

        lookUp(mercadona, "Batata frita").andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void aChangedLinkReplacesTheOldOne() throws Exception {
        saveLine(mercadona, "Batata frita", "1 BATATA FRITA LIGHT").andExpect(status().isCreated());
        saveLine(mercadona, "Batata frita light", "BATATA FRITA LIGHT").andExpect(status().isCreated());

        lookUp(mercadona, "BATATA FRITA LIGHT").andExpect(jsonPath("$[0].productId").value(otherChips.getId()));
    }

    @Test
    void deletingTheProductForgetsItsLinks() throws Exception {
        saveLine(mercadona, "Batata frita light", "BATATA FRITA LIGHT").andExpect(status().isCreated());
        mockMvc.perform(delete("/api/products/" + otherChips.getId()).header("Authorization", bearer()))
                .andExpect(status().isNoContent());

        lookUp(mercadona, "BATATA FRITA LIGHT").andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void textsWithoutALinkAreLeftOut() throws Exception {
        saveLine(mercadona, "Batata frita", "1 BATATA FRITA LIGHT").andExpect(status().isCreated());

        mockMvc.perform(get("/api/vendors/" + mercadona.getId() + "/product-links")
                        .param("names", "PANADOS FRANGO", "BATATA FRITA LIGHT")
                        .header("Authorization", bearer()))
                .andExpect(jsonPath("$", hasSize(1)));
    }

    @Test
    void askingWithoutTextsFindsNothing() throws Exception {
        mockMvc.perform(get("/api/vendors/" + mercadona.getId() + "/product-links").header("Authorization", bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void anotherAccountsVendorIsNotFound() throws Exception {
        lookUp(otherUsersVendor, "BATATA FRITA LIGHT").andExpect(status().isNotFound());
    }

    @Test
    void aSourceTextLongerThan255CharactersIsRefused() throws Exception {
        saveLine(mercadona, "Batata frita", "A".repeat(256)).andExpect(status().isBadRequest());
    }

    private ResultActions lookUp(Vendor vendor, String name) throws Exception {
        return mockMvc.perform(get("/api/vendors/" + vendor.getId() + "/product-links")
                .param("names", name)
                .header("Authorization", bearer()));
    }

    private ResultActions saveLine(Vendor vendor, String name, String sourceName) throws Exception {
        String source = sourceName == null ? "" : ",\"sourceName\":\"" + sourceName + "\"";
        String products = "[{\"name\":\"" + name + "\",\"quantity\":1,\"unit\":\"un.\",\"unitPrice\":1.15" + source + "}]";
        byte[] receipt = ("%PDF-1.4 receipt " + (++savedReceipts)).getBytes(StandardCharsets.UTF_8);
        return mockMvc.perform(multipart("/api/invoice-products")
                .file(new MockMultipartFile("file", "receipt.pdf", MediaType.APPLICATION_PDF_VALUE, receipt))
                .file(new MockMultipartFile("products", "", MediaType.TEXT_PLAIN_VALUE, products.getBytes(StandardCharsets.UTF_8)))
                .param("vendorId", String.valueOf(vendor.getId()))
                .param("purchaseDate", "2025-08-31")
                .header("Authorization", bearer()));
    }

    private String bearer() {
        return "Bearer " + token;
    }

    private Product product(String name, FinanceCategory category, User user) {
        FinanceUnit unit = unitRepository.findByUserIdAndNameIgnoreCase(user.getId(), "un.").orElseThrow();
        return Product.builder().name(name).category(category).unit(unit).user(user).build();
    }
}
