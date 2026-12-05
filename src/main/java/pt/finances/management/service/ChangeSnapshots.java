package pt.finances.management.service;

import pt.finances.management.entity.Expense;
import pt.finances.management.entity.ExpenseInvoiceAttachment;
import pt.finances.management.entity.FinanceCategory;
import pt.finances.management.entity.FinanceUnit;
import pt.finances.management.entity.InvoiceProduct;
import pt.finances.management.entity.InvoiceProductDocument;
import pt.finances.management.entity.Product;
import pt.finances.management.entity.Profit;
import pt.finances.management.entity.User;
import pt.finances.management.entity.Vendor;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * The display text of each record kind's fields, as the change history stores them (#94), and a readable label
 * that names the record even after it is deleted. Field names are stable keys the UI translates.
 */
final class ChangeSnapshots {

    private ChangeSnapshots() {
    }

    static Map<String, String> expense(Expense expense) {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("amount", amount(expense.getAmount()));
        fields.put("date", text(expense.getDate()));
        fields.put("category", categoryPath(expense.getFinanceCategory(), expense.getCategory()));
        fields.put("description", expense.getDescription());
        fields.put("person", name(expense.getPerson()));
        fields.put("purchaseInvoice", purchaseInvoiceLabel(expense.getInvoiceProductDocument()));
        ExpenseInvoiceAttachment attachment = expense.getInvoiceAttachment();
        fields.put("invoiceAttachment", attachment == null ? null : attachment.getOriginalFilename());
        return fields;
    }

    static String expenseLabel(Expense expense) {
        return transactionLabel(
                text(expense.getDate()),
                expense.getDescription(),
                expense.getInvoiceProductDocument() == null
                        ? categoryPath(expense.getFinanceCategory(), expense.getCategory())
                        : purchaseInvoiceLabel(expense.getInvoiceProductDocument())
        );
    }

    static Map<String, String> income(Profit profit) {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("amount", amount(profit.getAmount()));
        fields.put("date", text(profit.getDate()));
        fields.put("category", categoryPath(profit.getFinanceCategory(), profit.getCategory()));
        fields.put("description", profit.getDescription());
        fields.put("person", name(profit.getPerson()));
        return fields;
    }

    static String incomeLabel(Profit profit) {
        return transactionLabel(
                text(profit.getDate()),
                profit.getDescription(),
                categoryPath(profit.getFinanceCategory(), profit.getCategory())
        );
    }

    static Map<String, String> category(FinanceCategory category) {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("name", category.getName());
        fields.put("type", text(category.getType()));
        FinanceCategory parent = category.getParentCategory();
        fields.put("parentCategory", parent == null ? null : parent.getName());
        fields.put("excludedFromCharts", String.valueOf(category.isExcludedFromCharts()));
        return fields;
    }

    static String categoryLabel(FinanceCategory category) {
        return categoryPath(category, category.getName());
    }

    static Map<String, String> product(Product product) {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("name", product.getName());
        fields.put("category", categoryPath(product.getCategory(), null));
        FinanceUnit unit = product.getUnit();
        fields.put("unit", unit == null ? null : unit.getName());
        fields.put("defaultUnitPrice", amount(product.getDefaultUnitPrice()));
        fields.put("notes", product.getNotes());
        return fields;
    }

    static Map<String, String> vendor(Vendor vendor) {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("name", vendor.getName());
        fields.put("nif", vendor.getNif());
        fields.put("location", vendor.getLocation());
        return fields;
    }

    static Map<String, String> unit(FinanceUnit unit) {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("name", unit.getName());
        return fields;
    }

    static Map<String, String> purchaseInvoice(InvoiceProductDocument document) {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("file", document.getOriginalFilename());
        Vendor vendor = document.getVendor();
        fields.put("vendor", vendor == null ? null : vendor.getName());
        fields.put("purchaseDate", text(document.getPurchaseDate()));
        List<InvoiceProduct> lines = document.getProducts() == null ? List.of() : document.getProducts();
        fields.put("lines", String.valueOf(lines.size()));
        fields.put("total", amount(lines.stream()
                .map(InvoiceProduct::getTotalPrice)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add)));
        return fields;
    }

    /** "Vendor · date", or the file name when the invoice has no vendor or date; null for no invoice. */
    static String purchaseInvoiceLabel(InvoiceProductDocument document) {
        if (document == null) {
            return null;
        }
        Vendor vendor = document.getVendor();
        if (vendor == null || document.getPurchaseDate() == null) {
            return document.getOriginalFilename();
        }
        return vendor.getName() + " · " + document.getPurchaseDate();
    }

    static String categoryPath(FinanceCategory category, String fallbackName) {
        if (category == null) {
            return fallbackName;
        }
        FinanceCategory parent = category.getParentCategory();
        return parent == null ? category.getName() : parent.getName() + " / " + category.getName();
    }

    private static String transactionLabel(String date, String description, String classification) {
        String what = description != null ? description : classification;
        return what == null ? date : date + " · " + what;
    }

    /** Without trailing zeros past the cents, so 12.5 and 12.50 read the same: "12.50"; "1.819" keeps its digits. */
    static String amount(BigDecimal value) {
        if (value == null) {
            return null;
        }
        BigDecimal stripped = value.stripTrailingZeros();
        return (stripped.scale() < 2 ? stripped.setScale(2) : stripped).toPlainString();
    }

    private static String name(User user) {
        return user == null ? null : user.getName();
    }

    private static String text(Object value) {
        return value == null ? null : value.toString();
    }
}
