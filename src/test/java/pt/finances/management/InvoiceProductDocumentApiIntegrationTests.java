package pt.finances.management;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import pt.finances.management.entity.FinanceUnit;
import pt.finances.management.entity.User;
import pt.finances.management.repository.FinanceUnitRepository;
import pt.finances.management.repository.InvoiceProductDocumentRepository;
import pt.finances.management.repository.UserRepository;
import pt.finances.management.security.JwtService;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:invoice-product-documents-api")
@AutoConfigureMockMvc
class InvoiceProductDocumentApiIntegrationTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private InvoiceProductDocumentRepository documentRepository;

    @Autowired
    private FinanceUnitRepository unitRepository;

    @Autowired
    private JwtService jwtService;

    private User currentUser;
    private User otherUser;
    private String currentUserToken;
    private String otherUserToken;

    @BeforeEach
    void setUp() {
        documentRepository.deleteAll();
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
        otherUserToken = jwtService.generateToken(otherUser.getEmail());
    }

    @Test
    void authenticatedUserStoresInvoiceProductDocumentWithProducts() throws Exception {
        mockMvc.perform(multipart("/api/invoice-products")
                        .file(file("receipt.pdf", MediaType.APPLICATION_PDF_VALUE, "%PDF-1.4".getBytes(StandardCharsets.UTF_8)))
                        .file(products("""
                                [
                                  {
                                    "name": "Rice",
                                    "quantity": 2,
                                    "unit": "kg",
                                    "unitPrice": 1.25,
                                    "totalPrice": 2.50,
                                    "notes": "Pantry"
                                  },
                                  {
                                    "name": "Milk",
                                    "quantity": 1,
                                    "unit": "g",
                                    "unitPrice": 0.95
                                  }
                                ]
                                """))
                        .header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").exists())
                .andExpect(jsonPath("$.originalFilename").value("receipt.pdf"))
                .andExpect(jsonPath("$.contentType").value(MediaType.APPLICATION_PDF_VALUE))
                .andExpect(jsonPath("$.productCount").value(2))
                .andExpect(jsonPath("$.products", hasSize(2)))
                .andExpect(jsonPath("$.products[0].name").value("Rice"))
                .andExpect(jsonPath("$.products[0].quantity").value(2))
                .andExpect(jsonPath("$.products[0].unit").value("kg"))
                .andExpect(jsonPath("$.products[0].unitPrice").value(1.25))
                .andExpect(jsonPath("$.products[0].totalPrice").value(2.50))
                .andExpect(jsonPath("$.products[1].name").value("Milk"))
                .andExpect(jsonPath("$.products[1].totalPrice").value(0.95));

        assertThat(documentRepository.findAllByUserIdOrderByUploadedAtDescIdDesc(currentUser.getId())).singleElement().satisfies(document -> {
            assertThat(document.getUser().getId()).isEqualTo(currentUser.getId());
            assertThat(document.getOriginalFilename()).isEqualTo("receipt.pdf");
            assertThat(document.getProducts()).hasSize(2);
        });
    }

    @Test
    void authenticatedUserListsAndDownloadsOnlyOwnInvoiceProductDocuments() throws Exception {
        mockMvc.perform(multipart("/api/invoice-products")
                        .file(file("receipt.png", MediaType.IMAGE_PNG_VALUE, "png bytes".getBytes(StandardCharsets.UTF_8)))
                        .file(products("[{\"name\":\"Coffee\",\"quantity\":2,\"unit\":\"kg\",\"unitPrice\":1.70,\"totalPrice\":3.40}]"))
                        .header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isCreated());

        Long documentId = documentRepository.findAllByUserIdOrderByUploadedAtDescIdDesc(currentUser.getId()).getFirst().getId();

        mockMvc.perform(get("/api/invoice-products")
                        .header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(documentId))
                .andExpect(jsonPath("$[0].products[0].name").value("Coffee"));

        mockMvc.perform(get("/api/invoice-products/{documentId}/file", documentId)
                        .header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", MediaType.IMAGE_PNG_VALUE))
                .andExpect(content().bytes("png bytes".getBytes(StandardCharsets.UTF_8)));

        mockMvc.perform(get("/api/invoice-products")
                        .header("Authorization", bearer(otherUserToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));

        mockMvc.perform(get("/api/invoice-products/{documentId}/file", documentId)
                        .header("Authorization", bearer(otherUserToken)))
                .andExpect(status().isNotFound());
    }

    @Test
    void invalidInvoiceProductDocumentRequestsAreRejected() throws Exception {
        mockMvc.perform(multipart("/api/invoice-products")
                        .file(file("receipt.txt", MediaType.TEXT_PLAIN_VALUE, "text".getBytes(StandardCharsets.UTF_8)))
                        .file(products("[{\"name\":\"Coffee\",\"quantity\":1,\"unit\":\"kg\",\"unitPrice\":2.30}]"))
                        .header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isBadRequest());

        mockMvc.perform(multipart("/api/invoice-products")
                        .file(file("receipt.pdf", MediaType.APPLICATION_PDF_VALUE, "%PDF-1.4".getBytes(StandardCharsets.UTF_8)))
                        .file(products("[]"))
                        .header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isBadRequest());

        mockMvc.perform(multipart("/api/invoice-products")
                        .file(file("receipt.pdf", MediaType.APPLICATION_PDF_VALUE, "%PDF-1.4".getBytes(StandardCharsets.UTF_8)))
                        .file(products("[{\"name\":\"   \",\"quantity\":1,\"unit\":\"kg\",\"unitPrice\":2.30}]"))
                        .header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isBadRequest());

        mockMvc.perform(multipart("/api/invoice-products")
                        .file(file("receipt.pdf", MediaType.APPLICATION_PDF_VALUE, "%PDF-1.4".getBytes(StandardCharsets.UTF_8)))
                        .file(products("[{\"name\":\"Coffee\",\"quantity\":1,\"unit\":\"   \",\"unitPrice\":2.30}]"))
                        .header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void invoiceProductQuantityAndUnitPriceAreRequired() throws Exception {
        mockMvc.perform(multipart("/api/invoice-products")
                        .file(file("receipt.pdf", MediaType.APPLICATION_PDF_VALUE, "%PDF-1.4".getBytes(StandardCharsets.UTF_8)))
                        .file(products("[{\"name\":\"Coffee\",\"unit\":\"kg\",\"unitPrice\":2.30}]"))
                        .header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Product quantity is required"));

        mockMvc.perform(multipart("/api/invoice-products")
                        .file(file("receipt.pdf", MediaType.APPLICATION_PDF_VALUE, "%PDF-1.4".getBytes(StandardCharsets.UTF_8)))
                        .file(products("[{\"name\":\"Coffee\",\"quantity\":1,\"unit\":\"kg\"}]"))
                        .header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Product unit price is required"));
    }

    @Test
    void invoiceProductTotalPriceMustMatchQuantityMultipliedByUnitPrice() throws Exception {
        mockMvc.perform(multipart("/api/invoice-products")
                        .file(file("receipt.pdf", MediaType.APPLICATION_PDF_VALUE, "%PDF-1.4".getBytes(StandardCharsets.UTF_8)))
                        .file(products("[{\"name\":\"Coffee\",\"quantity\":2,\"unit\":\"kg\",\"unitPrice\":1.25,\"totalPrice\":2.40}]"))
                        .header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Product total price must equal quantity multiplied by unit price"));
    }

    @Test
    void invoiceProductDiscountIsStoredAndSubtractedFromLineTotal() throws Exception {
        mockMvc.perform(multipart("/api/invoice-products")
                        .file(file("receipt.pdf", MediaType.APPLICATION_PDF_VALUE, "%PDF-1.4".getBytes(StandardCharsets.UTF_8)))
                        .file(products("""
                                [
                                  {"name": "Yogurt", "quantity": 2, "unit": "un.", "unitPrice": 1.99, "discountAmount": 1.00, "totalPrice": 2.98},
                                  {"name": "Bread", "quantity": 1, "unit": "un.", "unitPrice": 0.75, "discountAmount": 0},
                                  {"name": "Free sample", "quantity": 1, "unit": "un.", "unitPrice": 0.50, "discountAmount": 0.50}
                                ]
                                """))
                        .header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.products[0].unitPrice").value(1.99))
                .andExpect(jsonPath("$.products[0].discountAmount").value(1.00))
                .andExpect(jsonPath("$.products[0].totalPrice").value(2.98))
                .andExpect(jsonPath("$.products[1].discountAmount").doesNotExist())
                .andExpect(jsonPath("$.products[1].totalPrice").value(0.75))
                .andExpect(jsonPath("$.products[2].discountAmount").value(0.50))
                .andExpect(jsonPath("$.products[2].totalPrice").value(0.00));

        assertThat(documentRepository.findAllByUserIdOrderByUploadedAtDescIdDesc(currentUser.getId())).singleElement()
                .satisfies(document -> assertThat(document.getProducts().getFirst().getDiscountAmount())
                        .isEqualByComparingTo("1.00"));
    }

    @Test
    void invalidInvoiceProductDiscountsAreRejected() throws Exception {
        mockMvc.perform(multipart("/api/invoice-products")
                        .file(file("receipt.pdf", MediaType.APPLICATION_PDF_VALUE, "%PDF-1.4".getBytes(StandardCharsets.UTF_8)))
                        .file(products("[{\"name\":\"Coffee\",\"quantity\":1,\"unit\":\"kg\",\"unitPrice\":2.30,\"discountAmount\":-0.10}]"))
                        .header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Product discount cannot be negative"));

        mockMvc.perform(multipart("/api/invoice-products")
                        .file(file("receipt.pdf", MediaType.APPLICATION_PDF_VALUE, "%PDF-1.4".getBytes(StandardCharsets.UTF_8)))
                        .file(products("[{\"name\":\"Coffee\",\"quantity\":1,\"unit\":\"kg\",\"unitPrice\":2.30,\"discountAmount\":2.31}]"))
                        .header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Product discount cannot be greater than quantity multiplied by unit price"));

        mockMvc.perform(multipart("/api/invoice-products")
                        .file(file("receipt.pdf", MediaType.APPLICATION_PDF_VALUE, "%PDF-1.4".getBytes(StandardCharsets.UTF_8)))
                        .file(products("[{\"name\":\"Coffee\",\"quantity\":2,\"unit\":\"kg\",\"unitPrice\":1.25,\"discountAmount\":0.50,\"totalPrice\":2.50}]"))
                        .header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Product total price must equal quantity multiplied by unit price minus discount"));

        assertThat(documentRepository.findAllByUserIdOrderByUploadedAtDescIdDesc(currentUser.getId())).isEmpty();
    }

    @Test
    void invoiceProductUnitMustBelongToCurrentUser() throws Exception {
        unitRepository.save(FinanceUnit.builder()
                .name("box")
                .user(otherUser)
                .build());

        mockMvc.perform(multipart("/api/invoice-products")
                        .file(file("receipt.pdf", MediaType.APPLICATION_PDF_VALUE, "%PDF-1.4".getBytes(StandardCharsets.UTF_8)))
                        .file(products("[{\"name\":\"Coffee\",\"quantity\":1,\"unit\":\"box\",\"unitPrice\":2.30}]"))
                        .header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Product unit must be one of your configured units"));
    }

    @Test
    void userCanDeleteOwnInvoiceProductDocument() throws Exception {
        mockMvc.perform(multipart("/api/invoice-products")
                        .file(file("receipt.webp", "image/webp", "webp bytes".getBytes(StandardCharsets.UTF_8)))
                        .file(products("[{\"name\":\"Bread\",\"quantity\":1,\"unit\":\"un.\",\"unitPrice\":1.20}]"))
                        .header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isCreated());
        Long documentId = documentRepository.findAllByUserIdOrderByUploadedAtDescIdDesc(currentUser.getId()).getFirst().getId();

        mockMvc.perform(delete("/api/invoice-products/{documentId}", documentId)
                        .header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isNoContent());

        assertThat(documentRepository.findById(documentId)).isEmpty();
    }

    @Test
    void unauthenticatedInvoiceProductDocumentAccessIsRejected() throws Exception {
        mockMvc.perform(get("/api/invoice-products"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(multipart("/api/invoice-products")
                        .file(file("receipt.pdf", MediaType.APPLICATION_PDF_VALUE, "%PDF-1.4".getBytes(StandardCharsets.UTF_8)))
                        .file(products("[{\"name\":\"Coffee\"}]")))
                .andExpect(status().isUnauthorized());
    }

    private MockMultipartFile file(String filename, String contentType, byte[] data) {
        return new MockMultipartFile("file", filename, contentType, data);
    }

    private MockMultipartFile products(String json) {
        return new MockMultipartFile("products", "", MediaType.TEXT_PLAIN_VALUE, json.getBytes(StandardCharsets.UTF_8));
    }

    private String bearer(String token) {
        return "Bearer " + token;
    }
}
