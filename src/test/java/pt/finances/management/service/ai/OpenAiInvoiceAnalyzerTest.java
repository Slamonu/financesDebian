package pt.finances.management.service.ai;

import org.junit.jupiter.api.Test;
import pt.finances.management.exception.InvoiceReaderException;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

class OpenAiInvoiceAnalyzerTest {

    @Test
    void malformedStructuredOutputIsRejectedWithFriendlyException() {
        OpenAiInvoiceAnalyzer analyzer = new OpenAiInvoiceAnalyzer(
                new ObjectMapper(),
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
}
