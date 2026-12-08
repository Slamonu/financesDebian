package pt.finances.management;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = {
        "spring.flyway.enabled=true",
        "security.jwt.secret=test-signing-secret-with-at-least-thirty-two-bytes",
        "server.port=0"
})
@ActiveProfiles("prod")
class ProdPostgresFlywayIntegrationTests {

    @Container
    private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine")
            .withDatabaseName("finances")
            .withUsername("finances_app")
            .withPassword("test-password");

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @DynamicPropertySource
    static void postgresProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Test
    void flywayCreatesPostgresSchemaBeforeHibernateValidation() {
        Set<String> tableNames = Set.copyOf(jdbcTemplate.queryForList("""
                select tablename
                from pg_tables
                where schemaname = 'public'
                """, String.class));

        assertThat(tableNames).contains(
                "flyway_schema_history",
                "users",
                "finance_category",
                "expense",
                "profit"
        );
    }

    @Test
    void aPurchaseInvoiceFileAndAtcudAreUniquePerAccount() {
        Set<String> constraintNames = Set.copyOf(jdbcTemplate.queryForList("""
                select conname
                from pg_constraint
                where conrelid = 'invoice_product_document'::regclass
                """, String.class));

        assertThat(constraintNames).contains(
                "uk_invoice_product_document_user_file",
                "uk_invoice_product_document_user_atcud"
        );
    }

    @Test
    void expenseReferencesAtMostOnePurchaseInvoiceEach() {
        Set<String> constraintNames = Set.copyOf(jdbcTemplate.queryForList("""
                select conname
                from pg_constraint
                where conrelid = 'expense'::regclass
                """, String.class));

        assertThat(constraintNames).contains(
                "fk_expense_invoice_product_document",
                "uk_expense_invoice_product_document"
        );
    }

    @Test
    void onlyExpensesCreatedFromAPurchaseInvoiceGoWithoutACategory() {
        Set<String> constraintNames = Set.copyOf(jdbcTemplate.queryForList("""
                select conname
                from pg_constraint
                where conrelid = 'expense'::regclass
                """, String.class));
        String categoryNullable = jdbcTemplate.queryForObject("""
                select is_nullable
                from information_schema.columns
                where table_name = 'expense' and column_name = 'category'
                """, String.class);

        assertThat(constraintNames).contains("ck_expense_category_or_invoice");
        assertThat(categoryNullable).isEqualTo("YES");
    }

    // ---- #52: transactions reference their category by id only (V19)

    @Test
    void aPlainExpenseNeedsACategoryIdNotACategoryName() {
        String check = jdbcTemplate.queryForObject("""
                select pg_get_constraintdef(oid)
                from pg_constraint
                where conname = 'ck_expense_category_or_invoice'
                """, String.class);

        assertThat(check).contains("category_id IS NOT NULL").doesNotContain("category IS NOT NULL");
    }

    @Test
    void everyIncomeHasACategoryId() {
        assertThat(nullable("profit", "category_id")).isEqualTo("NO");
    }

    @Test
    void theIncomeCategoryNameIsNoLongerRequired() {
        assertThat(nullable("profit", "category")).isEqualTo("YES");
    }

    private String nullable(String table, String column) {
        return jdbcTemplate.queryForObject("""
                select is_nullable
                from information_schema.columns
                where table_name = ? and column_name = ?
                """, String.class, table, column);
    }
}
