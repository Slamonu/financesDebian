package pt.finances.management.invoice.parser;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class PortugueseDateParser {

    private static final Pattern ISO_DATE_PATTERN = Pattern.compile("\\b(\\d{4}-\\d{2}-\\d{2})\\b");
    private static final Pattern LOCAL_DATE_PATTERN = Pattern.compile("\\b(\\d{1,2})[./-](\\d{1,2})[./-](\\d{2,4})\\b");

    public Optional<String> firstDate(String text) {
        return allDates(text).stream().findFirst();
    }

    public List<String> allDates(String text) {
        String input = text == null ? "" : text;
        List<String> dates = new ArrayList<>();
        Matcher isoMatcher = ISO_DATE_PATTERN.matcher(input);
        while (isoMatcher.find()) {
            dates.add(isoMatcher.group(1));
        }

        Matcher localMatcher = LOCAL_DATE_PATTERN.matcher(input);
        while (localMatcher.find()) {
            int day = Integer.parseInt(localMatcher.group(1));
            int month = Integer.parseInt(localMatcher.group(2));
            int year = Integer.parseInt(localMatcher.group(3));
            if (year < 100) {
                year += 2000;
            }
            try {
                String formatted = LocalDate.of(year, month, day).format(DateTimeFormatter.ISO_LOCAL_DATE);
                if (!dates.contains(formatted)) {
                    dates.add(formatted);
                }
            } catch (RuntimeException ignored) {
                // Keep scanning for a valid date candidate.
            }
        }
        return dates;
    }
}
