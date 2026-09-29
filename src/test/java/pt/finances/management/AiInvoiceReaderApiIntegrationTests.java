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
import pt.finances.management.dto.InvoiceOcrResponseDTO;
import pt.finances.management.entity.User;
import pt.finances.management.exception.InvoiceReaderException;
import pt.finances.management.repository.UserRepository;
import pt.finances.management.security.JwtService;
import pt.finances.management.service.ocr.InvoiceOcrService;

import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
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
    private StubInvoiceOcrService invoiceOcrService;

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
        invoiceOcrService.reset();
    }

    @Test
    void extractsRawOcrTextFromInvoicePdf() throws Exception {
        invoiceOcrService.response = new InvoiceOcrResponseDTO("""
                --- Page 1 ---

                SUPERMERCADO EXEMPLO
                TOTAL 12,50
                """);

        mockMvc.perform(multipart("/api/ai/invoice-reader")
                        .file(file("receipt.pdf", MediaType.APPLICATION_PDF_VALUE, PDF_BYTES))
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.text").value(org.hamcrest.Matchers.containsString("SUPERMERCADO EXEMPLO")))
                .andExpect(jsonPath("$.text").value(org.hamcrest.Matchers.containsString("TOTAL 12,50")));

        assertThat(invoiceOcrService.lastFile.getOriginalFilename()).isEqualTo("receipt.pdf");
    }

    @Test
    void emptyOcrTextResultIsSuccessful() throws Exception {
        invoiceOcrService.response = new InvoiceOcrResponseDTO("");

        mockMvc.perform(multipart("/api/ai/invoice-reader")
                        .file(file("receipt.pdf", MediaType.APPLICATION_PDF_VALUE, PDF_BYTES))
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.text").value(""));
    }

    @Test
    void ocrServiceRejectsInvalidUpload() throws Exception {
        invoiceOcrService.exception = new InvoiceReaderException(org.springframework.http.HttpStatus.BAD_REQUEST,
                "Only PDF invoice files are supported for OCR");

        mockMvc.perform(multipart("/api/ai/invoice-reader")
                        .file(file("receipt.png", MediaType.IMAGE_PNG_VALUE, "not an image".getBytes()))
                        .header("Authorization", bearer(token)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Only PDF invoice files are supported for OCR"));

        invoiceOcrService.reset();
        invoiceOcrService.exception = new InvoiceReaderException(org.springframework.http.HttpStatus.BAD_REQUEST,
                "Choose a PDF invoice to run OCR");
        mockMvc.perform(multipart("/api/ai/invoice-reader")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Choose a PDF invoice to run OCR"));
    }

    @Test
    void ocrFailureReturnsUserFriendlyError() throws Exception {
        invoiceOcrService.exception = new InvoiceReaderException(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE,
                "Tesseract language data is not installed for: por");

        mockMvc.perform(multipart("/api/ai/invoice-reader")
                        .file(file("receipt.pdf", MediaType.APPLICATION_PDF_VALUE, PDF_BYTES))
                        .header("Authorization", bearer(token)))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.message").value("Tesseract language data is not installed for: por"));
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
        StubInvoiceOcrService stubInvoiceOcrService() {
            return new StubInvoiceOcrService();
        }
    }

    static class StubInvoiceOcrService implements InvoiceOcrService {

        InvoiceOcrResponseDTO response = new InvoiceOcrResponseDTO("");
        InvoiceReaderException exception;
        MockMultipartFile lastFile;

        @Override
        public InvoiceOcrResponseDTO extractText(org.springframework.web.multipart.MultipartFile file) {
            if (exception != null) {
                throw exception;
            }
            lastFile = (MockMultipartFile) file;
            return response;
        }

        void reset() {
            response = new InvoiceOcrResponseDTO("");
            exception = null;
            lastFile = null;
        }
    }
}
