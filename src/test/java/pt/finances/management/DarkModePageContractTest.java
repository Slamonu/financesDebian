package pt.finances.management;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Issue #105: the Theme choice, the script that applies it before the page draws, and the dark colours. */
class DarkModePageContractTest {

    private static String read(String path) throws IOException {
        return Files.readString(Path.of(path), StandardCharsets.UTF_8);
    }

    @Test
    void everyPageLoadsTheThemeScriptBeforeItDraws() throws IOException {
        assertThat(read("src/main/resources/templates/fragments/pwa/head.html"))
                .contains("<script th:src=\"@{/js/theme.js(v=${appVersion})}\"></script>");
        assertThat(read("src/main/resources/static/offline.html")).contains("<script src=\"/js/theme.js\"></script>");
        assertThat(read("src/main/resources/static/sw.js")).contains("\"/js/theme.js\"");
    }

    @Test
    void theSidebarHasTheThemeChoiceInBothLanguages() throws IOException {
        assertThat(read("src/main/resources/templates/fragments/home/sidebar.html")).contains(
                "id=\"appTheme\"", "data-theme-select", "#{app.theme}",
                "value=\"system\"", "value=\"light\"", "value=\"dark\"");
        assertThat(read("src/main/resources/messages.properties"))
                .contains("app.theme=", "theme.system=", "theme.light=", "theme.dark=");
        assertThat(read("src/main/resources/messages_pt.properties"))
                .contains("app.theme=", "theme.system=", "theme.light=", "theme.dark=");
    }

    @Test
    void theThemeScriptSavesTheChoiceAndAdoptsTheUsersTheme() throws IOException {
        assertThat(read("src/main/resources/static/js/theme.js"))
                .contains("prefers-color-scheme: dark", "\"/api/auth/me/theme\"", "finance:themechange", "adoptAccountTheme");
        assertThat(read("src/main/resources/static/js/auth-guard.js")).contains("adoptAccountTheme");
    }

    @Test
    void theStylesheetHasDarkColoursAndTheChartsFollowThem() throws IOException {
        assertThat(read("src/main/resources/static/css/styles.css"))
                .contains(":root {", "html[data-theme=\"dark\"] {", "color-scheme: dark", "--chart-grid");
        assertThat(read("src/main/resources/static/js/chart/chart-white.js"))
                .contains("finance:themechange", "--chart-grid");
    }
}
