package pt.finances.management.conventions;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Counts the assert statements of every test method in one Java test source file.
 *
 * <p>An assert statement is a call to an AssertJ/JUnit assertion entry point ({@code assertThat},
 * {@code assertThatThrownBy}, {@code assertEquals}, ...) or to Mockito's {@code verify}. Asserts inside private
 * helper methods of the same class count for every test that calls the helper, and asserts in
 * {@code @BeforeEach}/{@code @AfterEach} methods count for every test. String literals, text blocks and comments
 * are ignored.</p>
 *
 * <p>Test methods in nested classes (e.g. {@code @Nested}) are counted too. This is a deliberately small parser for
 * this project's test style, not a general Java parser.</p>
 */
public final class AssertionCounter {

    private static final Pattern ASSERT_CALL = Pattern.compile(
            "(?<![\\w$])(assertThat|assertThatThrownBy|assertThatCode|assertThatExceptionOfType"
                    + "|assertThatIllegalArgumentException|assertThatIllegalStateException|assertThatNullPointerException"
                    + "|assertThatNoException|assertEquals|assertNotEquals|assertTrue|assertFalse|assertNull|assertNotNull"
                    + "|assertSame|assertNotSame|assertThrows|assertDoesNotThrow|assertAll|assertArrayEquals"
                    + "|assertIterableEquals|assertLinesMatch|assertInstanceOf|fail|verify|verifyNoInteractions"
                    + "|verifyNoMoreInteractions)\\s*\\(");
    private static final Pattern CALL = Pattern.compile("(?<![\\w$.])([a-zA-Z_$][\\w$]*)\\s*\\(");
    private static final Pattern ANNOTATION = Pattern.compile("@[\\w.]+");
    private static final Set<String> KEYWORDS = Set.of(
            "if", "for", "while", "switch", "catch", "synchronized", "try", "return", "new", "throw", "else", "do");

    private AssertionCounter() {
    }

    /**
     * @return assert count per test method name ({@code @Test} or {@code @ParameterizedTest}), in source order
     */
    public static Map<String, Integer> countPerTest(String source) {
        List<Method> methods = methodsOf(stripLiteralsAndComments(source));
        Map<String, Integer> direct = new HashMap<>();
        Map<String, String> bodies = new HashMap<>();
        for (Method method : methods) {
            bodies.merge(method.name, method.body, (first, second) -> first + "\n" + second);
        }
        bodies.forEach((name, body) -> direct.put(name, countMatches(ASSERT_CALL, body)));

        int lifecycleAsserts = methods.stream()
                .filter(method -> method.annotations.contains("@BeforeEach") || method.annotations.contains("@AfterEach"))
                .mapToInt(method -> total(method.name, bodies, direct, new HashSet<>()))
                .sum();

        Map<String, Integer> result = new LinkedHashMap<>();
        for (Method method : methods) {
            if (method.annotations.contains("@Test") || method.annotations.contains("@ParameterizedTest")) {
                result.put(method.name, total(method.name, bodies, direct, new HashSet<>()) + lifecycleAsserts);
            }
        }
        return result;
    }

    private static int total(String name, Map<String, String> bodies, Map<String, Integer> direct, Set<String> visiting) {
        if (!visiting.add(name)) {
            return 0;
        }
        int count = direct.getOrDefault(name, 0);
        Matcher call = CALL.matcher(bodies.getOrDefault(name, ""));
        while (call.find()) {
            String callee = call.group(1);
            if (!callee.equals(name) && bodies.containsKey(callee) && !KEYWORDS.contains(callee)) {
                count += total(callee, bodies, direct, visiting);
            }
        }
        visiting.remove(name);
        return count;
    }

    private static int countMatches(Pattern pattern, String text) {
        Matcher matcher = pattern.matcher(text);
        int count = 0;
        while (matcher.find()) {
            count++;
        }
        return count;
    }

    /** Methods declared directly in the top-level class (depth 1), with their annotations and bodies. */
    private static List<Method> methodsOf(String code) {
        List<Method> methods = new ArrayList<>();
        int depth = 0;
        int parens = 0;
        int declarationStart = 0;
        for (int index = 0; index < code.length(); index++) {
            char c = code.charAt(index);
            if (c == '(') {
                parens++;
            } else if (c == ')') {
                parens--;
            } else if (c == ';' && depth == 1 && parens == 0) {
                declarationStart = index + 1;
            } else if (c == '{' && parens == 0) {
                if (depth == 1) {
                    int end = matchingBrace(code, index);
                    String header = code.substring(declarationStart, index);
                    String body = code.substring(index + 1, end);
                    if (removeAnnotations(header).matches("(?s).*\\bclass\\b.*")) {
                        // Nested (e.g. @Nested) classes: their tests follow the same rule.
                        methods.addAll(methodsOf("class Nested {" + body + "}"));
                    } else {
                        Method method = method(header, body);
                        if (method != null) {
                            methods.add(method);
                        }
                    }
                    index = end;
                    declarationStart = end + 1;
                    continue;
                }
                depth++;
                if (depth == 1) {
                    declarationStart = index + 1;
                }
            } else if (c == '}' && parens == 0) {
                depth--;
            }
        }
        return methods;
    }

    private static Method method(String header, String body) {
        String withoutAnnotations = removeAnnotations(header);
        if (withoutAnnotations.contains("=") || withoutAnnotations.matches("(?s).*\\b(class|record|enum|interface)\\b.*")) {
            return null;
        }
        Matcher name = Pattern.compile("([a-zA-Z_$][\\w$]*)\\s*\\(").matcher(withoutAnnotations);
        if (!name.find() || KEYWORDS.contains(name.group(1))) {
            return null;
        }
        Set<String> annotations = new HashSet<>();
        Matcher annotation = ANNOTATION.matcher(header);
        while (annotation.find()) {
            String simpleName = annotation.group().substring(annotation.group().lastIndexOf('.') + 1);
            annotations.add(simpleName.startsWith("@") ? simpleName : "@" + simpleName);
        }
        return new Method(name.group(1), annotations, body);
    }

    /** Removes annotations, including their (possibly nested) argument lists. */
    private static String removeAnnotations(String header) {
        StringBuilder result = new StringBuilder();
        int index = 0;
        while (index < header.length()) {
            char c = header.charAt(index);
            if (c != '@') {
                result.append(c);
                index++;
                continue;
            }
            index++;
            while (index < header.length() && (Character.isJavaIdentifierPart(header.charAt(index)) || header.charAt(index) == '.')) {
                index++;
            }
            int lookahead = index;
            while (lookahead < header.length() && Character.isWhitespace(header.charAt(lookahead))) {
                lookahead++;
            }
            if (lookahead < header.length() && header.charAt(lookahead) == '(') {
                int open = 0;
                index = lookahead;
                do {
                    char current = header.charAt(index);
                    if (current == '(') {
                        open++;
                    } else if (current == ')') {
                        open--;
                    }
                    index++;
                } while (open > 0 && index < header.length());
            }
        }
        return result.toString();
    }

    private static int matchingBrace(String code, int open) {
        int depth = 0;
        for (int index = open; index < code.length(); index++) {
            char c = code.charAt(index);
            if (c == '{') {
                depth++;
            } else if (c == '}') {
                depth--;
                if (depth == 0) {
                    return index;
                }
            }
        }
        throw new IllegalArgumentException("Unbalanced braces");
    }

    /** Replaces the content of comments, string/char literals and text blocks with spaces (newlines kept). */
    static String stripLiteralsAndComments(String source) {
        StringBuilder out = new StringBuilder(source.length());
        int index = 0;
        while (index < source.length()) {
            char c = source.charAt(index);
            if (source.startsWith("//", index)) {
                index = blankUntil(source, out, index, source.indexOf('\n', index) < 0 ? source.length() : source.indexOf('\n', index));
            } else if (source.startsWith("/*", index)) {
                int end = source.indexOf("*/", index + 2);
                index = blankUntil(source, out, index, end < 0 ? source.length() : end + 2);
            } else if (source.startsWith("\"\"\"", index)) {
                int end = source.indexOf("\"\"\"", index + 3);
                while (end > 0 && source.charAt(end - 1) == '\\') {
                    end = source.indexOf("\"\"\"", end + 1);
                }
                index = blankUntil(source, out, index, end < 0 ? source.length() : end + 3);
            } else if (c == '"' || c == '\'') {
                int end = index + 1;
                while (end < source.length() && source.charAt(end) != c) {
                    end += source.charAt(end) == '\\' ? 2 : 1;
                }
                index = blankUntil(source, out, index, Math.min(end + 1, source.length()));
            } else {
                out.append(c);
                index++;
            }
        }
        return out.toString();
    }

    private static int blankUntil(String source, StringBuilder out, int from, int to) {
        for (int index = from; index < to; index++) {
            out.append(source.charAt(index) == '\n' ? '\n' : ' ');
        }
        return to;
    }

    private record Method(String name, Set<String> annotations, String body) {
    }
}
