package pt.finances.management;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * #96: the login page's Try the demo button, shown only when the demo is on, signs in through /api/auth/demo.
 */
class DemoAccountPageContractTest {

    private static String read(String path) throws IOException {
        return Files.readString(Path.of(path), StandardCharsets.UTF_8);
    }

    @Test
    void loginPageOffersTheDemoOnlyWhenItIsOn() throws IOException {
        assertThat(read("src/main/resources/templates/login.html")).contains(
                "th:if=\"${demoEnabled}\"",
                "id=\"tryDemo\"",
                "#{auth.tryDemo}",
                "#{auth.demoHint}"
        );
    }

    @Test
    void tryTheDemoSignsInThroughThePublicDemoEndpoint() throws IOException {
        assertThat(read("src/main/resources/static/js/auth-page.js")).contains("tryDemo", "\"/api/auth/demo\"");
        assertThat(read("src/main/java/pt/finances/management/config/SecurityConfig.java")).contains("\"/api/auth/demo\"");
    }

    @Test
    void theDemoTextsExistInBothLanguages() throws IOException {
        assertThat(read("src/main/resources/messages.properties")).contains("auth.tryDemo=", "auth.demoHint=");
        assertThat(read("src/main/resources/messages_pt.properties")).contains("auth.tryDemo=", "auth.demoHint=");
    }
}
