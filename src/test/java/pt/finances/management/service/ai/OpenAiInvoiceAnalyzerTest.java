package pt.finances.management.service.ai;

import org.junit.jupiter.api.Test;
import pt.finances.management.exception.InvoiceReaderException;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

class OpenAiInvoiceAnalyzerTest {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    @Test
    void malformedStructuredOutputIsRejectedWithFriendlyException() {
        OpenAiInvoiceAnalyzer analyzer = new OpenAiInvoiceAnalyzer(
                OBJECT_MAPPER,
                mock(HttpClient.class),
                "test-key",
                "gpt-5.6-luna",
                URI.create("https://api.openai.test/v1/responses"),
                Duration.ofSeconds(1)
        );

        String malformedResponse = """
                {
                  "output": [
                    {
                      "content": [
                        {
                          "type": "output_text",
                          "text": "{\\"notItems\\": []}"
                        }
                      ]
                    }
                  ]
                }
                """;

        assertThatThrownBy(() -> analyzer.parseResponse(malformedResponse))
                .isInstanceOf(InvoiceReaderException.class)
                .hasMessage("OpenAI returned malformed invoice analysis data");
    }

    @Test
    void pdfUploadsAreSentAsResponseFileInputs() {
        OpenAiInvoiceAnalyzer analyzer = analyzer();

        Map<String, Object> request = analyzer.buildRequest(new InvoiceFilePayload(
                "receipt.pdf",
                "application/pdf",
                "%PDF-1.7".getBytes()
        ));

        assertThat(OBJECT_MAPPER.writeValueAsString(request))
                .contains("\"type\":\"input_file\"")
                .contains("\"filename\":\"receipt.pdf\"")
                .contains("\"file_data\":\"JVBERi0xLjc=\"")
                .doesNotContain("pdftotext")
                .doesNotContain("pdftoppm")
                .doesNotContain("tesseract");
    }

    @Test
    void imageUploadsRemainVisionInputs() {
        OpenAiInvoiceAnalyzer analyzer = analyzer();

        Map<String, Object> request = analyzer.buildRequest(new InvoiceFilePayload(
                "receipt.png",
                "image/png",
                new byte[]{0x01, 0x02}
        ));

        assertThat(OBJECT_MAPPER.writeValueAsString(request))
                .contains("\"type\":\"input_image\"")
                .contains("\"image_url\":\"data:image/png;base64,AQI=\"");
    }

    private OpenAiInvoiceAnalyzer analyzer() {
        return new OpenAiInvoiceAnalyzer(
                OBJECT_MAPPER,
                mock(HttpClient.class),
                "test-key",
                "gpt-5.6-luna",
                URI.create("https://api.openai.test/v1/responses"),
                Duration.ofSeconds(1)
        );
    }
}
