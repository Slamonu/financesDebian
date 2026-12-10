package pt.finances.management.benchmark;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Issue #21: the saved purchase invoices, exported from the Pi, are the correct answers for the benchmark. */
class GroundTruthTest {

    private static final String EXPORT = """
            [{"id":7,"sha256":"aa11","filename":"Image_1.pdf","purchaseDate":"2025-08-31","atcud":null,"invoiceTotal":null,
              "vendor":"Mercadona Paços de Ferreira","vendorNif":"514038942",
              "lines":[{"name":"Melancia","quantity":1.0000,"unit":"un.","unitPrice":4.0800,"discount":null,"total":4.08},
                       {"name":"Batata frita","quantity":1.0000,"unit":"un.","unitPrice":1.3000,"discount":null,"total":1.30}]},
             {"id":8,"sha256":"bb22","filename":"Image_2.pdf","purchaseDate":"2025-09-01","atcud":null,"invoiceTotal":null,
              "vendor":null,"vendorNif":null,"lines":null}]
            """;

    private final Map<String, GroundTruthInvoice> invoices = GroundTruth.parse(EXPORT);

    @Test
    void readsTheInvoicesByTheirSha256() {
        assertThat(invoices).containsOnlyKeys("aa11", "bb22");
    }

    @Test
    void readsTheLinesOfAnInvoice() {
        assertThat(invoices.get("aa11").lines()).hasSize(2);
    }

    @Test
    void anInvoiceExportedWithoutLinesHasNone() {
        assertThat(invoices.get("bb22").lines()).isEmpty();
    }

    @Test
    void theCorrectTotalIsTheSumOfTheSavedLines() {
        assertThat(invoices.get("aa11").linesTotal()).isEqualByComparingTo("5.38");
    }
}
