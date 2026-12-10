package pt.finances.management.benchmark;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;
import java.util.stream.Collectors;

/** The draft benchmark's report and CSV files, from the score of every receipt (#22). */
final class DraftAccuracyReport {

    private static final int WORST_RECEIPTS = 15;

    private DraftAccuracyReport() {
    }

    static String markdown(List<InvoiceScore> scores, String runId) {
        return markdown(scores, runId, List.of(), Map.of());
    }

    /**
     * @param skipped receipts with no saved purchase invoice for the same file
     * @param failed  receipts the draft couldn't be made for, with the error
     */
    static String markdown(List<InvoiceScore> scores, String runId, List<String> skipped, Map<String, String> failed) {
        StringBuilder out = new StringBuilder();
        out.append("# Import draft benchmark: ").append(runId).append("\n\n");
        out.append(scores.size()).append(" receipts compared with the purchase invoice saved for the same file. ")
                .append("A draft line is found when its total equals a saved line's to the cent; the correct total is ")
                .append("the sum of the saved lines.\n\n");

        out.append("## Overall\n\n| Measure | Result |\n|---|---|\n");
        row(out, "Receipts", String.valueOf(scores.size()));
        row(out, "Perfect receipts (every line found, none made up, total right)", share(count(scores, InvoiceScore::perfect), scores.size()));
        field(out, "Vendor NIF", scores, InvoiceScore::vendorNif);
        field(out, "Date", scores, InvoiceScore::date);
        field(out, "Total", scores, InvoiceScore::total);
        int saved = sum(scores, InvoiceScore::savedLines);
        int found = sum(scores, InvoiceScore::foundLines);
        int extra = sum(scores, InvoiceScore::extraLines);
        row(out, "Lines found", share(found, saved));
        row(out, "Lines made up (draft lines matching no saved line)", share(extra, found + extra));
        row(out, "Found lines with the right quantity", share(sum(scores, InvoiceScore::quantityRight), found));
        row(out, "Found lines with the right unit price", share(sum(scores, InvoiceScore::unitPriceRight), found));
        row(out, "Time per receipt", seconds(scores));

        out.append("\n## By fiscal QR code\n\n| Group | Receipts | Lines found | Total right | Date right | Perfect |\n|---|---|---|---|---|---|\n");
        group(out, "QR code read", scores.stream().filter(InvoiceScore::qrRead).toList());
        group(out, "QR code not read", scores.stream().filter(score -> !score.qrRead()).toList());

        out.append("\n## By store\n\n| Store | Receipts | Lines found | Total right | QR code read | Perfect |\n|---|---|---|---|---|---|\n");
        Map<String, List<InvoiceScore>> byStore = scores.stream()
                .collect(Collectors.groupingBy(InvoiceScore::vendor, LinkedHashMap::new, Collectors.toList()));
        byStore.entrySet().stream()
                .sorted(Map.Entry.<String, List<InvoiceScore>>comparingByValue(Comparator.comparingInt(List::size)).reversed()
                        .thenComparing(Map.Entry.comparingByKey()))
                .forEach(entry -> {
                    List<InvoiceScore> store = entry.getValue();
                    out.append("| ").append(cell(entry.getKey())).append(" | ").append(store.size()).append(" | ")
                            .append(share(sum(store, InvoiceScore::foundLines), sum(store, InvoiceScore::savedLines))).append(" | ")
                            .append(share(count(store, score -> score.total() == FieldResult.RIGHT), store.size())).append(" | ")
                            .append(share(count(store, InvoiceScore::qrRead), store.size())).append(" | ")
                            .append(share(count(store, InvoiceScore::perfect), store.size())).append(" |\n");
                });

        out.append("\n## Receipts with the most missed lines\n\n| Receipt | Store | Lines found | Made up | Total |\n|---|---|---|---|---|\n");
        scores.stream()
                .filter(score -> score.missedLines() > 0)
                .sorted(Comparator.comparingInt(InvoiceScore::missedLines).reversed().thenComparing(InvoiceScore::filename))
                .limit(WORST_RECEIPTS)
                .forEach(score -> out.append("| ").append(cell(score.filename())).append(" | ").append(cell(score.vendor()))
                        .append(" | ").append(score.foundLines()).append(" of ").append(score.savedLines())
                        .append(" | ").append(score.extraLines()).append(" | ").append(score.total()).append(" |\n"));

        if (!skipped.isEmpty()) {
            out.append("\n## Skipped (no purchase invoice saved for the same file)\n\n");
            skipped.forEach(name -> out.append("- ").append(name).append('\n'));
        }
        if (!failed.isEmpty()) {
            out.append("\n## Failed\n\n");
            failed.forEach((name, error) -> out.append("- ").append(name).append(": ").append(error).append('\n'));
        }
        return out.toString();
    }

    static String resultsCsv(List<InvoiceScore> scores) {
        StringBuilder out = new StringBuilder("file,store,qr_read,vendor_nif,date,total,saved_lines,found_lines,extra_lines,"
                + "quantity_right,unit_price_right,perfect,seconds\n");
        for (InvoiceScore score : scores) {
            out.append(csv(score.filename())).append(',').append(csv(score.vendor())).append(',').append(score.qrRead())
                    .append(',').append(score.vendorNif()).append(',').append(score.date()).append(',').append(score.total())
                    .append(',').append(score.savedLines()).append(',').append(score.foundLines()).append(',')
                    .append(score.extraLines()).append(',').append(score.quantityRight()).append(',')
                    .append(score.unitPriceRight()).append(',').append(score.perfect()).append(',')
                    .append(String.format(Locale.ROOT, "%.1f", score.millis() / 1000.0)).append('\n');
        }
        return out.toString();
    }

    static String linesCsv(List<InvoiceScore> scores) {
        StringBuilder out = new StringBuilder("file,store,draft_text,saved_name,total,quantity_right,unit_price_right\n");
        for (InvoiceScore score : scores) {
            for (LinePair pair : score.pairs()) {
                out.append(csv(score.filename())).append(',').append(csv(score.vendor())).append(',')
                        .append(csv(pair.draftText())).append(',').append(csv(pair.savedName())).append(',')
                        .append(pair.total() == null ? "" : pair.total().toPlainString()).append(',')
                        .append(pair.quantityRight()).append(',').append(pair.unitPriceRight()).append('\n');
            }
        }
        return out.toString();
    }

    private static void field(StringBuilder out, String name, List<InvoiceScore> scores, Function<InvoiceScore, FieldResult> field) {
        int scored = count(scores, score -> field.apply(score) != FieldResult.NOT_SCORED);
        row(out, name + " right", share(count(scores, score -> field.apply(score) == FieldResult.RIGHT), scored));
        row(out, name + " wrong", share(count(scores, score -> field.apply(score) == FieldResult.WRONG), scored));
        row(out, name + " missing", share(count(scores, score -> field.apply(score) == FieldResult.MISSING), scored));
    }

    private static void group(StringBuilder out, String name, List<InvoiceScore> scores) {
        out.append("| ").append(name).append(" | ").append(scores.size()).append(" | ")
                .append(share(sum(scores, InvoiceScore::foundLines), sum(scores, InvoiceScore::savedLines))).append(" | ")
                .append(share(count(scores, score -> score.total() == FieldResult.RIGHT), scores.size())).append(" | ")
                .append(share(count(scores, score -> score.date() == FieldResult.RIGHT), count(scores, score -> score.date() != FieldResult.NOT_SCORED))).append(" | ")
                .append(share(count(scores, InvoiceScore::perfect), scores.size())).append(" |\n");
    }

    private static void row(StringBuilder out, String measure, String result) {
        out.append("| ").append(measure).append(" | ").append(result).append(" |\n");
    }

    static String share(int part, int whole) {
        return whole == 0 ? "-" : String.format(Locale.ROOT, "%d of %d (%.1f%%)", part, whole, 100.0 * part / whole);
    }

    private static String seconds(List<InvoiceScore> scores) {
        if (scores.isEmpty()) {
            return "-";
        }
        double average = scores.stream().mapToLong(InvoiceScore::millis).average().orElse(0) / 1000.0;
        double slowest = scores.stream().mapToLong(InvoiceScore::millis).max().orElse(0) / 1000.0;
        return String.format(Locale.ROOT, "%.1f s on average, %.1f s at most", average, slowest);
    }

    private static int count(List<InvoiceScore> scores, Predicate<InvoiceScore> predicate) {
        return (int) scores.stream().filter(predicate).count();
    }

    private static int sum(List<InvoiceScore> scores, ToIntFunction<InvoiceScore> value) {
        return scores.stream().mapToInt(value).sum();
    }

    private static String cell(String text) {
        return text == null ? "" : text.replace("|", "\\|");
    }

    private static String csv(String text) {
        if (text == null) {
            return "";
        }
        return text.matches(".*[,\"\\n\\r].*") || text.contains("\n")
                ? "\"" + text.replace("\"", "\"\"") + "\""
                : text;
    }
}
