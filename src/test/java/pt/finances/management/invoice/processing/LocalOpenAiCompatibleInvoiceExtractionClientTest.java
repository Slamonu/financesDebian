package pt.finances.management.invoice.processing;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.from;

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

        assertThat(response)
                .returns("DISABLED", from(LocalLlmExtractionResponse::status))
                .returns(Optional.empty(), from(LocalLlmExtractionResponse::draft));
    }
}
