package pt.finances.management.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import pt.finances.management.entity.Expense;
import pt.finances.management.entity.FinanceCategory;
import pt.finances.management.entity.InvoiceProduct;
import pt.finances.management.entity.InvoiceProductDocument;
import pt.finances.management.entity.Profit;
import pt.finances.management.entity.User;
import pt.finances.management.entity.Vendor;
import pt.finances.management.enums.CategoryType;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;

/** Issue #94: what the change history stores about each kind of record. */
class ChangeSnapshotsTest {

    private final User ana = User.builder().id(2L).name("Ana").build();
    private final FinanceCategory supermarket = FinanceCategory.builder().id(6L).name("Supermercado").type(CategoryType.EXPENSE).build();
    private final FinanceCategory fruit = FinanceCategory.builder().id(20L).name("Fruta").type(CategoryType.EXPENSE)
            .parentCategory(supermarket).build();

    @Test
    void anExpenseKeepsItsAmountDateCategoryDescriptionAndPerson() {
        assertThat(ChangeSnapshots.expense(expense("Mercadona"))).containsExactly(
                entry("amount", "12.50"),
                entry("date", "2026-12-01"),
                entry("category", "Supermercado / Fruta"),
                entry("description", "Mercadona"),
                entry("person", "Ana"),
                entry("purchaseInvoice", null),
                entry("invoiceAttachment", null));
    }

    @Test
    void anExpenseIsNamedByDateAndDescription() {
        assertThat(ChangeSnapshots.expenseLabel(expense("Mercadona"))).isEqualTo("2026-12-01 · Mercadona");
    }

    @Test
    void anExpenseWithoutDescriptionIsNamedByItsCategory() {
        assertThat(ChangeSnapshots.expenseLabel(expense(null))).isEqualTo("2026-12-01 · Supermercado / Fruta");
    }

    @Test
    void anExpenseFromAPurchaseInvoiceIsNamedByTheInvoice() {
        Expense expense = expense(null);
        expense.setFinanceCategory(null);
        expense.setCategory(null);
        expense.setInvoiceProductDocument(purchaseInvoice());

        assertThat(ChangeSnapshots.expenseLabel(expense)).isEqualTo("2026-12-01 · Mercadona Paços de Ferreira · 2026-11-30");
    }

    @Test
    void anIncomeKeepsItsPerson() {
        Profit income = Profit.builder().amount(new BigDecimal("1200")).date(LocalDate.of(2026, 12, 1))
                .category("Salário").person(ana).build();

        assertThat(ChangeSnapshots.income(income)).containsEntry("person", "Ana");
    }

    @Test
    void aSubcategoryKeepsItsMainCategory() {
        assertThat(ChangeSnapshots.category(fruit)).containsEntry("parentCategory", "Supermercado");
    }

    @Test
    void aPurchaseInvoiceKeepsItsVendorDateItemCountAndTotal() {
        assertThat(ChangeSnapshots.purchaseInvoice(purchaseInvoice())).containsExactly(
                entry("file", "talao.pdf"),
                entry("vendor", "Mercadona Paços de Ferreira"),
                entry("purchaseDate", "2026-11-30"),
                entry("lines", "2"),
                entry("total", "3.70"));
    }

    @ParameterizedTest
    @CsvSource({"12.5,12.50", "12.50,12.50", "13,13.00", "1.8190,1.819", "0.0050,0.005"})
    void amountsReadTheSameHoweverManyTrailingZerosTheyHave(String value, String expected) {
        assertThat(ChangeSnapshots.amount(new BigDecimal(value))).isEqualTo(expected);
    }

    private Expense expense(String description) {
        return Expense.builder()
                .amount(new BigDecimal("12.5"))
                .date(LocalDate.of(2026, 12, 1))
                .category("Fruta")
                .financeCategory(fruit)
                .description(description)
                .person(ana)
                .build();
    }

    private InvoiceProductDocument purchaseInvoice() {
        InvoiceProductDocument document = new InvoiceProductDocument();
        document.setOriginalFilename("talao.pdf");
        document.setVendor(Vendor.builder().name("Mercadona Paços de Ferreira").build());
        document.setPurchaseDate(LocalDate.of(2026, 11, 30));
        InvoiceProduct banana = new InvoiceProduct();
        banana.setTotalPrice(new BigDecimal("2.45"));
        InvoiceProduct water = new InvoiceProduct();
        water.setTotalPrice(new BigDecimal("1.25"));
        document.setProducts(List.of(banana, water));
        return document;
    }
}
