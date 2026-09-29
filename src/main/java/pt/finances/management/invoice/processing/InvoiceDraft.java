package pt.finances.management.invoice.processing;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public record InvoiceDraft(
        FieldValue<String> merchantName,
        FieldValue<String> merchantNif,
        FieldValue<String> customerName,
        FieldValue<String> customerNif,
        FieldValue<String> invoiceNumber,
        FieldValue<String> atcud,
        FieldValue<String> invoiceDate,
        FieldValue<String> invoiceTime,
        FieldValue<String> currency,
        FieldValue<BigDecimal> subtotal,
        FieldValue<BigDecimal> vatTotal,
        FieldValue<BigDecimal> total,
        FieldValue<BigDecimal> paidAmount,
        FieldValue<String> paymentMethod,
        List<InvoiceDraftLineItem> lineItems,
        String sourceText,
        String textExtractionMethod,
        String merchantTemplate,
        String localLlmStatus,
        List<String> preprocessing,
        Map<String, Object> fiscalData
) {
    public InvoiceDraft {
        merchantName = merchantName == null ? FieldValue.empty() : merchantName;
        merchantNif = merchantNif == null ? FieldValue.empty() : merchantNif;
        customerName = customerName == null ? FieldValue.empty() : customerName;
        customerNif = customerNif == null ? FieldValue.empty() : customerNif;
        invoiceNumber = invoiceNumber == null ? FieldValue.empty() : invoiceNumber;
        atcud = atcud == null ? FieldValue.empty() : atcud;
        invoiceDate = invoiceDate == null ? FieldValue.empty() : invoiceDate;
        invoiceTime = invoiceTime == null ? FieldValue.empty() : invoiceTime;
        currency = currency == null ? FieldValue.empty() : currency;
        subtotal = subtotal == null ? FieldValue.empty() : subtotal;
        vatTotal = vatTotal == null ? FieldValue.empty() : vatTotal;
        total = total == null ? FieldValue.empty() : total;
        paidAmount = paidAmount == null ? FieldValue.empty() : paidAmount;
        paymentMethod = paymentMethod == null ? FieldValue.empty() : paymentMethod;
        lineItems = lineItems == null ? List.of() : List.copyOf(lineItems);
        preprocessing = preprocessing == null ? List.of() : List.copyOf(preprocessing);
        fiscalData = fiscalData == null ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(fiscalData));
    }
}
