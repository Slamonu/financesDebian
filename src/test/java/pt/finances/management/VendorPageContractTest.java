package pt.finances.management;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class VendorPageContractTest {

    private static String read(String path) throws IOException {
        return Files.readString(Path.of(path), StandardCharsets.UTF_8);
    }

    @Test
    void vendorsPageManagesVendorsThroughTheApi() throws IOException {
        String template = read("src/main/resources/templates/vendors.html");
        String javascript = read("src/main/resources/static/js/vendors.js");

        assertThat(template).contains(
                "@{/js/vendors.js(v=${appVersion})}",
                "id=\"toggleVendorForm\"",
                "id=\"vendorFormPanel\" hidden",
                "id=\"vendorNif\"",
                "id=\"vendorsTableBody\""
        );
        assertThat(javascript).contains(
                "apiFetch(\"/api/vendors\")",
                "method: \"PUT\"",
                "method: \"DELETE\"",
                "purchaseInvoiceCount"
        );
    }

    @Test
    void vendorsPageIsReachableFromSidebarSecurityAndServiceWorker() throws IOException {
        assertThat(read("src/main/resources/templates/fragments/home/sidebar.html")).contains("@{/vendors}", "#{menu.vendors}");
        assertThat(read("src/main/java/pt/finances/management/config/SecurityConfig.java")).contains("\"/vendors\"", "\"/api/vendors/**\"");
        assertThat(read("src/main/resources/static/sw.js")).contains("\"/vendors\"", "\"/js/vendors.js\"", "my-wallet-pwa-v24");
        assertThat(read("src/main/resources/messages.properties")).contains("menu.vendors=", "vendors.title=");
        assertThat(read("src/main/resources/messages_pt.properties")).contains("menu.vendors=", "vendors.title=");
    }

    @Test
    void vendorRowsAreReadOnlyUntilEditIsClicked() throws IOException {
        String javascript = read("src/main/resources/static/js/vendors.js");

        assertThat(javascript).contains(
                "const editingIds = new Set()",
                "vendorRowHtml(vendor, editingIds.has(String(vendor.id)))",
                "data-vendor-edit-start",
                "data-vendor-cancel",
                "t(\"productEdit\", \"Edit\")",
                "t(\"productCancelEdit\", \"Cancel\")",
                "event.key === \"Escape\""
        );
        String readOnlyRow = javascript.substring(
                javascript.indexOf("if (!editing) {"),
                javascript.indexOf("class=\"is-editing\""));
        assertThat(readOnlyRow).doesNotContain("<input", "data-vendor-save");
    }
}
