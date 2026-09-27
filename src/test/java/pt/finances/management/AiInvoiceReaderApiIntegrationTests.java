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
import pt.finances.management.dto.AiInvoiceLineItemDTO;
import pt.finances.management.dto.AiInvoiceReaderResponseDTO;
import pt.finances.management.entity.User;
import pt.finances.management.exception.InvoiceReaderException;
import pt.finances.management.repository.UserRepository;
import pt.finances.management.security.JwtService;
import pt.finances.management.service.ai.InvoiceFilePayload;
import pt.finances.management.service.ai.InvoiceAnalyzer;

import java.math.BigDecimal;
import java.util.Base64;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:ai-invoice-reader-api")
@AutoConfigureMockMvc
class AiInvoiceReaderApiIntegrationTests {

    private static final byte[] PNG_BYTES = Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+/p9sAAAAASUVORK5CYII="
    );
    private static final byte[] PDF_BYTES = "%PDF-1.7\n1 0 obj\n<<>>\nendobj\n%%EOF".getBytes();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private StubInvoiceAnalyzer invoiceAnalyzer;

    private String token;

    @BeforeEach
    void setUp() {
        userRepository.deleteAll();
        User user = userRepository.save(User.builder()
                .email("reader@example.com")
                .password("{noop}password")
                .name("Reader User")
                .build());
        token = jwtService.generateToken(user.getEmail());
        invoiceAnalyzer.reset();
    }

    @Test
    void analyzesInvoiceImageWithMultipleProducts() throws Exception {
        invoiceAnalyzer.response = new AiInvoiceReaderResponseDTO(List.of(
                new AiInvoiceLineItemDTO("LEITE MG UHT", bd("2"), bd("0.89"), bd("1.78"), bd("6"), null, null, bd("0.95")),
                new AiInvoiceLineItemDTO("ARROZ AGULH 1KG", bd("1"), bd("1.29"), bd("1.29"), null, null, "A123", bd("0.91"))
        ));

        mockMvc.perform(multipart("/api/ai/invoice-reader")
                        .file(file("receipt.png", MediaType.IMAGE_PNG_VALUE, PNG_BYTES))
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(2)))
                .andExpect(jsonPath("$.items[0].description").value("LEITE MG UHT"))
                .andExpect(jsonPath("$.items[0].quantity").value(2))
                .andExpect(jsonPath("$.items[0].unitPrice").value(0.89))
                .andExpect(jsonPath("$.items[0].lineTotal").value(1.78))
                        .andExpect(jsonPath("$.items[1].description").value("ARROZ AGULH 1KG"))
                .andExpect(jsonPath("$.items[1].productCode").value("A123"));
    }

    @Test
    void analyzesInvoicePdfThroughExternalAnalyzer() throws Exception {
        invoiceAnalyzer.response = new AiInvoiceReaderResponseDTO(List.of(
                new AiInvoiceLineItemDTO("SERVICO", bd("1"), bd("12.50"), null, null, null, null, bd("0.88"))
        ));

        mockMvc.perform(multipart("/api/ai/invoice-reader")
                        .file(file("receipt.pdf", MediaType.APPLICATION_PDF_VALUE, PDF_BYTES))
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].description").value("SERVICO"))
                .andExpect(jsonPath("$.items[0].lineTotal").value(12.50));

        assertThat(invoiceAnalyzer.lastPayload.contentType()).isEqualTo(MediaType.APPLICATION_PDF_VALUE);
        assertThat(invoiceAnalyzer.lastPayload.filename()).isEqualTo("receipt.pdf");
        assertThat(invoiceAnalyzer.lastPayload.data()).isEqualTo(PDF_BYTES);
    }

    @Test
    void emptyProductResultIsSuccessful() throws Exception {
        invoiceAnalyzer.response = new AiInvoiceReaderResponseDTO(List.of());

        mockMvc.perform(multipart("/api/ai/invoice-reader")
                        .file(file("receipt.png", MediaType.IMAGE_PNG_VALUE, PNG_BYTES))
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(0)));
    }

    @Test
    void invalidUploadIsRejectedBeforeAnalyzerRuns() throws Exception {
        mockMvc.perform(multipart("/api/ai/invoice-reader")
                        .file(file("receipt.png", MediaType.IMAGE_PNG_VALUE, "not an image".getBytes()))
                        .header("Authorization", bearer(token)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Only PDF, JPEG, PNG, and WebP invoice files are supported"));

        mockMvc.perform(multipart("/api/ai/invoice-reader")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void aiApiFailureReturnsUserFriendlyError() throws Exception {
        invoiceAnalyzer.exception = new InvoiceReaderException(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE,
                "OpenAI is unavailable. Try again in a moment.");

        mockMvc.perform(multipart("/api/ai/invoice-reader")
                        .file(file("receipt.png", MediaType.IMAGE_PNG_VALUE, PNG_BYTES))
                        .header("Authorization", bearer(token)))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.message").value("OpenAI is unavailable. Try again in a moment."));
    }

    private BigDecimal bd(String value) {
        return new BigDecimal(value);
    }

    private MockMultipartFile file(String filename, String contentType, byte[] data) {
        return new MockMultipartFile("file", filename, contentType, data);
    }

    private String bearer(String token) {
        return "Bearer " + token;
    }

    @TestConfiguration
    static class TestConfig {

        @Bean
        @Primary
        StubInvoiceAnalyzer stubInvoiceAnalyzer() {
            return new StubInvoiceAnalyzer();
        }
    }

    static class StubInvoiceAnalyzer implements InvoiceAnalyzer {

        AiInvoiceReaderResponseDTO response = new AiInvoiceReaderResponseDTO(List.of());
        InvoiceReaderException exception;
        InvoiceFilePayload lastPayload;

        @Override
        public AiInvoiceReaderResponseDTO analyze(InvoiceFilePayload file) {
            if (exception != null) {
                throw exception;
            }
            lastPayload = file;
            return response;
        }

        void reset() {
            response = new AiInvoiceReaderResponseDTO(List.of());
            exception = null;
            lastPayload = null;
        }
    }
}
