package pt.finances.management;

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
import pt.finances.management.repository.FinanceUnitRepository;
import pt.finances.management.service.UnitService;
import pt.finances.management.repository.InvoiceProductDocumentRepository;
import pt.finances.management.repository.UserRepository;
import pt.finances.management.repository.VendorRepository;
import pt.finances.management.security.JwtService;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:vendors-api")
@AutoConfigureMockMvc
class VendorApiIntegrationTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private VendorRepository vendorRepository;

    @Autowired
    private InvoiceProductDocumentRepository documentRepository;

    @Autowired
    private FinanceUnitRepository unitRepository;

    @Autowired
    private UnitService unitService;

    @Autowired
    private JwtService jwtService;

    private User currentUser;
    private User otherUser;
    private String currentUserToken;
    private String otherUserToken;

    @BeforeEach
    void setUp() {
        documentRepository.deleteAll();
        vendorRepository.deleteAllInBatch();
        unitRepository.deleteAllInBatch();
        userRepository.deleteAll();

        currentUser = userRepository.save(User.builder()
                .email("current-vendors@example.com")
                .password("{noop}password")
                .name("Current User")
                .build());
        otherUser = userRepository.save(User.builder()
                .email("other-vendors@example.com")
                .password("{noop}password")
                .name("Other User")
                .build());
        // Registration gives every user the default units (#53); these users are saved directly.
        unitService.createDefaultUnits(currentUser);
        unitService.createDefaultUnits(otherUser);
        currentUserToken = jwtService.generateToken(currentUser.getEmail());
        otherUserToken = jwtService.generateToken(otherUser.getEmail());
    }

    @Test
    void authenticatedUserCreatesListsUpdatesAndDeletesOwnVendor() throws Exception {
        mockMvc.perform(post("/api/vendors")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Authorization", bearer(currentUserToken))
                        .content("{\"name\":\"  Lidl  \",\"nif\":\"PT 503 340 855\",\"location\":\"Vila do Conde\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").exists())
                .andExpect(jsonPath("$.name").value("Lidl"))
                .andExpect(jsonPath("$.nif").value("503340855"))
                .andExpect(jsonPath("$.location").value("Vila do Conde"))
                .andExpect(jsonPath("$.purchaseInvoiceCount").value(0));

        Long vendorId = vendorRepository.findAllByUserIdOrderByNameAsc(currentUser.getId()).getFirst().getId();

        mockMvc.perform(get("/api/vendors").header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].name").value("Lidl"));

        mockMvc.perform(get("/api/vendors").header("Authorization", bearer(otherUserToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));

        mockMvc.perform(put("/api/vendors/{vendorId}", vendorId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Authorization", bearer(currentUserToken))
                        .content("{\"name\":\"Lidl Mindelo\",\"nif\":\"\",\"location\":\"\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Lidl Mindelo"))
                .andExpect(jsonPath("$.nif").doesNotExist())
                .andExpect(jsonPath("$.location").doesNotExist());

        mockMvc.perform(put("/api/vendors/{vendorId}", vendorId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Authorization", bearer(otherUserToken))
                        .content("{\"name\":\"Hijack\"}"))
                .andExpect(status().isNotFound());

        mockMvc.perform(delete("/api/vendors/{vendorId}", vendorId).header("Authorization", bearer(otherUserToken)))
                .andExpect(status().isNotFound());

        mockMvc.perform(delete("/api/vendors/{vendorId}", vendorId).header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isNoContent());

        assertThat(vendorRepository.findById(vendorId)).isEmpty();
    }

    @Test
    void duplicateNamesAndInvalidNifsAreRejected() throws Exception {
        vendorRepository.save(Vendor.builder().name("Mercadona").user(currentUser).build());
        vendorRepository.save(Vendor.builder().name("Continente").user(otherUser).build());

        mockMvc.perform(post("/api/vendors")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Authorization", bearer(currentUserToken))
                        .content("{\"name\":\"mercadona\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Vendor already exists"));

        mockMvc.perform(post("/api/vendors")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Authorization", bearer(currentUserToken))
                        .content("{\"name\":\"Continente\"}"))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/vendors")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Authorization", bearer(currentUserToken))
                        .content("{\"name\":\"New Balance\",\"nif\":\"513695422\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Vendor NIF is not a valid Portuguese NIF"));

        mockMvc.perform(post("/api/vendors")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Authorization", bearer(currentUserToken))
                        .content("{\"name\":\"Short NIF\",\"nif\":\"12345\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Vendor NIF must be 9 digits"));

        mockMvc.perform(post("/api/vendors")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Authorization", bearer(currentUserToken))
                        .content("{\"name\":\"   \"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void vendorUsedByAPurchaseInvoiceCannotBeDeleted() throws Exception {
        Vendor vendor = vendorRepository.save(Vendor.builder().name("Worten").user(currentUser).build());

        mockMvc.perform(multipart("/api/invoice-products")
                        .file(new MockMultipartFile("file", "receipt.pdf", MediaType.APPLICATION_PDF_VALUE, "%PDF-1.4".getBytes(StandardCharsets.UTF_8)))
                        .file(new MockMultipartFile("products", "", MediaType.TEXT_PLAIN_VALUE,
                                "[{\"name\":\"Cable\",\"quantity\":1,\"unit\":\"un.\",\"unitPrice\":14.99,\"discountAmount\":2.80}]".getBytes(StandardCharsets.UTF_8)))
                        .param("vendorId", String.valueOf(vendor.getId()))
                        .param("purchaseDate", "2026-08-02")
                        .header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.vendorName").value("Worten"));

        mockMvc.perform(get("/api/vendors").header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].purchaseInvoiceCount").value(1));

        mockMvc.perform(delete("/api/vendors/{vendorId}", vendor.getId()).header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Vendor is used by purchase invoices and cannot be deleted"));

        assertThat(vendorRepository.findById(vendor.getId())).isPresent();
    }

    @Test
    void unauthenticatedVendorAccessIsRejected() throws Exception {
        mockMvc.perform(get("/api/vendors"))
                .andExpect(status().isUnauthorized());
    }

    private String bearer(String token) {
        return "Bearer " + token;
    }
}
