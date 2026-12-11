package pt.finances.management;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Issue #116: after a deploy the installed app showed the new page with the CSS and JS saved from the previous
 * release. Pages now link their CSS and JS with the app version, and the installed app has an Update app button.
 */
class AppUpdatePageContractTest {

    private static final Pattern STATIC_LINK = Pattern.compile("@\\{/(?:css|js)/[^}(]*(?:\\([^)]*\\))?}");
    private static final String VERSIONED = "(v=${appVersion})}";

    private static String read(String path) throws IOException {
        return Files.readString(Path.of(path), StandardCharsets.UTF_8);
    }

    private static List<String> unversionedStaticLinks() throws IOException {
        try (Stream<Path> templates = Files.walk(Path.of("src/main/resources/templates"))) {
            return templates.filter(path -> path.toString().endsWith(".html"))
                    .flatMap(path -> {
                        try {
                            Matcher links = STATIC_LINK.matcher(Files.readString(path, StandardCharsets.UTF_8));
                            return links.results().map(link -> path.getFileName() + ": " + link.group());
                        } catch (IOException error) {
                            throw new IllegalStateException(error);
                        }
                    })
                    .filter(link -> !link.endsWith(VERSIONED))
                    .toList();
        }
    }

    @Test
    void everyTemplateLinksItsCssAndJavaScriptWithTheAppVersion() throws IOException {
        assertThat(unversionedStaticLinks()).isEmpty();
    }

    @Test
    void theSidebarHasAnUpdateAppButtonNextToTheVersion() throws IOException {
        assertThat(read("src/main/resources/templates/fragments/home/sidebar.html")).contains(
                "class=\"brand-version-row\"", "data-pwa-update", "#{pwa.update}", "#{pwa.updateOffline}");
    }

    @Test
    void theUpdateButtonIsLabelledInBothLanguages() throws IOException {
        assertThat(read("src/main/resources/messages.properties"))
                .contains("pwa.update=Update app", "pwa.updateOffline=");
        assertThat(read("src/main/resources/messages_pt.properties"))
                .contains("pwa.update=Atualizar app", "pwa.updateOffline=");
    }

    @Test
    void theInstalledAppScriptChecksTheServerUpdatesAndDropsTheSavedFiles() throws IOException {
        assertThat(read("src/main/resources/static/js/pwa.js")).contains(
                "data-pwa-update", "cache: \"no-store\"", "registration.update()", "controllerchange", ":runtime");
    }

    @Test
    void theServiceWorkerKeepsOneCopyPerFileAndFallsBackToAnyCopyOffline() throws IOException {
        assertThat(read("src/main/resources/static/sw.js"))
                .contains("my-wallet-pwa-v24", "forgetOtherVersions", "ignoreSearch: true");
    }
}
