package pt.finances.management;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class CategoriesPageContractTest {

    private static String read(String path) throws IOException {
        return Files.readString(Path.of(path), StandardCharsets.UTF_8);
    }

    @Test
    void categoryAndUnitRowsAreReadOnlyUntilEditIsClicked() throws IOException {
        String javascript = read("src/main/resources/static/js/categories.js");

        assertThat(javascript).contains(
                "const editingKeys = new Set()",
                "editingKeys.has(categoryKey(category.id))",
                "editingKeys.has(unitKey(unit.id))",
                "data-category-edit",
                "data-category-cancel",
                "data-unit-edit",
                "data-unit-cancel",
                "t(\"recordEdit\", \"Edit\")",
                "t(\"recordCancel\", \"Cancel\")",
                "event.key === \"Escape\""
        );
        assertThat(javascript).contains(
                ": `<span data-category-name-text>",
                ": `<span data-unit-name-text>",
                ": `<button class=\"secondary-action compact-action\" type=\"button\" data-category-edit>",
                ": `<button class=\"secondary-action compact-action\" type=\"button\" data-unit-edit>"
        );
    }

    @Test
    void savingOrCancellingLeavesEditMode() throws IOException {
        String javascript = read("src/main/resources/static/js/categories.js");

        assertThat(javascript).contains(
                "editingKeys.delete(categoryKey(row.dataset.categoryId));",
                "editingKeys.delete(unitKey(row.dataset.unitId));",
                "function stopEditing(key)"
        );
    }

    @Test
    void longCategoryNamesWrapSoActionsStayVisible() throws IOException {
        String template = read("src/main/resources/templates/categories.html");
        String css = read("src/main/resources/static/css/styles.css");
        String javascript = read("src/main/resources/static/js/categories.js");

        assertThat(template.split("<table class=\"reference-table\">", -1)).hasSize(4);
        assertThat(template.split("<th class=\"actions-column\" th:text=\"#\\{categories.actions}\">", -1)).hasSize(4);
        assertThat(javascript.split("<td class=\"actions-column\">", -1)).hasSize(3);
        assertThat(css).contains(
                ".reference-table {\n    table-layout: fixed;\n}",
                ".reference-table th.actions-column {\n    width: 34%;\n}",
                ".reference-table th,\n.reference-table td {\n    white-space: normal;\n    overflow-wrap: break-word;\n}",
                ".reference-table .inline-input {\n    width: 100%;"
        );
    }
}
