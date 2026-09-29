package pt.finances.management.invoice.processing;

import org.springframework.stereotype.Component;
import pt.finances.management.invoice.model.Amounts;
import pt.finances.management.invoice.model.EvidenceSource;
import pt.finances.management.invoice.model.ExtractionMetadata;
import pt.finances.management.invoice.model.InvoiceExtractionResult;
import pt.finances.management.invoice.model.LineItem;
import pt.finances.management.invoice.model.Payment;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
public class InvoiceDraftMapper {

    public InvoiceDraft from(InvoiceExtractionResult extraction,
                             FiscalExtractionResult fiscal,
                             LocalLlmExtractionResponse llmResponse) {
        Amounts amounts = extraction.amounts();
        List<EvidenceSource> textSources = List.of(textEvidenceSource(extraction));
        List<EvidenceSource> qrSource = List.of(EvidenceSource.QR);
        String extractionMethod = extractionMethod(extraction);

        FieldValue<String> merchantName = textField(extraction.merchant() == null ? null : extraction.merchant().name(),
                confidence(extraction.merchant() == null ? 0 : extraction.merchant().confidence()), textSources);
        FieldValue<String> merchantNif = chooseTextOrQr(
                extraction.merchant() == null ? null : extraction.merchant().nif(),
                fiscal.merchantNif(),
                textSources,
                qrSource);
        FieldValue<String> customerNif = chooseTextOrQr(
                extraction.customer() == null ? null : extraction.customer().nif(),
                fiscal.customerNif(),
                textSources,
                qrSource);
        FieldValue<String> invoiceNumber = chooseTextOrQr(
                extraction.document() == null ? null : extraction.document().number(),
                fiscal.documentNumber(),
                textSources,
                qrSource);
        FieldValue<String> atcud = chooseTextOrQr(
                extraction.fiscal() == null ? null : extraction.fiscal().atcud(),
                fiscal.atcud(),
                List.of(EvidenceSource.ATCUD),
                qrSource);
        FieldValue<String> invoiceDate = chooseTextOrQr(
                firstNonBlank(extraction.invoiceDate(), extraction.document() == null ? null : extraction.document().issueDate()),
                fiscal.documentDate(),
                textSources,
                qrSource);

        FieldValue<BigDecimal> subtotal = moneyField(amounts == null ? extraction.subtotal() : firstNonNull(amounts.netTotal(), amounts.subtotal(), extraction.subtotal()), textSources);
        FieldValue<BigDecimal> vatTotal = moneyField(amounts == null ? extraction.taxTotal() : firstNonNull(amounts.taxTotal(), extraction.taxTotal()), textSources);
        FieldValue<BigDecimal> total = chooseMoney(
                amounts == null ? extraction.total() : firstNonNull(amounts.grossTotal(), extraction.total()),
                fiscal.total(),
                textSources,
                qrSource);
        FieldValue<BigDecimal> paid = moneyField(amounts == null ? null : amounts.amountPaid(), textSources);

        List<InvoiceDraftLineItem> lineItems = extraction.lineItems().stream()
                .map(item -> toDraftLine(item, textSources))
                .toList();

        List<String> preprocessing = preprocessing(extraction);
        Map<String, Object> fiscalData = new LinkedHashMap<>();
        fiscalData.put("qrStatus", fiscal.qrStatus());
        fiscalData.put("qrRawText", fiscal.qrRawText());
        fiscalData.put("fields", fiscal.fields());
        fiscalData.put("warnings", fiscal.warnings());

        return new InvoiceDraft(
                merchantName,
                merchantNif,
                textField(extraction.customer() == null ? null : extraction.customer().name(),
                        confidence(extraction.customer() == null ? 0 : extraction.customer().confidence()), textSources),
                customerNif,
                invoiceNumber,
                atcud,
                invoiceDate,
                FieldValue.empty(),
                textField(firstNonBlank(extraction.currency(), extraction.document() == null ? null : extraction.document().currency(), "EUR"),
                        FieldConfidence.MEDIUM, textSources),
                subtotal,
                vatTotal,
                total,
                paid,
                paymentMethod(extraction.payments(), textSources),
                lineItems,
                extraction.rawText(),
                extractionMethod,
                "GENERIC",
                llmResponse.status(),
                preprocessing,
                fiscalData
        );
    }

    private InvoiceDraftLineItem toDraftLine(LineItem item, List<EvidenceSource> sources) {
        return new InvoiceDraftLineItem(
                textField(firstNonBlank(item.displayName(), item.name(), item.rawDescription()), confidence(item.confidence()), sources),
                FieldValue.empty(),
                moneyField(item.quantity(), sources),
                moneyField(item.unitPrice(), sources),
                moneyField(firstNonNull(item.discountAmount()), sources),
                moneyField(item.taxRate(), sources),
                moneyField(item.taxAmount(), sources),
                moneyField(firstNonNull(item.finalAmount(), item.grossAmount(), item.printedLineTotal(), item.netAmount()), sources)
        );
    }

    private FieldValue<String> paymentMethod(List<Payment> payments, List<EvidenceSource> sources) {
        if (payments == null || payments.isEmpty()) {
            return FieldValue.empty();
        }
        Payment payment = payments.getFirst();
        return textField(payment.type(), confidence(payment.confidence()), sources);
    }

    private FieldValue<String> chooseTextOrQr(String textValue,
                                              String qrValue,
                                              List<EvidenceSource> textSources,
                                              List<EvidenceSource> qrSources) {
        if (notBlank(textValue) && notBlank(qrValue)) {
            if (textValue.trim().equalsIgnoreCase(qrValue.trim())) {
                return new FieldValue<>(textValue.trim(), FieldConfidence.HIGH, combine(textSources, qrSources), List.of(), List.of());
            }
            return new FieldValue<>(textValue.trim(), FieldConfidence.MEDIUM, combine(textSources, qrSources), List.of(),
                    List.of("Text and QR values differ: " + textValue + " vs " + qrValue));
        }
        if (notBlank(qrValue)) {
            return new FieldValue<>(qrValue.trim(), FieldConfidence.HIGH, qrSources, List.of(), List.of());
        }
        return textField(textValue, notBlank(textValue) ? FieldConfidence.MEDIUM : FieldConfidence.UNKNOWN, textSources);
    }

    private FieldValue<BigDecimal> chooseMoney(BigDecimal textValue,
                                               BigDecimal qrValue,
                                               List<EvidenceSource> textSources,
                                               List<EvidenceSource> qrSources) {
        if (textValue != null && qrValue != null) {
            if (textValue.compareTo(qrValue) == 0) {
                return new FieldValue<>(textValue, FieldConfidence.HIGH, combine(textSources, qrSources), List.of(), List.of());
            }
            return new FieldValue<>(textValue, FieldConfidence.MEDIUM, combine(textSources, qrSources), List.of(),
                    List.of("Text and QR monetary values differ: " + textValue + " vs " + qrValue));
        }
        if (qrValue != null) {
            return new FieldValue<>(qrValue, FieldConfidence.HIGH, qrSources, List.of(), List.of());
        }
        return moneyField(textValue, textSources);
    }

    private FieldValue<String> textField(String value, FieldConfidence confidence, List<EvidenceSource> sources) {
        if (!notBlank(value)) {
            return FieldValue.empty();
        }
        return new FieldValue<>(value.trim(), confidence, sources, List.of(), List.of());
    }

    private FieldValue<BigDecimal> moneyField(BigDecimal value, List<EvidenceSource> sources) {
        if (value == null) {
            return FieldValue.empty();
        }
        return new FieldValue<>(value, FieldConfidence.MEDIUM, sources, List.of(), List.of());
    }

    private FieldConfidence confidence(double value) {
        if (value >= 0.85) {
            return FieldConfidence.HIGH;
        }
        if (value >= 0.60) {
            return FieldConfidence.MEDIUM;
        }
        if (value > 0) {
            return FieldConfidence.LOW;
        }
        return FieldConfidence.UNKNOWN;
    }

    private EvidenceSource textEvidenceSource(InvoiceExtractionResult extraction) {
        ExtractionMetadata metadata = extraction.extraction();
        if (metadata != null && metadata.sources().stream().anyMatch(source -> source.toUpperCase().contains("PDF_TEXT"))) {
            return EvidenceSource.NATIVE_PDF_TEXT;
        }
        return EvidenceSource.OCR;
    }

    private String extractionMethod(InvoiceExtractionResult extraction) {
        ExtractionMetadata metadata = extraction.extraction();
        if (metadata == null || metadata.sources().isEmpty()) {
            return "UNKNOWN";
        }
        return String.join(",", metadata.sources());
    }

    private List<String> preprocessing(InvoiceExtractionResult extraction) {
        if (extraction.extraction() == null || extraction.extraction().ocr() == null) {
            return List.of();
        }
        return extraction.extraction().ocr().attempts().stream()
                .filter(attempt -> extraction.extraction().ocr().selectedAttempts().contains(attempt.id()))
                .map(attempt -> attempt.preprocessing() + (attempt.cropped() ? "+CROPPED" : ""))
                .distinct()
                .toList();
    }

    private List<EvidenceSource> combine(List<EvidenceSource> left, List<EvidenceSource> right) {
        List<EvidenceSource> result = new ArrayList<>();
        result.addAll(left);
        result.addAll(right);
        return result.stream().distinct().toList();
    }

    @SafeVarargs
    private <T> T firstNonNull(T... values) {
        for (T value : values) {
            if (value != null) {
                return value;
            }
        }
        return null;
    }

    private String firstNonBlank(String... values) {
        for (String value : values) {
            if (notBlank(value)) {
                return value.trim();
            }
        }
        return null;
    }

    private boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }
}
