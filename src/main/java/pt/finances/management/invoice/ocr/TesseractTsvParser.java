package pt.finances.management.invoice.ocr;

import pt.finances.management.invoice.model.EvidenceSource;
import pt.finances.management.invoice.model.PageEvidence;
import pt.finances.management.invoice.model.TextToken;
import pt.finances.management.invoice.model.VisualLine;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

public class TesseractTsvParser {

    public TsvEvidence parse(String tsv) {
        if (tsv == null || tsv.isBlank()) {
            return new TsvEvidence(List.of(), List.of(), List.of());
        }

        Map<Integer, PageDimensions> pages = new LinkedHashMap<>();
        Map<LineKey, List<RawToken>> lineTokens = new LinkedHashMap<>();
        List<TextToken> tokens = new ArrayList<>();

        String[] lines = tsv.split("\\R");
        int tokenIndex = 1;
        for (int i = 1; i < lines.length; i++) {
            String[] columns = lines[i].split("\\t", -1);
            if (columns.length < 12) {
                continue;
            }

            int level = parseInt(columns[0], -1);
            int page = parseInt(columns[1], 1);
            int block = parseInt(columns[2], 0);
            int paragraph = parseInt(columns[3], 0);
            int line = parseInt(columns[4], 0);
            int word = parseInt(columns[5], 0);
            int left = parseInt(columns[6], 0);
            int top = parseInt(columns[7], 0);
            int width = parseInt(columns[8], 0);
            int height = parseInt(columns[9], 0);
            double confidence = parseDouble(columns[10], -1.0);
            String text = columns[11] == null ? "" : columns[11].strip();

            if (level == 1) {
                pages.put(page, new PageDimensions(Math.max(1, width), Math.max(1, height)));
                continue;
            }
            if (level != 5 || text.isBlank()) {
                continue;
            }

            PageDimensions dimensions = pages.getOrDefault(page, new PageDimensions(1, 1));
            String tokenId = "tok-%04d".formatted(tokenIndex++);
            double normalizedConfidence = confidence < 0 ? 0.0 : clamp(confidence / 100.0);
            TextToken token = new TextToken(
                    tokenId,
                    page,
                    text,
                    normalize(left, dimensions.width()),
                    normalize(top, dimensions.height()),
                    normalize(width, dimensions.width()),
                    normalize(height, dimensions.height()),
                    normalizedConfidence,
                    EvidenceSource.OCR
            );
            tokens.add(token);
            lineTokens.computeIfAbsent(new LineKey(page, block, paragraph, line), ignored -> new ArrayList<>())
                    .add(new RawToken(token, left, top, width, height, word));
        }

        List<PageEvidence> pageEvidence = pages.entrySet()
                .stream()
                .map(entry -> new PageEvidence(entry.getKey(), entry.getValue().width(), entry.getValue().height(), EvidenceSource.OCR))
                .toList();
        List<VisualLine> visualLines = visualLines(lineTokens);
        return new TsvEvidence(pageEvidence, tokens, visualLines);
    }

    private List<VisualLine> visualLines(Map<LineKey, List<RawToken>> lineTokens) {
        List<VisualLine> lines = new ArrayList<>();
        int lineIndex = 1;
        for (Map.Entry<LineKey, List<RawToken>> entry : lineTokens.entrySet()) {
            List<RawToken> rawTokens = entry.getValue()
                    .stream()
                    .filter(Objects::nonNull)
                    .sorted(Comparator.comparingInt(RawToken::left).thenComparingInt(RawToken::word))
                    .toList();
            if (rawTokens.isEmpty()) {
                continue;
            }

            double minX = rawTokens.stream().mapToDouble(token -> token.token().x()).min().orElse(0);
            double minY = rawTokens.stream().mapToDouble(token -> token.token().y()).min().orElse(0);
            double maxX = rawTokens.stream().mapToDouble(token -> token.token().x() + token.token().width()).max().orElse(minX);
            double maxY = rawTokens.stream().mapToDouble(token -> token.token().y() + token.token().height()).max().orElse(minY);
            double confidence = rawTokens.stream().mapToDouble(token -> token.token().sourceConfidence()).average().orElse(0);
            String text = rawTokens.stream().map(token -> token.token().text()).reduce((left, right) -> left + " " + right).orElse("");
            List<String> tokenIds = rawTokens.stream().map(token -> token.token().id()).toList();

            lines.add(new VisualLine(
                    "vline-%04d".formatted(lineIndex++),
                    entry.getKey().page(),
                    text.strip(),
                    clamp(minX),
                    clamp(minY),
                    clamp(maxX - minX),
                    clamp(maxY - minY),
                    clamp(confidence),
                    EvidenceSource.OCR,
                    tokenIds
            ));
        }
        return lines;
    }

    private int parseInt(String value, int fallback) {
        try {
            return Integer.parseInt(value);
        } catch (RuntimeException ex) {
            return fallback;
        }
    }

    private double parseDouble(String value, double fallback) {
        try {
            return Double.parseDouble(value);
        } catch (RuntimeException ex) {
            return fallback;
        }
    }

    private double normalize(int value, int denominator) {
        return clamp(value / (double) Math.max(1, denominator));
    }

    private double clamp(double value) {
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            return 0.0;
        }
        return Math.max(0.0, Math.min(1.0, value));
    }

    private record PageDimensions(int width, int height) {
    }

    private record LineKey(int page, int block, int paragraph, int line) {
    }

    private record RawToken(TextToken token, int left, int top, int width, int height, int word) {
    }
}
