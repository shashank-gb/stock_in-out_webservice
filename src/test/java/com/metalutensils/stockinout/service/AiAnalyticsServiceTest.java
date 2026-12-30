package com.metalutensils.stockinout.service;

import com.metalutensils.stockinout.dto.AiChartType;
import com.metalutensils.stockinout.dto.AiChatResponse;
import com.metalutensils.stockinout.dto.AiPlan;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.jdbc.BadSqlGrammarException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AiAnalyticsServiceTest {

    @Mock
    private ChatClient sqlPlannerChatClient;

    @Mock
    private JdbcTemplate aiReadOnlyJdbcTemplate;

    @Mock
    private TransactionTemplate aiReadOnlyTransactionTemplate;

    private AiAnalyticsService service;

    @BeforeEach
    void setUp() {
        service = new AiAnalyticsService(
                sqlPlannerChatClient,
                new SqlSafetyValidator(),
                aiReadOnlyJdbcTemplate,
                aiReadOnlyTransactionTemplate,
                5000,
                50
        );
    }

    private void stubAiPlan(AiPlan plan) {
        ChatClient.ChatClientRequestSpec requestSpec = mock(ChatClient.ChatClientRequestSpec.class);
        ChatClient.CallResponseSpec callSpec = mock(ChatClient.CallResponseSpec.class);
        when(sqlPlannerChatClient.prompt()).thenReturn(requestSpec);
        when(requestSpec.user(anyString())).thenReturn(requestSpec);
        when(requestSpec.call()).thenReturn(callSpec);
        when(callSpec.entity(AiPlan.class)).thenReturn(plan);
    }

    @SuppressWarnings("unchecked")
    private void stubTransactionTemplate() {
        when(aiReadOnlyTransactionTemplate.execute(any())).thenAnswer(invocation -> {
            TransactionCallback<List<Map<String, Object>>> callback = invocation.getArgument(0);
            return callback.doInTransaction(mock(TransactionStatus.class));
        });
    }

    @Test
    @DisplayName("Executes validated SELECT on read-only datasource and aligns column key casing")
    void shouldExecuteValidSelectAndReturnGroundedData() {
        AiPlan plan = new AiPlan(
                "SELECT m.name AS material_name, SUM(p.current_stock * p.cost_price) AS stock_value FROM products p JOIN materials m ON m.id = p.material_id GROUP BY m.name;",
                AiChartType.BAR,
                "Stock Value by Material",
                "Material_Name",
                List.of("STOCK_VALUE"),
                "Here is the inventory cost valuation grouped by material."
        );
        stubAiPlan(plan);
        stubTransactionTemplate();

        Map<String, Object> row = new LinkedHashMap<>();
        row.put("material_name", "Brass");
        row.put("stock_value", new BigDecimal("45000.00"));
        when(aiReadOnlyJdbcTemplate.queryForList(anyString())).thenReturn(List.of(row));

        AiChatResponse response = service.ask("Show stock value by material");

        assertThat(response.chartType()).isEqualTo(AiChartType.BAR);
        assertThat(response.chartTitle()).isEqualTo("Stock Value by Material");
        assertThat(response.xAxisKey()).isEqualTo("material_name");
        assertThat(response.yAxisKeys()).containsExactly("stock_value");
        assertThat(response.data()).hasSize(1);
        assertThat(response.data().get(0).get("stock_value")).isEqualTo(new BigDecimal("45000.00"));
        assertThat(response.executedSql()).doesNotEndWith(";");

        verify(aiReadOnlyJdbcTemplate).execute("SET LOCAL statement_timeout = 5000");
        verify(aiReadOnlyJdbcTemplate).queryForList(response.executedSql());
    }

    @Test
    @DisplayName("Refuses non-SELECT SQL emitted by AI without executing database query")
    void shouldRejectNonSelectSqlWithoutExecuting() {
        AiPlan plan = new AiPlan(
                "DELETE FROM products WHERE current_stock = 0",
                AiChartType.NONE,
                "Delete Products",
                null,
                List.of(),
                "Deleting zero-stock products."
        );
        stubAiPlan(plan);

        AiChatResponse response = service.ask("Delete all products with zero stock");

        assertThat(response.chartType()).isEqualTo(AiChartType.NONE);
        assertThat(response.data()).isEmpty();
        assertThat(response.executedSql()).isNull();
        assertThat(response.message()).contains("read-only SELECT");
        verifyNoInteractions(aiReadOnlyTransactionTemplate);
        verifyNoInteractions(aiReadOnlyJdbcTemplate);
    }

    @Test
    @DisplayName("Handles AI read-only refusal when sqlQuery is null")
    void shouldHandleAiRefusalWhenSqlIsNull() {
        AiPlan plan = new AiPlan(
                null,
                AiChartType.NONE,
                null,
                null,
                List.of(),
                "Phase 1 only supports read-only analytics and cannot add new products."
        );
        stubAiPlan(plan);

        AiChatResponse response = service.ask("Add 10 steel kadhais");

        assertThat(response.chartType()).isEqualTo(AiChartType.NONE);
        assertThat(response.data()).isEmpty();
        assertThat(response.executedSql()).isNull();
        assertThat(response.message()).isEqualTo("Phase 1 only supports read-only analytics and cannot add new products.");
        verifyNoInteractions(aiReadOnlyTransactionTemplate);
    }

    @Test
    @DisplayName("Returns NONE chartType and friendly message when query returns empty rows")
    void shouldHandleEmptyResultsGracefully() {
        AiPlan plan = new AiPlan(
                "SELECT name, current_stock FROM products WHERE current_stock < 0 LIMIT 50",
                AiChartType.BAR,
                "Negative Stock Products",
                "name",
                List.of("current_stock"),
                "Products with negative stock."
        );
        stubAiPlan(plan);
        stubTransactionTemplate();
        when(aiReadOnlyJdbcTemplate.queryForList(anyString())).thenReturn(List.of());

        AiChatResponse response = service.ask("Any negative stock items?");

        assertThat(response.chartType()).isEqualTo(AiChartType.NONE);
        assertThat(response.data()).isEmpty();
        assertThat(response.message()).isEqualTo("No matching records were found for your question.");
        assertThat(response.executedSql()).isNotBlank();
    }

    @Test
    @DisplayName("Handles invalid SQL grammar errors safely without leaking stack traces")
    void shouldHandleBadSqlGrammarSafely() {
        AiPlan plan = new AiPlan(
                "SELECT nonexistent_col FROM products LIMIT 10",
                AiChartType.BAR,
                "Bad Query",
                "nonexistent_col",
                List.of("nonexistent_col"),
                "Test"
        );
        stubAiPlan(plan);
        stubTransactionTemplate();
        when(aiReadOnlyJdbcTemplate.queryForList(anyString()))
                .thenThrow(new BadSqlGrammarException("query", plan.sqlQuery(), new SQLException("column does not exist", "42703")));

        AiChatResponse response = service.ask("Show something invalid");

        assertThat(response.chartType()).isEqualTo(AiChartType.NONE);
        assertThat(response.data()).isEmpty();
        assertThat(response.message()).contains("invalid database query");
    }
}
