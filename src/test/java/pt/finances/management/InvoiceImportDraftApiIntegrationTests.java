package pt.finances.management;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.multipart.MultipartFile;
import pt.finances.management.dto.InvoiceImportDraftDTO;
import pt.finances.management.dto.InvoiceImportLineItemDraftDTO;
import pt.finances.management.entity.User;
import pt.finances.management.repository.UserRepository;
import pt.finances.management.security.JwtService;
import pt.finances.management.service.InvoiceImportDraftService;

import java.math.BigDecimal;
import java.util.List;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:invoice-import-draft-api")
@AutoConfigureMockMvc
class InvoiceImportDraftApiIntegrationTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JwtService jwtService;

    private String token;

    @BeforeEach
    void setUp() {
        userRepository.deleteAll();
        User user = userRepository.save(User.builder()
                .email("importer@example.com")
                .password("{noop}password")
                .name("Importer User")
                .build());
        token = jwtService.generateToken(user.getEmail());
    }

    @Test
    void authenticatedUserCanCreateReviewFirstImportDraft() throws Exception {
        mockMvc.perform(multipart("/api/invoices/import-draft")
                        .file(new MockMultipartFile("file", "receipt.pdf", MediaType.APPLICATION_PDF_VALUE, "%PDF".getBytes()))
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.originalFilename").value("receipt.pdf"))
                .andExpect(jsonPath("$.merchant").value("Mercado Local"))
                .andExpect(jsonPath("$.total").value(12.30))
                .andExpect(jsonPath("$.reviewRequired").value(true))
                .andExpect(jsonPath("$.lineItems[0].productName").value("Coffee beans"))
                .andExpect(jsonPath("$.lineItems[0].needsReview").value(true))
                .andExpect(jsonPath("$.rawOcrText").value(org.hamcrest.Matchers.containsString("TOTAL 12,30")))
                .andExpect(jsonPath("$.atcud").value("JFBTXRKS-42"))
                .andExpect(jsonPath("$.duplicateOf").doesNotExist());
    }

    @Test
    void unauthenticatedImportDraftAccessIsRejected() throws Exception {
        mockMvc.perform(multipart("/api/invoices/import-draft")
                        .file(new MockMultipartFile("file", "receipt.pdf", MediaType.APPLICATION_PDF_VALUE, "%PDF".getBytes())))
                .andExpect(status().isUnauthorized());
    }

    private String bearer(String token) {
        return "Bearer " + token;
    }

    @TestConfiguration
    static class TestConfig {

        @Bean
        @Primary
        InvoiceImportDraftService invoiceImportDraftService() {
            return new InvoiceImportDraftService(null, null, null, null) {
                @Override
                public InvoiceImportDraftDTO createDraft(MultipartFile file) {
                    return new InvoiceImportDraftDTO(
                            file.getOriginalFilename(),
                            file.getContentType(),
                            "OCR",
                            "Mercado Local",
                            "501234567",
                            null,
                            null,
                            "FT 2026/42",
                            "2026-09-27",
                            null,
                            "EUR",
                            new BigDecimal("10.00"),
                            null,
                            new BigDecimal("2.30"),
                            new BigDecimal("12.30"),
                            new BigDecimal("12.30"),
                            List.of(),
                            List.of(new InvoiceImportLineItemDraftDTO(
                                    "line-1",
                                    "Coffee beans",
                                    null,
                                    new BigDecimal("2"),
                                    "kg",
                                    new BigDecimal("5.00"),
                                    null,
                                    null,
                                    new BigDecimal("10.00"),
                                    new BigDecimal("23"),
                                    0.62,
                                    true,
                                    List.of("Low extraction confidence")
                            )),
                            true,
                            List.of("Review OCR output"),
                            List.of(),
                            List.of(),
                            0.76,
                            "Mercado Local\nTOTAL 12,30",
                            "JFBTXRKS-42",
                            null
                    );
                }
            };
        }
    }
}
