package pt.finances.management.service.ai;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import pt.finances.management.dto.AiInvoiceReaderResponseDTO;
import pt.finances.management.exception.InvoiceReaderException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class OpenAiInvoiceAnalyzer implements InvoiceAnalyzer {

    private static final Logger log = LoggerFactory.getLogger(OpenAiInvoiceAnalyzer.class);
    private static final String DEFAULT_RESPONSES_ENDPOINT = "https://api.openai.com/v1/responses";

    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;
    private final String apiKey;
    private final String model;
    private final URI responsesEndpoint;
    private final Duration timeout;

    @Autowired
    public OpenAiInvoiceAnalyzer(ObjectMapper objectMapper,
                                 @Value("${openai.api-key:}") String apiKey,
                                 @Value("${openai.invoice-model:gpt-5.6-luna}") String model,
                                 @Value("${openai.responses-endpoint:" + DEFAULT_RESPONSES_ENDPOINT + "}") String responsesEndpoint,
                                 @Value("${openai.timeout-seconds:60}") long timeoutSeconds) {
        this(objectMapper, HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(Math.max(1, timeoutSeconds)))
                .build(), apiKey, model, URI.create(responsesEndpoint), Duration.ofSeconds(Math.max(1, timeoutSeconds)));
    }

    OpenAiInvoiceAnalyzer(ObjectMapper objectMapper,
                          HttpClient httpClient,
                          String apiKey,
                          String model,
                          URI responsesEndpoint,
                          Duration timeout) {
        this.objectMapper = objectMapper;
        this.httpClient = httpClient;
        this.apiKey = apiKey;
        this.model = model;
        this.responsesEndpoint = responsesEndpoint;
        this.timeout = timeout;
    }

    @Override
    public AiInvoiceReaderResponseDTO analyze(InvoiceFilePayload file) {
        if (apiKey == null || apiKey.isBlank()) {
            throw new InvoiceReaderException(HttpStatus.SERVICE_UNAVAILABLE, "OpenAI API key is not configured");
        }

        try {
            String requestBody = objectMapper.writeValueAsString(buildRequest(file));
            HttpRequest request = HttpRequest.newBuilder(responsesEndpoint)
                    .timeout(timeout)
                    .header("Authorization", "Bearer " + apiKey)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(requestBody, StandardCharsets.UTF_8))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw mapOpenAiStatus(response.statusCode());
            }
            return parseResponse(response.body());
        } catch (HttpTimeoutException exception) {
            throw new InvoiceReaderException(HttpStatus.GATEWAY_TIMEOUT, "Invoice analysis timed out. Try again in a moment.", exception);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new InvoiceReaderException(HttpStatus.SERVICE_UNAVAILABLE, "Invoice analysis was interrupted", exception);
        } catch (IOException exception) {
            throw new InvoiceReaderException(HttpStatus.SERVICE_UNAVAILABLE, "OpenAI is unavailable. Try again in a moment.", exception);
        }
    }

    Map<String, Object> buildRequest(InvoiceFilePayload file) {
        return orderedMap(
                "model", model,
                "store", false,
                "input", List.of(orderedMap(
                        "role", "user",
                        "content", List.of(
                                orderedMap("type", "input_text", "text", extractionInstructions()),
                                fileInput(file)
                        )
                )),
                "text", orderedMap(
                        "format", orderedMap(
                                "type", "json_schema",
                                "name", "invoice_line_item_extraction",
                                "strict", true,
                                "schema", responseSchema()
                        )
                )
        );
    }

    private Map<String, Object> fileInput(InvoiceFilePayload file) {
        String encodedData = Base64.getEncoder().encodeToString(file.data());
        if ("application/pdf".equals(file.contentType())) {
            return orderedMap(
                    "type", "input_file",
                    "filename", file.filename(),
                    "file_data", encodedData
            );
        }
        String dataUrl = "data:" + file.contentType() + ";base64," + encodedData;
        return orderedMap("type", "input_image", "image_url", dataUrl);
    }

    private String extractionInstructions() {
        return """
                You are an invoice and receipt line-item extractor.
                Inspect the uploaded invoice file and identify actual purchased product or service lines only.
                Preserve descriptions exactly as printed, including abbreviations.
                Do not return store names, addresses, invoice numbers, NIF/VAT numbers, dates, payment methods, subtotal rows, VAT totals, invoice-level discounts, total amounts, change, loyalty information, card information, headers, or footers as products.
                Return fewer items rather than hallucinating. If a field is unclear, use null.
                Amounts are important: do not invent prices, and only derive lineTotal from quantity multiplied by unitPrice when that calculation is obvious.
                If no reliable product lines can be identified, return {"items":[]}.
                """;
    }

    private Map<String, Object> responseSchema() {
        Map<String, Object> nullableNumber = orderedMap("type", List.of("number", "null"));
        Map<String, Object> nullableString = orderedMap("type", List.of("string", "null"));
        return orderedMap(
                "type", "object",
                "additionalProperties", false,
                "required", List.of("items"),
                "properties", orderedMap(
                        "items", orderedMap(
                                "type", "array",
                                "items", orderedMap(
                                        "type", "object",
                                        "additionalProperties", false,
                                        "required", List.of(
                                                "description",
                                                "quantity",
                                                "unitPrice",
                                                "lineTotal",
                                                "vatRate",
                                                "discount",
                                                "productCode",
                                                "confidence"
                                        ),
                                        "properties", orderedMap(
                                                "description", nullableString,
                                                "quantity", nullableNumber,
                                                "unitPrice", nullableNumber,
                                                "lineTotal", nullableNumber,
                                                "vatRate", nullableNumber,
                                                "discount", nullableNumber,
                                                "productCode", nullableString,
                                                "confidence", orderedMap(
                                                        "type", "number",
                                                        "minimum", BigDecimal.ZERO,
                                                        "maximum", BigDecimal.ONE
                                                )
                                        )
                                )
                        )
                )
        );
    }

    AiInvoiceReaderResponseDTO parseResponse(String responseBody) {
        try {
            JsonNode root = objectMapper.readTree(responseBody);
            String outputText = extractOutputText(root);
            if (outputText == null || outputText.isBlank()) {
                throw new InvoiceReaderException(HttpStatus.BAD_GATEWAY, "OpenAI returned an empty invoice analysis response");
            }
            JsonNode structuredOutput = objectMapper.readTree(outputText);
            JsonNode items = structuredOutput.get("items");
            if (items == null || !items.isArray()) {
                throw new InvoiceReaderException(HttpStatus.BAD_GATEWAY, "OpenAI returned malformed invoice analysis data");
            }
            return objectMapper.readValue(outputText, AiInvoiceReaderResponseDTO.class);
        } catch (InvoiceReaderException exception) {
            throw exception;
        } catch (Exception exception) {
            log.warn("Could not parse OpenAI invoice extraction response: {}", exception.getMessage());
            throw new InvoiceReaderException(HttpStatus.BAD_GATEWAY, "OpenAI returned malformed invoice analysis data", exception);
        }
    }

    private String extractOutputText(JsonNode root) {
        JsonNode directOutputText = root.get("output_text");
        if (directOutputText != null && !directOutputText.isNull()) {
            return directOutputText.asString();
        }
        JsonNode output = root.get("output");
        if (output == null || !output.isArray()) {
            return null;
        }
        for (JsonNode outputItem : output) {
            JsonNode content = outputItem.get("content");
            if (content == null || !content.isArray()) {
                continue;
            }
            for (JsonNode contentItem : content) {
                JsonNode type = contentItem.get("type");
                JsonNode text = contentItem.get("text");
                if (type != null && "output_text".equals(type.asString()) && text != null && !text.isNull()) {
                    return text.asString();
                }
            }
        }
        return null;
    }

    private InvoiceReaderException mapOpenAiStatus(int statusCode) {
        log.warn("OpenAI invoice extraction request failed with status {}", statusCode);
        if (statusCode == 401 || statusCode == 403) {
            return new InvoiceReaderException(HttpStatus.SERVICE_UNAVAILABLE, "OpenAI authentication failed. Check the server API key.");
        }
        if (statusCode == 429) {
            return new InvoiceReaderException(HttpStatus.TOO_MANY_REQUESTS, "OpenAI rate limit reached. Try again shortly.");
        }
        if (statusCode == 408 || statusCode == 504) {
            return new InvoiceReaderException(HttpStatus.GATEWAY_TIMEOUT, "Invoice analysis timed out. Try again in a moment.");
        }
        return new InvoiceReaderException(HttpStatus.SERVICE_UNAVAILABLE, "OpenAI is unavailable. Try again in a moment.");
    }

    private Map<String, Object> orderedMap(Object... entries) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int index = 0; index < entries.length; index += 2) {
            map.put((String) entries[index], entries[index + 1]);
        }
        return map;
    }
}
