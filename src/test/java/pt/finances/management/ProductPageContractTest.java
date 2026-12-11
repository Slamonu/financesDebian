package pt.finances.management;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class ProductPageContractTest {

    private static final Path TEMPLATE = Path.of("src/main/resources/templates/products.html");
    private static final Path JAVASCRIPT = Path.of("src/main/resources/static/js/products.js");
    private static final Path PICKER = Path.of("src/main/resources/static/js/category-picker.js");
    private static final Path I18N_FRAGMENT = Path.of("src/main/resources/templates/fragments/i18n/messages.html");
    private static final Path STYLES = Path.of("src/main/resources/static/css/styles.css");

    @Test
    void newProductFormIsHiddenUntilRequested() throws IOException {
        String template = read(TEMPLATE);
        String javascript = read(JAVASCRIPT);

        assertThat(template).contains(
                "id=\"toggleProductForm\"",
                "aria-controls=\"productFormPanel\"",
                "id=\"productFormPanel\" hidden",
                "id=\"cancelProductForm\""
        );
        assertThat(template).doesNotContain("<section class=\"panel span-2\">");
        assertThat(javascript).contains(
                "function setFormVisible",
                "formPanel.hidden = !visible",
                "setFormVisible(false);"
        );
    }

    @Test
    void productListHasASearchPanel() throws IOException {
        String template = read(TEMPLATE);
        String javascript = read(JAVASCRIPT);
        String i18nFragment = read(I18N_FRAGMENT);

        assertThat(template).contains(
                "id=\"productSearchForm\"",
                "id=\"productSearchQuery\"",
                "id=\"productFilterCategoryPicker\"",
                "id=\"productFilterUnitSelect\"",
                "id=\"clearProductSearch\""
        );
        assertThat(javascript).contains(
                "function filteredProducts",
                "searchInput.addEventListener(\"input\", renderProducts)",
                "String(category.parentCategoryId) === categoryId",
                "productsFilteredCount",
                "productsNoMatches"
        );
        assertThat(i18nFragment).contains("productsFilteredCount", "productsNoMatches", "productsAllUnits");
    }

    @Test
    void categoriesArePickedWithTheCascadingPicker() throws IOException {
        String template = read(TEMPLATE);
        String javascript = read(JAVASCRIPT);
        String picker = read(PICKER);
        String i18nFragment = read(I18N_FRAGMENT);
        String styles = read(STYLES);

        assertThat(template).contains(
                "@{/js/category-picker.js(v=${appVersion})}",
                "id=\"productCategoryPicker\""
        );
        assertThat(template.indexOf("category-picker.js")).isLessThan(template.indexOf("/js/products.js"));
        assertThat(template).doesNotContain("id=\"productCategorySelect\"");
        assertThat(javascript).contains(
                "window.FinanceCategoryPicker",
                "dataset: {productEdit: \"categoryId\"}",
                "allowAll: true"
        );
        assertThat(javascript).doesNotContain("selectHtml(\"categoryId\"");
        assertThat(picker).contains(
                "window.FinanceCategoryPicker = {create, normalize}",
                "category-picker-roots",
                "category-picker-children",
                "category-picker-search",
                "hidden.type = \"hidden\"",
                "event.key === \"Escape\""
        );
        assertThat(i18nFragment).contains(
                "categoryPickerSearch",
                "categoryPickerMainOption",
                "categoryPickerAllOf",
                "categoryPickerNoResults"
        );
        assertThat(styles).contains(".category-picker-menu", ".category-picker-columns");
        assertThat(read(Path.of("src/main/resources/static/sw.js"))).contains("\"/js/category-picker.js\"");
    }

    @Test
    void productListShowsWhereEachProductWasBought() throws IOException {
        String template = read(TEMPLATE);
        String javascript = read(JAVASCRIPT);
        String i18nFragment = read(I18N_FRAGMENT);

        assertThat(template).contains("#{products.boughtAt}", "id=\"productFilterVendorSelect\"");
        assertThat(javascript).contains(
                "function boughtAtHtml",
                "product.purchases",
                "lastPricePaidPerUnit",
                "vendorFilter && !purchasesOf(product).some"
        );
        assertThat(i18nFragment).contains("productsAllVendors", "productsNeverBought", "productsPurchaseCount");
        assertThat(read(Path.of("src/main/resources/static/js/invoice-products.js"))).contains(
                "list=\"catalogProductOptions\"",
                "function loadCatalogProducts"
        );
    }

    @Test
    void productRowsAreReadOnlyUntilEditIsClicked() throws IOException {
        String javascript = read(JAVASCRIPT);
        String i18nFragment = read(I18N_FRAGMENT);

        assertThat(javascript).contains(
                "const editingIds = new Set();",
                "function productRowHtml(product, editing)",
                "editingIds.has(String(product.id))",
                "data-product-edit-start",
                "data-product-edit-cancel",
                "function setRowEditing(row, product, editing)",
                "editingIds.delete(row.dataset.productId);"
        );
        assertThat(i18nFragment).contains("productEdit", "productCancelEdit", "productDeleteConfirm");
    }

    @Test
    void productListCanBeSortedAndHasNoNotesColumn() throws IOException {
        String template = read(TEMPLATE);
        String javascript = read(JAVASCRIPT);
        String styles = read(STYLES);

        assertThat(template).contains(
                "data-sort-key=\"name\"",
                "data-sort-key=\"category\"",
                "data-sort-key=\"price\"",
                "data-sort-key=\"vendor\"",
                "aria-sort=\"ascending\""
        );
        assertThat(template).doesNotContain("<th th:text=\"#{products.notes}\">Notes</th>");
        assertThat(javascript).contains(
                "function sortProducts(list)",
                "const sortValueGetters",
                "function updateSortHeaders()",
                "notes: product && product.notes ? product.notes : \"\""
        );
        assertThat(javascript).doesNotContain("data-product-edit=\"notes\"");
        assertThat(styles).contains(".sort-header", "th[aria-sort=\"descending\"] .sort-header::after");
    }

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }
}
