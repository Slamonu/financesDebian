package pt.finances.management.conventions;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;

/**
 * Project convention (#78): every unit test has exactly one assert statement.
 *
 * <p>Unit tests are the plain JUnit/Mockito tests: classes without a Spring test context
 * ({@code @SpringBootTest}, {@code @DataJpaTest}, {@code @WebMvcTest}) and that are not page contract tests
 * ({@code *ContractTest}). Integration, contract and browser tests check whole flows and may assert more.</p>
 */
class UnitTestAssertionConventionTest {

    private static final Path TEST_SOURCES = Path.of("src/test/java");
    private static final List<String> NOT_UNIT_TEST_MARKERS = List.of("@SpringBootTest", "@DataJpaTest", "@WebMvcTest");

    @Test
    void everyUnitTestHasExactlyOneAssertStatement() throws IOException {
        List<String> violations;
        try (Stream<Path> files = Files.walk(TEST_SOURCES)) {
            violations = files
                    .filter(path -> path.toString().endsWith(".java"))
                    .filter(UnitTestAssertionConventionTest::isUnitTestClass)
                    .flatMap(path -> AssertionCounter.countPerTest(read(path)).entrySet().stream()
                            .filter(test -> test.getValue() != 1)
                            .map(test -> "%s#%s has %d assert statements".formatted(
                                    TEST_SOURCES.relativize(path), test.getKey(), test.getValue())))
                    .sorted()
                    .toList();
        }

        assertThat(violations).isEmpty();
    }

    @Test
    void counterIgnoresTextAndCountsAssertsInHelpersNestedClassesAndLifecycleMethods() {
        String source = """
                class SampleTest {
                    private final Service service = new Service();

                    @BeforeEach
                    void setUp() {
                        service.start();
                    }

                    @Test
                    void oneChainedStatement() {
                        assertThatThrownBy(() -> service.run("assertThat(x)")).isInstanceOf(X.class).hasMessage("y");
                    }

                    @ParameterizedTest(name = "{0}")
                    @CsvSource({"a, 1", "b, 2"})
                    void parameterizedWithHelper(String input, int expected) {
                        // assertThat(commented) does not count
                        assertRejected(input);
                    }

                    @Test
                    void twoStatements() {
                        assertThat(service.total()).isEqualTo(2);
                        verify(repository).save(any());
                    }

                    @Test
                    void nestedInsideSatisfies() {
                        assertThat(service.result()).satisfies(result -> assertThat(result.name()).isEqualTo("{"));
                    }

                    @Test
                    void none() {
                        service.run(\"""
                                assertThat(inside a text block)
                                \""");
                    }

                    private void assertRejected(String input) {
                        assertThatThrownBy(() -> service.run(input)).isInstanceOf(IllegalArgumentException.class);
                    }

                    @Nested
                    class WhenEmpty {
                        @Test
                        void nestedTestWithTwoAsserts() {
                            assertThat(service.total()).isZero();
                            assertThat(service.items()).isEmpty();
                        }
                    }
                }
                """;

        assertThat(AssertionCounter.countPerTest(source)).containsExactly(
                entry("oneChainedStatement", 1),
                entry("parameterizedWithHelper", 1),
                entry("twoStatements", 2),
                entry("nestedInsideSatisfies", 2),
                entry("none", 0),
                entry("nestedTestWithTwoAsserts", 2)
        );
    }

    private static boolean isUnitTestClass(Path path) {
        String fileName = path.getFileName().toString();
        if (fileName.endsWith("ContractTest.java")) {
            return false;
        }
        String code = AssertionCounter.stripLiteralsAndComments(read(path));
        return (code.contains("@Test") || code.contains("@ParameterizedTest"))
                && NOT_UNIT_TEST_MARKERS.stream().noneMatch(code::contains);
    }

    private static String read(Path path) {
        try {
            return Files.readString(path, StandardCharsets.UTF_8);
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }
}
