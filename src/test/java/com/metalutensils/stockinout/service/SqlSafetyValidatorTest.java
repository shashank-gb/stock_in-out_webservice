package com.metalutensils.stockinout.service;

import com.metalutensils.stockinout.exception.BusinessValidationException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SqlSafetyValidatorTest {

    private final SqlSafetyValidator validator = new SqlSafetyValidator();

    @Test
    @DisplayName("Allows simple SELECT query and strips single trailing semicolon")
    void shouldAllowSimpleSelectAndStripTrailingSemicolon() {
        String sql = "SELECT name, current_stock FROM products WHERE is_active = TRUE LIMIT 50;";
        String result = validator.validateAndSanitize(sql);
        assertThat(result).isEqualTo("SELECT name, current_stock FROM products WHERE is_active = TRUE LIMIT 50");
    }

    @Test
    @DisplayName("Allows WITH ... SELECT CTE query and strips markdown code fences")
    void shouldAllowCteAndStripMarkdownFences() {
        String sql = """
                ```sql
                WITH daily_sales AS (
                    SELECT DATE(transaction_date AT TIME ZONE 'Asia/Kolkata') AS sale_date,
                           SUM(total_amount) AS revenue
                    FROM transactions
                    WHERE type = 'SALE'
                    GROUP BY 1
                )
                SELECT sale_date, revenue FROM daily_sales ORDER BY sale_date DESC LIMIT 30
                ```
                """;
        String result = validator.validateAndSanitize(sql);
        assertThat(result).startsWith("WITH daily_sales AS");
        assertThat(result).doesNotContain("```");
    }

    @Test
    @DisplayName("Does not trigger false positives for forbidden words inside single-quoted string literals")
    void shouldAllowForbiddenWordsInsideStringLiterals() {
        String sql = "SELECT id, notes FROM transactions WHERE notes ILIKE '%delete%' OR party_name = 'Drop ''n'' Shop' LIMIT 20";
        String result = validator.validateAndSanitize(sql);
        assertThat(result).isEqualTo(sql);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "DELETE FROM products",
            "UPDATE products SET current_stock = 0",
            "INSERT INTO brands (name, code) VALUES ('X', 'X')",
            "DROP TABLE transactions",
            "ALTER TABLE products ADD COLUMN foo TEXT",
            "TRUNCATE TABLE stock_ledger",
            "CREATE TABLE evil (id INT)",
            "GRANT ALL ON products TO public",
            "SELECT * FROM products; DELETE FROM products",
            "SELECT * FROM products -- comment",
            "SELECT /* comment */ * FROM products",
            "SELECT * INTO backup_products FROM products",
            "SELECT pg_sleep(10)",
            "SELECT * FROM information_schema.tables",
            "SELECT * FROM pg_catalog.pg_roles",
            "SELECT * FROM auth.users",
            "SELECT * FROM products FOR UPDATE",
            "SELECT * FROM products FOR SHARE",
            "WITH x AS (DELETE FROM products RETURNING *) SELECT * FROM x",
            "SELECT $$hello$$",
            "SET statement_timeout = 0"
    })
    @DisplayName("Rejects non-SELECT, multi-statement, comment, locking, and system schema queries")
    void shouldRejectUnsafeQueries(String unsafeSql) {
        assertThatThrownBy(() -> validator.validateAndSanitize(unsafeSql))
                .isInstanceOf(BusinessValidationException.class);
    }

    @Test
    @DisplayName("Rejects null and blank SQL")
    void shouldRejectNullAndBlankSql() {
        assertThatThrownBy(() -> validator.validateAndSanitize(null))
                .isInstanceOf(BusinessValidationException.class);
        assertThatThrownBy(() -> validator.validateAndSanitize("   "))
                .isInstanceOf(BusinessValidationException.class);
    }
}
