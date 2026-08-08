package pt.finances.management.invoice.ocr;

import org.junit.jupiter.api.Test;
import pt.finances.management.invoice.model.EvidenceSource;
import pt.finances.management.invoice.model.TextToken;
import pt.finances.management.invoice.model.VisualLine;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class OcrAttemptScorerTest {

    private final OcrAttemptScorer scorer = new OcrAttemptScorer();

    @Test
    void givesBetterScoreToUsefulReceiptTextWithoutRewritingTokens() {
        OcrAttemptScorer.Score poor = scorer.score(
                "TifAL EUROS 39,0)\n@@@ ///\n",
                List.of(
                        token("TifAL", 0.18),
                        token("EUROS", 0.50),
                        token("39,0)", 0.12),
                        token("@@@", 0.05)
                ),
                List.of(line("TifAL EUROS 39,0)", 0.26))
        );
        OcrAttemptScorer.Score strong = scorer.score(
                "TOTAL EUROS 39,01\nCARTAO BANCARIO 39,01\nATCUD: J6XXHUNC-8813\n",
                List.of(
                        token("TOTAL", 0.94),
                        token("EUROS", 0.96),
                        token("39,01", 0.92),
                        token("CARTAO", 0.91),
                        token("BANCARIO", 0.90),
                        token("39,01", 0.93),
                        token("ATCUD:", 0.89)
                ),
                List.of(line("TOTAL EUROS 39,01", 0.94), line("CARTAO BANCARIO 39,01", 0.91))
        );

        assertThat(strong.qualityScore()).isGreaterThan(poor.qualityScore());
        assertThat(strong.meanConfidence()).isGreaterThan(poor.meanConfidence());
        assertThat(strong.reasons()).contains("PORTUGUESE_RECEIPT_VOCABULARY", "MONEY_PATTERNS");
    }

    private TextToken token(String text, double confidence) {
        return new TextToken("tok-" + text, 1, text, 0.1, 0.1, 0.1, 0.02, confidence, EvidenceSource.OCR);
    }

    private VisualLine line(String text, double confidence) {
        return new VisualLine("line-" + text.hashCode(), 1, text, 0.1, 0.1, 0.8, 0.03, confidence, EvidenceSource.OCR, List.of());
    }
}
