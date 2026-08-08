package pt.finances.management.invoice.parser;

import pt.finances.management.invoice.model.ReconstructedRow;
import pt.finances.management.invoice.model.VisualLine;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class RowReconstructor {

    private static final Pattern TRANSACTION_START_PATTERN = Pattern.compile("\\b\\d{4}-\\d{2}-\\d{2}\\s+\\d{1,2}:\\d{2}\\b");

    public List<ReconstructedRow> reconstruct(String rawText, List<VisualLine> visualLines) {
        List<RowInput> inputs = new ArrayList<>();
        if (visualLines != null && !visualLines.isEmpty()) {
            visualLines.stream()
                    .sorted(Comparator.comparingInt(VisualLine::page)
                            .thenComparingDouble(VisualLine::y)
                            .thenComparingDouble(VisualLine::x))
                    .forEach(line -> inputs.add(new RowInput(
                            line.page(),
                            line.text(),
                            line.x(),
                            line.y(),
                            line.width(),
                            line.height(),
                            line.sourceConfidence(),
                            line.tokenIds()
                    )));
        } else if (rawText != null) {
            String[] lines = rawText.split("\\R");
            for (int index = 0; index < lines.length; index++) {
                String line = lines[index].strip();
                if (!line.isBlank()) {
                    inputs.add(new RowInput(
                            1,
                            line,
                            0.0,
                            Math.min(1.0, index / (double) Math.max(1, lines.length)),
                            1.0,
                            0.0,
                            1.0,
                            List.of()
                    ));
                }
            }
        }

        List<ReconstructedRow> rows = new ArrayList<>();
        int rowIndex = 1;
        for (RowInput input : inputs) {
            for (String segment : splitDatedTransactionSegments(input.text())) {
                String text = segment.strip();
                if (text.isBlank()) {
                    continue;
                }
                rows.add(new ReconstructedRow(
                        "row-%04d".formatted(rowIndex),
                        input.page(),
                        rowIndex - 1,
                        text,
                        TextNormalizer.normalize(text),
                        input.x(),
                        input.y(),
                        input.width(),
                        input.height(),
                        input.sourceConfidence(),
                        input.tokenIds()
                ));
                rowIndex++;
            }
        }
        return rows;
    }

    private List<String> splitDatedTransactionSegments(String line) {
        Matcher matcher = TRANSACTION_START_PATTERN.matcher(line);
        List<Integer> starts = new ArrayList<>();
        while (matcher.find()) {
            starts.add(matcher.start());
        }
        if (starts.isEmpty()) {
            return List.of(line);
        }

        List<String> segments = new ArrayList<>();
        if (starts.getFirst() > 0) {
            segments.add(line.substring(0, starts.getFirst()));
        }
        for (int index = 0; index < starts.size(); index++) {
            int start = starts.get(index);
            int end = index + 1 < starts.size() ? starts.get(index + 1) : line.length();
            segments.add(line.substring(start, end));
        }
        return segments;
    }

    private record RowInput(
            int page,
            String text,
            double x,
            double y,
            double width,
            double height,
            double sourceConfidence,
            List<String> tokenIds
    ) {
        private RowInput {
            tokenIds = tokenIds == null ? List.of() : List.copyOf(tokenIds);
        }
    }
}
