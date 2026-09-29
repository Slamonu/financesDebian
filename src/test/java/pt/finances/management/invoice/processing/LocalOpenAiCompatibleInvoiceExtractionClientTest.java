package pt.finances.management.invoice.processing;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;

class LocalOpenAiCompatibleInvoiceExtractionClientTest {

    @Test
    void disabledClientDoesNotCallLocalModel() {
        LocalOpenAiCompatibleInvoiceExtractionClient client = new LocalOpenAiCompatibleInvoiceExtractionClient(
                new ObjectMapper(),
                false,
                "http://127.0.0.1:1",
                "local",
                1,
                1000
        );

        LocalLlmExtractionResponse response = client.extract(new LocalLlmExtractionContext("text", FiscalExtractionResult.empty("NOT_FOUND"), null));

        assertThat(response.status()).isEqualTo("DISABLED");
        assertThat(response.draft()).isEmpty();
    }
}
