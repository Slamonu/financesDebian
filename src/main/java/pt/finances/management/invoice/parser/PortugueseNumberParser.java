package pt.finances.management.invoice.parser;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class PortugueseNumberParser {

    public static final Pattern MONEY_PATTERN = Pattern.compile(
            "(?<![\\p{Alnum}])([+-]?(?:\\d{1,3}(?:[ .]\\d{3})+|\\d{1,8})[,.]\\d{2})(?!\\d)"
    );
    public static final Pattern DECIMAL_PATTERN = Pattern.compile(
            "(?<![\\p{Alnum}])([+-]?(?:\\d{1,3}(?:[ .]\\d{3})+|\\d{1,8})(?:[,.]\\d{1,4})?)(?![\\p{Alnum}])"
    );

    public Optional<BigDecimal> parseMoney(String value) {
        return parseDecimal(value).map(amount -> amount.setScale(2, RoundingMode.HALF_UP));
    }

    public Optional<BigDecimal> parseDecimal(String value) {
        if (value == null || value.isBlank()) {
            return Optional.empty();
        }
        String sanitized = value
                .replace("€", "")
                .replace("EUR", "")
                .replace("eur", "")
                .replaceAll("\\s+", "")
                .strip();
        if (sanitized.isBlank()) {
            return Optional.empty();
        }

        int comma = sanitized.lastIndexOf(',');
        int dot = sanitized.lastIndexOf('.');
        char decimalSeparator = decimalSeparator(sanitized, comma, dot);
        String normalized;
        if (decimalSeparator == ',') {
            normalized = sanitized.replace(".", "").replace(',', '.');
        } else if (decimalSeparator == '.') {
            normalized = sanitized.replace(",", "");
        } else {
            normalized = sanitized.replace(".", "").replace(",", "");
        }

        try {
            return Optional.of(new BigDecimal(normalized));
        } catch (NumberFormatException ex) {
            return Optional.empty();
        }
    }

    public List<BigDecimal> moneyValues(String text) {
        Matcher matcher = MONEY_PATTERN.matcher(text == null ? "" : text);
        List<BigDecimal> values = new ArrayList<>();
        while (matcher.find()) {
            parseMoney(matcher.group(1)).ifPresent(values::add);
        }
        return values;
    }

    public List<BigDecimal> decimalValues(String text) {
        Matcher matcher = DECIMAL_PATTERN.matcher(text == null ? "" : text);
        List<BigDecimal> values = new ArrayList<>();
        while (matcher.find()) {
            parseDecimal(matcher.group(1)).ifPresent(values::add);
        }
        return values;
    }

    private char decimalSeparator(String value, int comma, int dot) {
        if (comma >= 0 && dot >= 0) {
            return comma > dot ? ',' : '.';
        }
        if (comma >= 0) {
            return ',';
        }
        if (dot >= 0) {
            int decimals = value.length() - dot - 1;
            if (decimals == 3 && dot > 0 && value.substring(0, dot).length() <= 3) {
                return 0;
            }
            return '.';
        }
        return 0;
    }
}
