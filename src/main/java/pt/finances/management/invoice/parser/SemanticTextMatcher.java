package pt.finances.management.invoice.parser;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class SemanticTextMatcher {

    private static final Pattern TOKEN_PATTERN = Pattern.compile("[\\p{L}\\p{N}]+");

    private SemanticTextMatcher() {
    }

    static Optional<SemanticMatch> bestTokenMatch(String text, Collection<String> expectedTerms, double minimumScore) {
        List<String> tokens = tokens(text);
        return expectedTerms.stream()
                .flatMap(expected -> tokens.stream().map(token -> match(expected, token)))
                .filter(match -> match.score() >= minimumScore)
                .max(Comparator.comparingDouble(SemanticMatch::score));
    }

    static List<String> tokens(String text) {
        Matcher matcher = TOKEN_PATTERN.matcher(TextNormalizer.normalize(text));
        List<String> tokens = new ArrayList<>();
        while (matcher.find()) {
            tokens.add(matcher.group());
        }
        return tokens;
    }

    static boolean containsExactToken(String text, String expected) {
        return tokens(text).stream().anyMatch(token -> token.equals(expected));
    }

    private static SemanticMatch match(String expected, String observed) {
        String normalizedExpected = TextNormalizer.normalize(expected).replaceAll("\\s+", "");
        String normalizedObserved = TextNormalizer.normalize(observed).replaceAll("\\s+", "");
        if (normalizedExpected.isBlank() || normalizedObserved.isBlank()) {
            return new SemanticMatch(expected, observed, 0.0, "BLANK_TOKEN");
        }
        if (normalizedExpected.equals(normalizedObserved)) {
            return new SemanticMatch(expected, observed, 1.0, "EXACT_TOKEN");
        }
        if (Math.abs(normalizedExpected.length() - normalizedObserved.length()) > 3) {
            return new SemanticMatch(expected, observed, 0.0, "TOKEN_LENGTH_DISTANCE");
        }
        int distance = levenshtein(normalizedExpected, normalizedObserved);
        double score = 1.0 - distance / (double) Math.max(normalizedExpected.length(), normalizedObserved.length());
        return new SemanticMatch(expected, observed, round(score), "LEVENSHTEIN_TOKEN");
    }

    private static int levenshtein(String left, String right) {
        int[] previous = new int[right.length() + 1];
        int[] current = new int[right.length() + 1];
        for (int j = 0; j <= right.length(); j++) {
            previous[j] = j;
        }
        for (int i = 1; i <= left.length(); i++) {
            current[0] = i;
            for (int j = 1; j <= right.length(); j++) {
                int substitutionCost = left.charAt(i - 1) == right.charAt(j - 1) ? 0 : 1;
                current[j] = Math.min(
                        Math.min(current[j - 1] + 1, previous[j] + 1),
                        previous[j - 1] + substitutionCost
                );
            }
            int[] swap = previous;
            previous = current;
            current = swap;
        }
        return previous[right.length()];
    }

    private static double round(double value) {
        return BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).doubleValue();
    }

    record SemanticMatch(String expectedTerm, String observedText, double score, String reason) {
        String signal(String prefix) {
            return String.format(Locale.ROOT, "%s(expected=%s,observed=%s,score=%.2f,reason=%s)",
                    prefix,
                    expectedTerm,
                    observedText,
                    score,
                    reason
            );
        }
    }
}
