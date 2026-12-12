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
import pt.finances.management.entity.Vendor;
import pt.finances.management.repository.FinanceUnitRepository;
import pt.finances.management.service.UnitService;
import pt.finances.management.repository.InvoiceProductDocumentRepository;
import pt.finances.management.repository.UserRepository;
import pt.finances.management.repository.VendorRepository;
import pt.finances.management.security.JwtService;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Arrays;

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

    /** PNG signature + bytes: uploads are recognised by their content (#15). */
    private static final byte[] PNG_RECEIPT = {(byte) 0x89, 'P', 'N', 'G', 0x0d, 0x0a, 0x1a, 0x0a, 'p', 'n', 'g'};

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private InvoiceProductDocumentRepository documentRepository;

    @Autowired
    private FinanceUnitRepository unitRepository;

    @Autowired
    private UnitService unitService;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private VendorRepository vendorRepository;

    private static final String PURCHASE_DATE = "2026-04-26";

    private User currentUser;
    private User otherUser;
    private Vendor currentVendor;
    private Vendor otherVendor;
    private String currentUserToken;
    private String otherUserToken;

    @BeforeEach
    void setUp() {
        documentRepository.deleteAll();
        vendorRepository.deleteAllInBatch();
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
        currentVendor = vendorRepository.save(Vendor.builder().name("Mercadona").user(currentUser).build());
        otherVendor = vendorRepository.save(Vendor.builder().name("Continente").user(otherUser).build());
        // Registration gives every user the default units (#53); these users are saved directly.
        unitService.createDefaultUnits(currentUser);
        unitService.createDefaultUnits(otherUser);
        currentUserToken = jwtService.generateToken(currentUser.getEmail());
        otherUserToken = jwtService.generateToken(otherUser.getEmail());
    }

    @Test
    void authenticatedUserStoresInvoiceProductDocumentWithProducts() throws Exception {
        mockMvc.perform(multipart("/api/invoice-products")
                        .param("vendorId", String.valueOf(currentVendor.getId()))
                        .param("purchaseDate", PURCHASE_DATE)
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
                .andExpect(jsonPath("$.vendorId").value(currentVendor.getId()))
                .andExpect(jsonPath("$.vendorName").value("Mercadona"))
                .andExpect(jsonPath("$.purchaseDate").value(PURCHASE_DATE))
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
            assertThat(document.getVendor().getId()).isEqualTo(currentVendor.getId());
            assertThat(document.getPurchaseDate()).isEqualTo(LocalDate.parse(PURCHASE_DATE));
        });
    }

    @Test
    void authenticatedUserListsAndDownloadsOnlyOwnInvoiceProductDocuments() throws Exception {
        mockMvc.perform(multipart("/api/invoice-products")
                        .param("vendorId", String.valueOf(currentVendor.getId()))
                        .param("purchaseDate", PURCHASE_DATE)
                        .file(file("receipt.png", MediaType.IMAGE_PNG_VALUE, PNG_RECEIPT))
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
                .andExpect(content().bytes(PNG_RECEIPT));

        mockMvc.perform(get("/api/invoice-products")
                        .header("Authorization", bearer(otherUserToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));

        mockMvc.perform(get("/api/invoice-products/{documentId}/file", documentId)
                        .header("Authorization", bearer(otherUserToken)))
                .andExpect(status().isNotFound());
    }

    /** Issue #106: a small JPEG of the user's own invoice, cached privately; another account's is a 404. */
    @Test
    void authenticatedUserGetsAThumbnailOfOnlyOwnInvoiceProductDocuments() throws Exception {
        Long documentId = saveReceipt("receipt.png", MediaType.IMAGE_PNG_VALUE, realPng(640, 480));

        byte[] thumbnail = mockMvc.perform(get("/api/invoice-products/{documentId}/thumbnail", documentId)
                        .header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", MediaType.IMAGE_JPEG_VALUE))
                .andExpect(header().string("Cache-Control", "max-age=86400, private"))
                .andReturn().getResponse().getContentAsByteArray();
        BufferedImage image = ImageIO.read(new java.io.ByteArrayInputStream(thumbnail));
        assertThat(image.getWidth()).isEqualTo(320);
        assertThat(image.getHeight()).isEqualTo(240);

        mockMvc.perform(get("/api/invoice-products/{documentId}/thumbnail", documentId)
                        .header("Authorization", bearer(otherUserToken)))
                .andExpect(status().isNotFound());
    }

    @Test
    void invoiceProductDocumentThatIsNotAReadableImageHasNoThumbnail() throws Exception {
        Long documentId = saveReceipt("receipt.png", MediaType.IMAGE_PNG_VALUE, PNG_RECEIPT);

        mockMvc.perform(get("/api/invoice-products/{documentId}/thumbnail", documentId)
                        .header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isNoContent());
    }

    @Test
    void thumbnailOfAMissingInvoiceProductDocumentIsNotFound() throws Exception {
        mockMvc.perform(get("/api/invoice-products/{documentId}/thumbnail", 999_999L)
                        .header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isNotFound());
    }

    @Test
    void invalidInvoiceProductDocumentRequestsAreRejected() throws Exception {
        mockMvc.perform(multipart("/api/invoice-products")
                        .param("vendorId", String.valueOf(currentVendor.getId()))
                        .param("purchaseDate", PURCHASE_DATE)
                        .file(file("receipt.txt", MediaType.TEXT_PLAIN_VALUE, "text".getBytes(StandardCharsets.UTF_8)))
                        .file(products("[{\"name\":\"Coffee\",\"quantity\":1,\"unit\":\"kg\",\"unitPrice\":2.30}]"))
                        .header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isBadRequest());

        mockMvc.perform(multipart("/api/invoice-products")
                        .param("vendorId", String.valueOf(currentVendor.getId()))
                        .param("purchaseDate", PURCHASE_DATE)
                        .file(file("receipt.pdf", MediaType.APPLICATION_PDF_VALUE, "%PDF-1.4".getBytes(StandardCharsets.UTF_8)))
                        .file(products("[]"))
                        .header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isBadRequest());

        mockMvc.perform(multipart("/api/invoice-products")
                        .param("vendorId", String.valueOf(currentVendor.getId()))
                        .param("purchaseDate", PURCHASE_DATE)
                        .file(file("receipt.pdf", MediaType.APPLICATION_PDF_VALUE, "%PDF-1.4".getBytes(StandardCharsets.UTF_8)))
                        .file(products("[{\"name\":\"   \",\"quantity\":1,\"unit\":\"kg\",\"unitPrice\":2.30}]"))
                        .header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isBadRequest());

        mockMvc.perform(multipart("/api/invoice-products")
                        .param("vendorId", String.valueOf(currentVendor.getId()))
                        .param("purchaseDate", PURCHASE_DATE)
                        .file(file("receipt.pdf", MediaType.APPLICATION_PDF_VALUE, "%PDF-1.4".getBytes(StandardCharsets.UTF_8)))
                        .file(products("[{\"name\":\"Coffee\",\"quantity\":1,\"unit\":\"   \",\"unitPrice\":2.30}]"))
                        .header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void invoiceProductQuantityAndUnitPriceAreRequired() throws Exception {
        mockMvc.perform(multipart("/api/invoice-products")
                        .param("vendorId", String.valueOf(currentVendor.getId()))
                        .param("purchaseDate", PURCHASE_DATE)
                        .file(file("receipt.pdf", MediaType.APPLICATION_PDF_VALUE, "%PDF-1.4".getBytes(StandardCharsets.UTF_8)))
                        .file(products("[{\"name\":\"Coffee\",\"unit\":\"kg\",\"unitPrice\":2.30}]"))
                        .header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Product quantity is required"));

        mockMvc.perform(multipart("/api/invoice-products")
                        .param("vendorId", String.valueOf(currentVendor.getId()))
                        .param("purchaseDate", PURCHASE_DATE)
                        .file(file("receipt.pdf", MediaType.APPLICATION_PDF_VALUE, "%PDF-1.4".getBytes(StandardCharsets.UTF_8)))
                        .file(products("[{\"name\":\"Coffee\",\"quantity\":1,\"unit\":\"kg\"}]"))
                        .header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Product unit price is required"));
    }

    @Test
    void invoiceProductTotalPriceMustMatchQuantityMultipliedByUnitPrice() throws Exception {
        mockMvc.perform(multipart("/api/invoice-products")
                        .param("vendorId", String.valueOf(currentVendor.getId()))
                        .param("purchaseDate", PURCHASE_DATE)
                        .file(file("receipt.pdf", MediaType.APPLICATION_PDF_VALUE, "%PDF-1.4".getBytes(StandardCharsets.UTF_8)))
                        .file(products("[{\"name\":\"Coffee\",\"quantity\":2,\"unit\":\"kg\",\"unitPrice\":1.25,\"totalPrice\":2.40}]"))
                        .header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Product total price must equal quantity multiplied by unit price"));
    }

    @Test
    void invoiceProductDiscountIsStoredAndSubtractedFromLineTotal() throws Exception {
        mockMvc.perform(multipart("/api/invoice-products")
                        .param("vendorId", String.valueOf(currentVendor.getId()))
                        .param("purchaseDate", PURCHASE_DATE)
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
                        .param("vendorId", String.valueOf(currentVendor.getId()))
                        .param("purchaseDate", PURCHASE_DATE)
                        .file(file("receipt.pdf", MediaType.APPLICATION_PDF_VALUE, "%PDF-1.4".getBytes(StandardCharsets.UTF_8)))
                        .file(products("[{\"name\":\"Coffee\",\"quantity\":1,\"unit\":\"kg\",\"unitPrice\":2.30,\"discountAmount\":-0.10}]"))
                        .header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Product discount cannot be negative"));

        mockMvc.perform(multipart("/api/invoice-products")
                        .param("vendorId", String.valueOf(currentVendor.getId()))
                        .param("purchaseDate", PURCHASE_DATE)
                        .file(file("receipt.pdf", MediaType.APPLICATION_PDF_VALUE, "%PDF-1.4".getBytes(StandardCharsets.UTF_8)))
                        .file(products("[{\"name\":\"Coffee\",\"quantity\":1,\"unit\":\"kg\",\"unitPrice\":2.30,\"discountAmount\":2.31}]"))
                        .header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Product discount cannot be greater than quantity multiplied by unit price"));

        mockMvc.perform(multipart("/api/invoice-products")
                        .param("vendorId", String.valueOf(currentVendor.getId()))
                        .param("purchaseDate", PURCHASE_DATE)
                        .file(file("receipt.pdf", MediaType.APPLICATION_PDF_VALUE, "%PDF-1.4".getBytes(StandardCharsets.UTF_8)))
                        .file(products("[{\"name\":\"Coffee\",\"quantity\":2,\"unit\":\"kg\",\"unitPrice\":1.25,\"discountAmount\":0.50,\"totalPrice\":2.50}]"))
                        .header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Product total price must equal quantity multiplied by unit price minus discount"));

        assertThat(documentRepository.findAllByUserIdOrderByUploadedAtDescIdDesc(currentUser.getId())).isEmpty();
    }

    @Test
    void vendorAndPurchaseDateAreRequiredAndValidated() throws Exception {
        String products = "[{\"name\":\"Coffee\",\"quantity\":1,\"unit\":\"kg\",\"unitPrice\":2.30}]";

        mockMvc.perform(multipart("/api/invoice-products")
                        .file(file("receipt.pdf", MediaType.APPLICATION_PDF_VALUE, "%PDF-1.4".getBytes(StandardCharsets.UTF_8)))
                        .file(products(products))
                        .param("purchaseDate", PURCHASE_DATE)
                        .header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Vendor is required"));

        mockMvc.perform(multipart("/api/invoice-products")
                        .file(file("receipt.pdf", MediaType.APPLICATION_PDF_VALUE, "%PDF-1.4".getBytes(StandardCharsets.UTF_8)))
                        .file(products(products))
                        .param("vendorId", String.valueOf(otherVendor.getId()))
                        .param("purchaseDate", PURCHASE_DATE)
                        .header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Vendor not found"));

        mockMvc.perform(multipart("/api/invoice-products")
                        .file(file("receipt.pdf", MediaType.APPLICATION_PDF_VALUE, "%PDF-1.4".getBytes(StandardCharsets.UTF_8)))
                        .file(products(products))
                        .param("vendorId", String.valueOf(currentVendor.getId()))
                        .header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Purchase date is required"));

        mockMvc.perform(multipart("/api/invoice-products")
                        .file(file("receipt.pdf", MediaType.APPLICATION_PDF_VALUE, "%PDF-1.4".getBytes(StandardCharsets.UTF_8)))
                        .file(products(products))
                        .param("vendorId", String.valueOf(currentVendor.getId()))
                        .param("purchaseDate", "26/04/2026")
                        .header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Purchase date must be a valid date (YYYY-MM-DD)"));

        mockMvc.perform(multipart("/api/invoice-products")
                        .file(file("receipt.pdf", MediaType.APPLICATION_PDF_VALUE, "%PDF-1.4".getBytes(StandardCharsets.UTF_8)))
                        .file(products(products))
                        .param("vendorId", String.valueOf(currentVendor.getId()))
                        .param("purchaseDate", LocalDate.now().plusDays(2).toString())
                        .header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Purchase date cannot be in the future"));

        assertThat(documentRepository.findAllByUserIdOrderByUploadedAtDescIdDesc(currentUser.getId())).isEmpty();
    }

    @Test
    void invoiceProductUnitMustBelongToCurrentUser() throws Exception {
        unitRepository.save(FinanceUnit.builder()
                .name("box")
                .user(otherUser)
                .build());

        mockMvc.perform(multipart("/api/invoice-products")
                        .param("vendorId", String.valueOf(currentVendor.getId()))
                        .param("purchaseDate", PURCHASE_DATE)
                        .file(file("receipt.pdf", MediaType.APPLICATION_PDF_VALUE, "%PDF-1.4".getBytes(StandardCharsets.UTF_8)))
                        .file(products("[{\"name\":\"Coffee\",\"quantity\":1,\"unit\":\"box\",\"unitPrice\":2.30}]"))
                        .header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Product unit must be one of your configured units"));
    }

    @Test
    void userCanDeleteOwnInvoiceProductDocument() throws Exception {
        mockMvc.perform(multipart("/api/invoice-products")
                        .param("vendorId", String.valueOf(currentVendor.getId()))
                        .param("purchaseDate", PURCHASE_DATE)
                        .file(file("receipt.webp", "image/webp", new byte[]{'R', 'I', 'F', 'F', 0x10, 0, 0, 0, 'W', 'E', 'B', 'P', 'V', 'P', '8', ' '}))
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
                        .param("vendorId", String.valueOf(currentVendor.getId()))
                        .param("purchaseDate", PURCHASE_DATE)
                        .file(file("receipt.pdf", MediaType.APPLICATION_PDF_VALUE, "%PDF-1.4".getBytes(StandardCharsets.UTF_8)))
                        .file(products("[{\"name\":\"Coffee\"}]")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void aReceiptOfSeveralKilobytesIsStored() throws Exception {
        mockMvc.perform(multipart("/api/invoice-products")
                        .param("vendorId", String.valueOf(currentVendor.getId()))
                        .param("purchaseDate", PURCHASE_DATE)
                        .file(file("receipt.png", MediaType.IMAGE_PNG_VALUE, pngOfSize(64 * 1024)))
                        .file(products("""
                                [{"name": "Rice", "quantity": 1, "unit": "kg", "unitPrice": 1.25}]
                                """))
                        .header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isCreated());
    }

    // ---- #17: the same purchase invoice can't be saved twice (INV-PUR-8, INV-PUR-9)

    @Test
    void theSameFileCantBeSavedTwiceInOneAccount() throws Exception {
        saveBread(currentUserToken, currentVendor, "%PDF-1.4 talao 1", null).andExpect(status().isCreated());

        saveBread(currentUserToken, currentVendor, "%PDF-1.4 talao 1", null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("This file was already saved as a purchase invoice (Mercadona, " + PURCHASE_DATE + ")"));

        assertThat(documentRepository.findAllByUserIdOrderByUploadedAtDescIdDesc(currentUser.getId())).hasSize(1);
    }

    @Test
    void anotherAccountCanSaveTheSameFile() throws Exception {
        saveBread(currentUserToken, currentVendor, "%PDF-1.4 talao 1", null).andExpect(status().isCreated());

        saveBread(otherUserToken, otherVendor, "%PDF-1.4 talao 1", null).andExpect(status().isCreated());
    }

    @Test
    void theSameAtcudCantBeSavedTwiceInOneAccount() throws Exception {
        saveBread(currentUserToken, currentVendor, "%PDF-1.4 talao 1", "JFBTXRKS-77").andExpect(status().isCreated());

        saveBread(currentUserToken, currentVendor, "%PDF-1.4 photo of talao 1", " jfbtxrks-77 ")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("A purchase invoice with ATCUD JFBTXRKS-77 was already saved (Mercadona, " + PURCHASE_DATE + ")"));
    }

    @Test
    void theAtcudIsStoredNormalisedWithTheFileFingerprint() throws Exception {
        saveBread(currentUserToken, currentVendor, "%PDF-1.4 talao 1", " jfbtxrks - 77 ").andExpect(status().isCreated());

        assertThat(documentRepository.findAllByUserIdOrderByUploadedAtDescIdDesc(currentUser.getId())).singleElement()
                .satisfies(document -> {
                    assertThat(document.getAtcud()).isEqualTo("JFBTXRKS-77");
                    assertThat(document.getFileSha256()).hasSize(64);
                });
    }

    @Test
    void anAtcudThatDoesNotLookLikeOneIsRejected() throws Exception {
        saveBread(currentUserToken, currentVendor, "%PDF-1.4 talao 1", "ATCUD")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("ATCUD must look like ABCD1234-123"));
    }

    @Test
    void invoicesWithoutAnAtcudDontBlockEachOther() throws Exception {
        saveBread(currentUserToken, currentVendor, "%PDF-1.4 talao 1", null).andExpect(status().isCreated());

        saveBread(currentUserToken, currentVendor, "%PDF-1.4 talao 2", "").andExpect(status().isCreated());
    }

    // ---- #110: the lines add up to the invoice total, unless the difference is confirmed with a note

    @Test
    void linesThatAddUpToTheInvoiceTotalAreSavedWithIt() throws Exception {
        saveBreadWithTotal("1.20", null, null)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.invoiceTotal").value(1.20));
    }

    @Test
    void linesThatDoNotAddUpToTheInvoiceTotalAreRefused() throws Exception {
        saveBreadWithTotal("2.40", null, null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(
                        "The lines add up to 1.20, but the invoice total is 2.40. Fix the lines, or confirm the difference and say why."));
    }

    @Test
    void aRefusedInvoiceIsNotSaved() throws Exception {
        saveBreadWithTotal("2.40", null, null);

        assertThat(documentRepository.findAllByUserIdOrderByUploadedAtDescIdDesc(currentUser.getId())).isEmpty();
    }

    @Test
    void aConfirmedDifferenceIsSavedWithItsNote() throws Exception {
        saveBreadWithTotal("2.40", "true", "Second bread was free")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.totalMismatchNote").value("Second bread was free"));
    }

    @Test
    void aConfirmedDifferenceWithoutANoteIsRefused() throws Exception {
        saveBreadWithTotal("2.40", "true", "")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Say why the lines don't add up to the invoice total"));
    }

    @Test
    void anInvoiceWithoutATotalIsSavedAsBefore() throws Exception {
        saveBread(currentUserToken, currentVendor, "%PDF-1.4 talao 1", null)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.invoiceTotal").doesNotExist());
    }

    @Test
    void theInvoiceTotalAndNoteAreListedWithTheSavedInvoice() throws Exception {
        saveBreadWithTotal("2.40", "true", "Second bread was free").andExpect(status().isCreated());

        mockMvc.perform(get("/api/invoice-products").header("Authorization", bearer(currentUserToken)))
                .andExpect(jsonPath("$[0].invoiceTotal").value(2.40))
                .andExpect(jsonPath("$[0].totalMismatchNote").value("Second bread was free"));
    }

    // ---- #117: a purchase invoice keeps its VAT total (INV-PUR-12)

    @Test
    void aVatTotalIsSavedWithTheInvoice() throws Exception {
        saveBreadWithVat("1.20", "0.07")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.vatTotal").value(0.07));
    }

    @Test
    void aVatTotalAboveTheInvoiceTotalIsRefused() throws Exception {
        saveBreadWithVat("1.20", "2.00")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("VAT total can't be more than the invoice total (1.20)"));
    }

    @Test
    void aNegativeVatTotalIsRefused() throws Exception {
        saveBreadWithVat(null, "-0.07")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("VAT total can't be negative"));
    }

    @Test
    void anInvoiceWithARefusedVatTotalIsNotSaved() throws Exception {
        saveBreadWithVat("1.20", "2.00");

        assertThat(documentRepository.findAllByUserIdOrderByUploadedAtDescIdDesc(currentUser.getId())).isEmpty();
    }

    @Test
    void anInvoiceWithoutAVatTotalHasNone() throws Exception {
        saveBread(currentUserToken, currentVendor, "%PDF-1.4 talao 1", null)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.vatTotal").doesNotExist());
    }

    @Test
    void theVatTotalIsListedWithTheSavedInvoice() throws Exception {
        saveBreadWithVat("1.20", "0.07").andExpect(status().isCreated());

        mockMvc.perform(get("/api/invoice-products").header("Authorization", bearer(currentUserToken)))
                .andExpect(jsonPath("$[0].vatTotal").value(0.07));
    }

    private org.springframework.test.web.servlet.ResultActions saveBreadWithVat(String invoiceTotal, String vatTotal)
            throws Exception {
        var request = multipart("/api/invoice-products")
                .file(file("talao.pdf", MediaType.APPLICATION_PDF_VALUE, "%PDF-1.4 talao 1".getBytes(StandardCharsets.UTF_8)))
                .file(products("[{\"name\":\"Bread\",\"quantity\":1,\"unit\":\"un.\",\"unitPrice\":1.20}]"))
                .param("vendorId", String.valueOf(currentVendor.getId()))
                .param("purchaseDate", PURCHASE_DATE)
                .param("vatTotal", vatTotal)
                .header("Authorization", bearer(currentUserToken));
        if (invoiceTotal != null) {
            request.param("invoiceTotal", invoiceTotal);
        }
        return mockMvc.perform(request);
    }

    private org.springframework.test.web.servlet.ResultActions saveBreadWithTotal(String invoiceTotal, String accept,
                                                                                  String note) throws Exception {
        var request = multipart("/api/invoice-products")
                .file(file("talao.pdf", MediaType.APPLICATION_PDF_VALUE, "%PDF-1.4 talao 1".getBytes(StandardCharsets.UTF_8)))
                .file(products("[{\"name\":\"Bread\",\"quantity\":1,\"unit\":\"un.\",\"unitPrice\":1.20}]"))
                .param("vendorId", String.valueOf(currentVendor.getId()))
                .param("purchaseDate", PURCHASE_DATE)
                .param("invoiceTotal", invoiceTotal)
                .header("Authorization", bearer(currentUserToken));
        if (accept != null) {
            request.param("acceptTotalMismatch", accept);
        }
        if (note != null) {
            request.param("totalMismatchNote", note);
        }
        return mockMvc.perform(request);
    }

    private org.springframework.test.web.servlet.ResultActions saveBread(String token, Vendor vendor, String pdfContent,
                                                                         String atcud) throws Exception {
        var request = multipart("/api/invoice-products")
                .file(file("talao.pdf", MediaType.APPLICATION_PDF_VALUE, pdfContent.getBytes(StandardCharsets.UTF_8)))
                .file(products("[{\"name\":\"Bread\",\"quantity\":1,\"unit\":\"un.\",\"unitPrice\":1.20}]"))
                .param("vendorId", String.valueOf(vendor.getId()))
                .param("purchaseDate", PURCHASE_DATE)
                .header("Authorization", bearer(token));
        if (atcud != null) {
            request.param("atcud", atcud);
        }
        return mockMvc.perform(request);
    }

    private Long saveReceipt(String filename, String contentType, byte[] data) throws Exception {
        mockMvc.perform(multipart("/api/invoice-products")
                        .param("vendorId", String.valueOf(currentVendor.getId()))
                        .param("purchaseDate", PURCHASE_DATE)
                        .file(file(filename, contentType, data))
                        .file(products("[{\"name\":\"Coffee\",\"quantity\":1,\"unit\":\"un.\",\"unitPrice\":1.70}]"))
                        .header("Authorization", bearer(currentUserToken)))
                .andExpect(status().isCreated());
        return documentRepository.findAllByUserIdOrderByUploadedAtDescIdDesc(currentUser.getId()).getFirst().getId();
    }

    private static byte[] realPng(int width, int height) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), "png", output);
        return output.toByteArray();
    }

    /** A PNG signature followed by zeros, so the upload is recognised as an image. */
    private static byte[] pngOfSize(int size) {
        return Arrays.copyOf(PNG_RECEIPT, size);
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
