package pt.finances.management.demo;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import pt.finances.management.entity.Expense;
import pt.finances.management.entity.FinanceCategory;
import pt.finances.management.entity.FinanceUnit;
import pt.finances.management.entity.InvoiceProduct;
import pt.finances.management.entity.InvoiceProductDocument;
import pt.finances.management.entity.Product;
import pt.finances.management.entity.Profit;
import pt.finances.management.entity.User;
import pt.finances.management.entity.Vendor;
import pt.finances.management.enums.CategoryType;
import pt.finances.management.repository.ExpenseRepository;
import pt.finances.management.repository.FinanceCategoryRepository;
import pt.finances.management.repository.FinanceUnitRepository;
import pt.finances.management.repository.InvoiceProductDocumentRepository;
import pt.finances.management.repository.ProductRepository;
import pt.finances.management.repository.ProfitRepository;
import pt.finances.management.repository.VendorRepository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

/**
 * Fills the demo account (#96) with sample data: six months of expenses and incomes up to today (the current month
 * only up to today), categories with subcategories, units, three vendors, ten catalog products and two purchase
 * invoices, one with its expense. Dates are counted back from the day of the reset, so the charts always show
 * recent months. Amounts vary from month to month but are the same at every reset.
 */
@Component
public class DemoDataSeeder {

    private static final ZoneId LISBON = ZoneId.of("Europe/Lisbon");
    private static final int MONTHS = 6;

    private final FinanceUnitRepository unitRepository;
    private final FinanceCategoryRepository categoryRepository;
    private final VendorRepository vendorRepository;
    private final ProductRepository productRepository;
    private final InvoiceProductDocumentRepository documentRepository;
    private final ExpenseRepository expenseRepository;
    private final ProfitRepository profitRepository;
    private final Clock clock;

    @Autowired
    public DemoDataSeeder(FinanceUnitRepository unitRepository,
                          FinanceCategoryRepository categoryRepository,
                          VendorRepository vendorRepository,
                          ProductRepository productRepository,
                          InvoiceProductDocumentRepository documentRepository,
                          ExpenseRepository expenseRepository,
                          ProfitRepository profitRepository) {
        this(unitRepository, categoryRepository, vendorRepository, productRepository, documentRepository,
                expenseRepository, profitRepository, Clock.system(LISBON));
    }

    DemoDataSeeder(FinanceUnitRepository unitRepository,
                   FinanceCategoryRepository categoryRepository,
                   VendorRepository vendorRepository,
                   ProductRepository productRepository,
                   InvoiceProductDocumentRepository documentRepository,
                   ExpenseRepository expenseRepository,
                   ProfitRepository profitRepository,
                   Clock clock) {
        this.unitRepository = unitRepository;
        this.categoryRepository = categoryRepository;
        this.vendorRepository = vendorRepository;
        this.productRepository = productRepository;
        this.documentRepository = documentRepository;
        this.expenseRepository = expenseRepository;
        this.profitRepository = profitRepository;
        this.clock = clock;
    }

    @Transactional
    public void seed(User owner) {
        LocalDate today = LocalDate.now(clock);
        Instant now = clock.instant().truncatedTo(ChronoUnit.MILLIS);

        FinanceUnit piece = unit(owner, "un.");
        FinanceUnit kilo = unit(owner, "kg");
        unit(owner, "g");
        FinanceUnit litre = unit(owner, "l");

        FinanceCategory supermarket = category(owner, "Supermercado", CategoryType.EXPENSE, null);
        FinanceCategory fruit = category(owner, "Fruta e legumes", CategoryType.EXPENSE, supermarket);
        FinanceCategory pantry = category(owner, "Mercearia", CategoryType.EXPENSE, supermarket);
        FinanceCategory drinks = category(owner, "Bebidas", CategoryType.EXPENSE, supermarket);
        FinanceCategory home = category(owner, "Casa", CategoryType.EXPENSE, null);
        FinanceCategory rent = category(owner, "Renda", CategoryType.EXPENSE, home);
        FinanceCategory electricity = category(owner, "Eletricidade", CategoryType.EXPENSE, home);
        FinanceCategory internet = category(owner, "Internet e telemóvel", CategoryType.EXPENSE, home);
        FinanceCategory transport = category(owner, "Transportes", CategoryType.EXPENSE, null);
        FinanceCategory fuel = category(owner, "Combustível", CategoryType.EXPENSE, transport);
        FinanceCategory tolls = category(owner, "Portagens", CategoryType.EXPENSE, transport);
        FinanceCategory restaurants = category(owner, "Restaurantes", CategoryType.EXPENSE, null);
        FinanceCategory leisure = category(owner, "Lazer", CategoryType.EXPENSE, null);
        FinanceCategory health = category(owner, "Saúde", CategoryType.EXPENSE, null);
        FinanceCategory salary = category(owner, "Salário", CategoryType.INCOME, null);
        FinanceCategory extraIncome = category(owner, "Rendimentos extra", CategoryType.INCOME, null);

        Vendor supermarketVendor = vendor(owner, "Supermercado Central", "Lisboa");
        Vendor marketVendor = vendor(owner, "Mercado da Praça", "Porto");
        vendor(owner, "Posto de Combustível Avenida", "Braga");

        Product bananas = product(owner, "Bananas", fruit, kilo, "1.29");
        Product apples = product(owner, "Maçãs Gala", fruit, kilo, "1.89");
        Product tomatoes = product(owner, "Tomate", fruit, kilo, "2.10");
        Product rice = product(owner, "Arroz agulha 1 kg", pantry, piece, "1.15");
        product(owner, "Esparguete 500 g", pantry, piece, "0.89");
        Product oliveOil = product(owner, "Azeite virgem extra 1 l", pantry, piece, "7.49");
        Product coffee = product(owner, "Café moído 250 g", pantry, piece, "3.29");
        Product milk = product(owner, "Leite meio-gordo 1 l", drinks, piece, "0.85");
        Product water = product(owner, "Água 1,5 l", drinks, piece, "0.39");
        product(owner, "Gasóleo", fuel, litre, "1.62");

        List<Expense> expenses = new ArrayList<>();
        List<Profit> profits = new ArrayList<>();
        for (int monthsBack = MONTHS - 1; monthsBack >= 0; monthsBack--) {
            LocalDate month = today.withDayOfMonth(1).minusMonths(monthsBack);
            int i = monthsBack;
            addExpense(expenses, owner, now, today, month, 1, rent, "650.00", "Renda do apartamento");
            addExpense(expenses, owner, now, today, month, 3, pantry,
                    pick(i, "62.40", "58.15", "71.90", "66.35", "59.80", "74.20"), "Compras do mês");
            addExpense(expenses, owner, now, today, month, 5, electricity,
                    pick(i, "41.20", "38.75", "45.10", "52.30", "47.85", "39.60"), "Fatura da luz");
            addExpense(expenses, owner, now, today, month, 6, fuel,
                    pick(i, "55.20", "48.90", "61.35", "52.75", "58.10", "50.45"), "Gasóleo");
            addExpense(expenses, owner, now, today, month, 8, internet, "32.99", "Internet e telemóvel");
            addExpense(expenses, owner, now, today, month, 10, fruit,
                    pick(i, "12.35", "14.80", "11.95", "13.60", "15.25", "12.90"), "Fruta e legumes");
            addExpense(expenses, owner, now, today, month, 12, restaurants,
                    pick(i, "23.50", "31.80", "18.90", "27.40", "35.60", "21.75"), "Jantar fora");
            addExpense(expenses, owner, now, today, month, 13, tolls,
                    pick(i, "7.85", "12.40", "7.85", "15.70", "7.85", "9.20"), "Portagens");
            if (i % 2 == 0) {
                addExpense(expenses, owner, now, today, month, 15, health,
                        pick(i / 2, "12.60", "25.40", "8.90"), "Farmácia");
            }
            addExpense(expenses, owner, now, today, month, 17, pantry,
                    pick(i, "38.70", "42.15", "35.90", "40.25", "44.60", "37.35"), "Compras da semana");
            addExpense(expenses, owner, now, today, month, 19, leisure,
                    pick(i, "14.00", "35.00", "22.50", "9.99", "28.00", "16.00"),
                    pick(i, "Cinema", "Concerto", "Livros", "Subscrição de streaming", "Escapadinha", "Museu"));
            addExpense(expenses, owner, now, today, month, 21, fuel,
                    pick(i, "44.80", "51.25", "47.60", "42.95", "49.70", "53.15"), "Gasóleo");
            addExpense(expenses, owner, now, today, month, 24, drinks,
                    pick(i, "9.85", "11.40", "8.95", "10.70", "12.15", "9.30"), "Água e leite");
            addExpense(expenses, owner, now, today, month, 27, restaurants,
                    pick(i, "14.20", "9.80", "16.50", "12.30", "18.40", "11.60"), "Almoço");

            addProfit(profits, owner, now, today, month, 25, salary, "1450.00", "Salário");
            if (i % 2 == 1) {
                addProfit(profits, owner, now, today, month, 15, extraIncome,
                        pick(i / 2, "85.00", "120.00", "60.00"), "Venda de artigos usados");
            }
        }

        InvoiceProductDocument weeklyShop = invoice(owner, supermarketVendor, today.minusDays(9),
                "fatura-supermercado-central.pdf", now,
                line(bananas, "Bananas", "1.000", "kg", "1.29"),
                line(rice, "Arroz agulha 1 kg", "2", "un.", "1.15"),
                line(oliveOil, "Azeite virgem extra 1 l", "1", "un.", "7.49"),
                line(milk, "Leite meio-gordo 1 l", "6", "un.", "0.85"),
                line(coffee, "Café moído 250 g", "1", "un.", "3.29"));
        invoice(owner, marketVendor, today.minusDays(23), "fatura-mercado-da-praca.pdf", now,
                line(apples, "Maçãs Gala", "2.000", "kg", "1.89"),
                line(tomatoes, "Tomate", "1.000", "kg", "2.10"),
                line(water, "Água 1,5 l", "6", "un.", "0.39"));
        // An expense created from a purchase invoice: no category of its own, the amount is the invoice total.
        expenses.add(Expense.builder()
                .amount(total(weeklyShop))
                .date(weeklyShop.getPurchaseDate())
                .description("Compras da semana (fatura)")
                .invoiceProductDocument(weeklyShop)
                .user(owner)
                .person(owner)
                .createdBy(owner)
                .createdAt(now)
                .build());

        expenseRepository.saveAll(expenses);
        profitRepository.saveAll(profits);
    }

    private FinanceUnit unit(User owner, String name) {
        return unitRepository.save(FinanceUnit.builder().name(name).user(owner).build());
    }

    private FinanceCategory category(User owner, String name, CategoryType type, FinanceCategory parent) {
        return categoryRepository.save(FinanceCategory.builder()
                .name(name)
                .type(type)
                .user(owner)
                .parentCategory(parent)
                .build());
    }

    private Vendor vendor(User owner, String name, String location) {
        return vendorRepository.save(Vendor.builder().name(name).location(location).user(owner).build());
    }

    private Product product(User owner, String name, FinanceCategory category, FinanceUnit unit, String price) {
        return productRepository.save(Product.builder()
                .name(name)
                .category(category)
                .unit(unit)
                .defaultUnitPrice(new BigDecimal(price).setScale(4, RoundingMode.UNNECESSARY))
                .user(owner)
                .build());
    }

    private InvoiceProductDocument invoice(User owner, Vendor vendor, LocalDate purchaseDate, String filename,
                                           Instant now, InvoiceProduct... lines) {
        byte[] file = samplePdf(vendor.getName());
        InvoiceProductDocument document = InvoiceProductDocument.builder()
                .user(owner)
                .vendor(vendor)
                .purchaseDate(purchaseDate)
                .originalFilename(filename)
                .contentType("application/pdf")
                .sizeBytes(file.length)
                .uploadedAt(now)
                .data(file)
                .build();
        int lineNumber = 1;
        for (InvoiceProduct line : lines) {
            line.setDocument(document);
            line.setLineNumber(lineNumber++);
            document.getProducts().add(line);
        }
        return documentRepository.save(document);
    }

    private static InvoiceProduct line(Product product, String name, String quantity, String unit, String unitPrice) {
        BigDecimal quantityValue = new BigDecimal(quantity).setScale(4, RoundingMode.UNNECESSARY);
        BigDecimal price = new BigDecimal(unitPrice).setScale(4, RoundingMode.UNNECESSARY);
        return InvoiceProduct.builder()
                .product(product)
                .name(name)
                .quantity(quantityValue)
                .unit(unit)
                .unitPrice(price)
                .totalPrice(quantityValue.multiply(price).setScale(2, RoundingMode.HALF_UP))
                .build();
    }

    private static BigDecimal total(InvoiceProductDocument document) {
        return document.getProducts().stream()
                .map(InvoiceProduct::getTotalPrice)
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2, RoundingMode.HALF_UP);
    }

    private static void addExpense(List<Expense> expenses, User owner, Instant now, LocalDate today, LocalDate month,
                                   int day, FinanceCategory category, String amount, String description) {
        LocalDate date = month.withDayOfMonth(Math.min(day, month.lengthOfMonth()));
        if (date.isAfter(today)) {
            return;
        }
        expenses.add(Expense.builder()
                .amount(new BigDecimal(amount))
                .date(date)
                .category(category.getName())
                .financeCategory(category)
                .description(description)
                .user(owner)
                .person(owner)
                .createdBy(owner)
                .createdAt(now)
                .build());
    }

    private static void addProfit(List<Profit> profits, User owner, Instant now, LocalDate today, LocalDate month,
                                  int day, FinanceCategory category, String amount, String description) {
        LocalDate date = month.withDayOfMonth(Math.min(day, month.lengthOfMonth()));
        if (date.isAfter(today)) {
            return;
        }
        profits.add(Profit.builder()
                .amount(new BigDecimal(amount))
                .date(date)
                .category(category.getName())
                .financeCategory(category)
                .description(description)
                .user(owner)
                .person(owner)
                .createdBy(owner)
                .createdAt(now)
                .build());
    }

    private static String pick(int index, String... values) {
        return values[index % values.length];
    }

    /** A one-page PDF that says it is a demo invoice, so the file opens in the browser like a real one. */
    private static byte[] samplePdf(String vendorName) {
        String text = "Fatura de demonstracao - " + vendorName.replaceAll("[^A-Za-z0-9 ]", "");
        String stream = "BT /F1 14 Tf 24 60 Td (" + text + ") Tj ET";
        String pdf = "%PDF-1.4\n"
                + "1 0 obj <</Type /Catalog /Pages 2 0 R>> endobj\n"
                + "2 0 obj <</Type /Pages /Kids [3 0 R] /Count 1>> endobj\n"
                + "3 0 obj <</Type /Page /Parent 2 0 R /MediaBox [0 0 420 120] /Contents 4 0 R"
                + " /Resources <</Font <</F1 5 0 R>>>>>> endobj\n"
                + "4 0 obj <</Length " + stream.length() + ">> stream\n" + stream + "\nendstream endobj\n"
                + "5 0 obj <</Type /Font /Subtype /Type1 /BaseFont /Helvetica>> endobj\n"
                + "trailer <</Root 1 0 R>>\n"
                + "%%EOF\n";
        return pdf.getBytes(StandardCharsets.US_ASCII);
    }
}
