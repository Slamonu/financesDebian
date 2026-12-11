package pt.finances.management;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Issue #114: on a phone the sidebar is a top bar whose menu button opens every page in one list. */
class PhoneNavigationPageContractTest {

    private static String read(String path) throws IOException {
        return Files.readString(Path.of(path), StandardCharsets.UTF_8);
    }

    @Test
    void theSidebarHasAMenuButtonThatOpensThePageList() throws IOException {
        assertThat(read("src/main/resources/templates/fragments/home/sidebar.html")).contains(
                "data-sidebar-toggle", "aria-controls=\"sidebarMenu\"", "aria-expanded=\"false\"",
                "id=\"sidebarMenu\"", "data-sidebar-menu", "#{menu.open}", "#{menu.close}",
                "<script th:src=\"@{/js/sidebar-menu.js(v=${appVersion})}\" defer></script>");
    }

    @Test
    void theMenuButtonIsLabelledInBothLanguages() throws IOException {
        assertThat(read("src/main/resources/messages.properties")).contains("menu.open=Open menu", "menu.close=Close menu");
        assertThat(read("src/main/resources/messages_pt.properties")).contains("menu.open=Abrir menu", "menu.close=Fechar menu");
    }

    @Test
    void theMenuScriptIsSavedForOfflinePages() throws IOException {
        assertThat(read("src/main/resources/static/sw.js")).contains("\"/js/sidebar-menu.js\"");
    }

    @Test
    void theStylesheetHasThePhoneMenu() throws IOException {
        assertThat(read("src/main/resources/static/css/styles.css"))
                .contains(".sidebar-menu-toggle", ".sidebar-left.is-menu-open .sidebar-menu", "html.sidebar-menu-open");
    }
}
