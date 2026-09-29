package pt.finances.management.invoice.processing;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public record FiscalExtractionResult(
        String qrRawText,
        String qrStatus,
        String merchantNif,
        String customerNif,
        String documentNumber,
        String documentDate,
        String atcud,
        BigDecimal total,
        BigDecimal vatTotal,
        Map<String, String> fields,
        List<String> warnings
) {
    public FiscalExtractionResult {
        fields = fields == null ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(fields));
        warnings = warnings == null ? List.of() : List.copyOf(warnings);
    }

    public static FiscalExtractionResult empty(String status) {
        return new FiscalExtractionResult(null, status, null, null, null, null, null, null, null, Map.of(), List.of());
    }
}
