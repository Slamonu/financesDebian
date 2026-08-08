package pt.finances.management.invoice.parser;

import org.junit.jupiter.api.Test;
import pt.finances.management.invoice.model.ReconstructedRow;
import pt.finances.management.invoice.model.RowClassification;
import pt.finances.management.invoice.model.RowRole;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

class RowRoleClassifierTest {

    private final RowReconstructor reconstructor = new RowReconstructor();
    private final RowRoleClassifier classifier = new RowRoleClassifier(new PortugueseNumberParser(), RowScoringConfig.defaults());

    @Test
    void classifiesKnownNonProductRowsBeforeItemExtraction() {
        String text = """
                Descricao Qtd Preco Valor
                Gasóleo Simples 31,22 litros 1,570 49,04
                IVA 23% Base tributável 39,87 Valor do IVA 9,17
                TOTAL EUROS 49,04
                CARTÃO BANCÁRIO VISA **** 1234 49,04
                ATCUD: ABCD1234-12345
                Processado por programa certificado n.º 9999/AT
                Energia fóssil e renovável em Euro/Litro
                """;

        List<ReconstructedRow> rows = reconstructor.reconstruct(text, List.of());
        Map<String, RowClassification> classifications = classifier.classify(rows)
                .stream()
                .collect(Collectors.toMap(RowClassification::rowId, Function.identity()));

        assertRole(rows, classifications, "Gasóleo", RowRole.ITEM);
        assertRole(rows, classifications, "IVA 23%", RowRole.TAX_SUMMARY);
        assertRole(rows, classifications, "TOTAL", RowRole.TOTAL);
        assertRole(rows, classifications, "CARTÃO", RowRole.PAYMENT);
        assertRole(rows, classifications, "ATCUD", RowRole.FISCAL_METADATA);
        assertRole(rows, classifications, "certificado", RowRole.FISCAL_METADATA);
        assertRole(rows, classifications, "Energia", RowRole.FUEL_METADATA);
    }

    private void assertRole(List<ReconstructedRow> rows,
                            Map<String, RowClassification> classifications,
                            String text,
                            RowRole role) {
        ReconstructedRow row = rows.stream()
                .filter(candidate -> candidate.rawText().contains(text))
                .findFirst()
                .orElseThrow();
        assertThat(classifications.get(row.id()).role()).isEqualTo(role);
    }
}
