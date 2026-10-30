package pt.finances.management.invoice.parser;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import pt.finances.management.invoice.model.ReconstructedRow;
import pt.finances.management.invoice.model.RowClassification;
import pt.finances.management.invoice.model.RowRole;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

class RowRoleClassifierTest {

    private static final String FUEL_RECEIPT = """
            Descricao Qtd Preco Valor
            Gasóleo Simples 31,22 litros 1,570 49,04
            IVA 23% Base tributável 39,87 Valor do IVA 9,17
            TOTAL EUROS 49,04
            CARTÃO BANCÁRIO VISA **** 1234 49,04
            ATCUD: ABCD1234-12345
            Processado por programa certificado n.º 9999/AT
            Energia fóssil e renovável em Euro/Litro
            """;

    private final RowReconstructor reconstructor = new RowReconstructor();
    private final RowRoleClassifier classifier = new RowRoleClassifier(new PortugueseNumberParser(), RowScoringConfig.defaults());

    @ParameterizedTest(name = "row containing \"{0}\" -> {1}")
    @CsvSource({
            "Gasóleo, ITEM",
            "IVA 23%, TAX_SUMMARY",
            "TOTAL, TOTAL",
            "CARTÃO, PAYMENT",
            "ATCUD, FISCAL_METADATA",
            "certificado, FISCAL_METADATA",
            "Energia, FUEL_METADATA"
    })
    void classifiesKnownNonProductRowsBeforeItemExtraction(String text, RowRole role) {
        assertThat(roleOfFirstRowContaining(text)).isEqualTo(role);
    }

    private RowRole roleOfFirstRowContaining(String text) {
        List<ReconstructedRow> rows = reconstructor.reconstruct(FUEL_RECEIPT, List.of());
        Map<String, RowClassification> classifications = classifier.classify(rows)
                .stream()
                .collect(Collectors.toMap(RowClassification::rowId, Function.identity()));
        ReconstructedRow row = rows.stream()
                .filter(candidate -> candidate.rawText().contains(text))
                .findFirst()
                .orElseThrow();
        return classifications.get(row.id()).role();
    }
}
