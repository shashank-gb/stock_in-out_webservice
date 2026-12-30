package com.metalutensils.stockinout.service;

import com.metalutensils.stockinout.dto.AiChartType;
import com.metalutensils.stockinout.dto.AiChatResponse;
import com.metalutensils.stockinout.dto.AiPlan;
import com.metalutensils.stockinout.exception.BusinessValidationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.jdbc.BadSqlGrammarException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.Date;
import java.sql.SQLException;
import java.sql.Time;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Slf4j
@Service
public class AiAnalyticsService {

    private static final ZoneId IST_ZONE = ZoneId.of("Asia/Kolkata");
    private static final String DEFAULT_READONLY_REFUSAL =
            "I can only answer read-only analytics questions in Phase 1 and cannot create, update, or delete records.";
    private static final String DEFAULT_EMPTY_MESSAGE =
            "No matching records were found for your question.";

    private final ChatClient sqlPlannerChatClient;
    private final SqlSafetyValidator sqlSafetyValidator;
    private final JdbcTemplate aiReadOnlyJdbcTemplate;
    private final TransactionTemplate aiReadOnlyTransactionTemplate;
    private final int statementTimeoutMs;
    private final int maxRows;

    public AiAnalyticsService(
            @Qualifier("sqlPlannerChatClient") ChatClient sqlPlannerChatClient,
            SqlSafetyValidator sqlSafetyValidator,
            @Qualifier("aiReadOnlyJdbcTemplate") JdbcTemplate aiReadOnlyJdbcTemplate,
            @Qualifier("aiReadOnlyTransactionTemplate") TransactionTemplate aiReadOnlyTransactionTemplate,
            @Value("${app.ai.query.statement-timeout-ms:5000}") int statementTimeoutMs,
            @Value("${app.ai.query.max-rows:50}") int maxRows) {
        this.sqlPlannerChatClient = sqlPlannerChatClient;
        this.sqlSafetyValidator = sqlSafetyValidator;
        this.aiReadOnlyJdbcTemplate = aiReadOnlyJdbcTemplate;
        this.aiReadOnlyTransactionTemplate = aiReadOnlyTransactionTemplate;
        this.statementTimeoutMs = Math.max(100, statementTimeoutMs);
        this.maxRows = Math.max(1, Math.min(maxRows, 200));
    }

    public AiChatResponse ask(String question) {
        if (question == null || question.isBlank()) {
            throw new BusinessValidationException("Question cannot be empty");
        }

        String trimmedQuestion = question.trim();
        log.info("AI analytics question received: {}", trimmedQuestion);

        // 1. Ask Gemini to plan a read-only SQL query and chart specification
        AiPlan plan = generatePlan(trimmedQuestion);
        if (plan == null) {
            return emptyResponse(
                    "I could not generate an analytics plan for that question. Please try rephrasing it.",
                    null,
                    null,
                    List.of(),
                    null
            );
        }

        // 2. If the AI intentionally returned no SQL (e.g., write request or off-topic question)
        if (plan.sqlQuery() == null || plan.sqlQuery().isBlank()) {
            String message = (plan.explanation() != null && !plan.explanation().isBlank())
                    ? plan.explanation().trim()
                    : DEFAULT_READONLY_REFUSAL;
            return emptyResponse(message, plan.chartTitle(), null, List.of(), null);
        }

        // 3. Strictly validate the generated SQL before touching PostgreSQL
        String validatedSql;
        try {
            validatedSql = sqlSafetyValidator.validateAndSanitize(plan.sqlQuery());
        } catch (BusinessValidationException ex) {
            log.warn("Rejected unsafe AI-generated SQL: [{}] | Reason: {}", plan.sqlQuery(), ex.getMessage());
            return emptyResponse(
                    "I couldn't safely execute that query because only single read-only SELECT queries are permitted in Phase 1.",
                    plan.chartTitle(),
                    null,
                    List.of(),
                    null
            );
        }

        // 4. Execute using the restricted read-only DataSource/TransactionTemplate
        List<Map<String, Object>> rawRows;
        try {
            rawRows = executeReadOnlyQuery(validatedSql);
        } catch (QueryTimeoutException ex) {
            log.warn("AI read-only query timed out after {} ms | SQL: {}", statementTimeoutMs, validatedSql);
            return emptyResponse(
                    "That analytics query took too long to run. Try narrowing the date range or asking a simpler question.",
                    plan.chartTitle(),
                    null,
                    List.of(),
                    validatedSql
            );
        } catch (BadSqlGrammarException ex) {
            log.warn("AI generated invalid SQL grammar | SQL: {} | Error: {}", validatedSql, ex.getMessage());
            return emptyResponse(
                    "I generated an invalid database query for that question. Please try rephrasing it.",
                    plan.chartTitle(),
                    null,
                    List.of(),
                    validatedSql
            );
        } catch (DataAccessException ex) {
            String sqlState = extractSqlState(ex);
            log.error("Database error executing AI read-only query (SQLState={}) | SQL: {} | Error: {}",
                    sqlState, validatedSql, ex.getMessage());
            String userMessage = resolveDatabaseErrorMessage(sqlState);
            return emptyResponse(userMessage, plan.chartTitle(), null, List.of(), validatedSql);
        }

        // 5. Handle empty result set gracefully
        if (rawRows == null || rawRows.isEmpty()) {
            return emptyResponse(
                    DEFAULT_EMPTY_MESSAGE,
                    plan.chartTitle(),
                    plan.xAxisKey(),
                    plan.yAxisKeys() != null ? plan.yAxisKeys() : List.of(),
                    validatedSql
            );
        }

        // 6. Normalize values and align column aliases for Flutter fl_chart
        List<Map<String, Object>> normalizedRows = normalizeRows(rawRows);
        Set<String> availableColumns = normalizedRows.get(0).keySet();
        String xAxisKey = resolveColumnKey(plan.xAxisKey(), availableColumns);
        List<String> yAxisKeys = resolveColumnKeys(plan.yAxisKeys(), availableColumns);

        AiChartType chartType = plan.chartType() != null ? plan.chartType() : AiChartType.NONE;
        if (chartType != AiChartType.NONE && yAxisKeys.isEmpty()) {
            log.debug("Downgrading chartType from {} to NONE because no matching numeric yAxisKeys were returned", chartType);
            chartType = AiChartType.NONE;
        }
        if (chartType == AiChartType.KPI && normalizedRows.size() > 1) {
            chartType = AiChartType.BAR;
        }

        String message = (plan.explanation() != null && !plan.explanation().isBlank())
                ? plan.explanation().trim()
                : "Here are the live results from your database.";

        return new AiChatResponse(
                message,
                chartType,
                plan.chartTitle(),
                xAxisKey,
                yAxisKeys,
                normalizedRows,
                validatedSql
        );
    }

    private AiPlan generatePlan(String question) {
        LocalDate todayIst = LocalDate.now(IST_ZONE);
        ZonedDateTime nowIst = ZonedDateTime.now(IST_ZONE);
        String userPrompt = String.format(
                "Current shop date/time (Asia/Kolkata): %s (%s).%nUser question: %s",
                todayIst, nowIst.getDayOfWeek(), question
        );

        try {
            return sqlPlannerChatClient.prompt()
                    .user(userPrompt)
                    .call()
                    .entity(AiPlan.class);
        } catch (Exception ex) {
            log.error("Failed to generate AI query plan from Gemini: {}", ex.getMessage(), ex);
            return null;
        }
    }

    private List<Map<String, Object>> executeReadOnlyQuery(String validatedSql) {
        return aiReadOnlyTransactionTemplate.execute(status -> {
            // Works cleanly with both direct PostgreSQL connections and Supavisor transaction pooling (port 6543)
            aiReadOnlyJdbcTemplate.execute("SET LOCAL statement_timeout = " + statementTimeoutMs);
            List<Map<String, Object>> rows = aiReadOnlyJdbcTemplate.queryForList(validatedSql);
            if (rows.size() > maxRows) {
                return new ArrayList<>(rows.subList(0, maxRows));
            }
            return rows;
        });
    }

    private List<Map<String, Object>> normalizeRows(List<Map<String, Object>> rawRows) {
        List<Map<String, Object>> result = new ArrayList<>(Math.min(rawRows.size(), maxRows));
        int limit = Math.min(rawRows.size(), maxRows);
        for (int i = 0; i < limit; i++) {
            Map<String, Object> rawRow = rawRows.get(i);
            Map<String, Object> normalized = new LinkedHashMap<>();
            for (Map.Entry<String, Object> entry : rawRow.entrySet()) {
                normalized.put(entry.getKey(), normalizeValue(entry.getValue()));
            }
            result.add(normalized);
        }
        return result;
    }

    private Object normalizeValue(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof UUID uuid) {
            return uuid.toString();
        }
        if (value instanceof Timestamp ts) {
            return ts.toInstant().atZone(IST_ZONE).toOffsetDateTime().toString();
        }
        if (value instanceof Date d) {
            return d.toLocalDate().toString();
        }
        if (value instanceof Time t) {
            return t.toLocalTime().toString();
        }
        if (value instanceof OffsetDateTime odt) {
            return odt.atZoneSameInstant(IST_ZONE).toOffsetDateTime().toString();
        }
        if (value instanceof Instant inst) {
            return inst.atZone(IST_ZONE).toOffsetDateTime().toString();
        }
        if ("org.postgresql.util.PGobject".equals(value.getClass().getName())) {
            try {
                return value.getClass().getMethod("getValue").invoke(value);
            } catch (ReflectiveOperationException ignored) {
                return value.toString();
            }
        }
        return value;
    }

    private String resolveColumnKey(String requestedKey, Set<String> availableColumns) {
        if (requestedKey == null || requestedKey.isBlank()) {
            return null;
        }
        String trimmed = requestedKey.trim();
        for (String col : availableColumns) {
            if (col.equals(trimmed) || col.equalsIgnoreCase(trimmed)) {
                return col;
            }
        }
        return trimmed;
    }

    private List<String> resolveColumnKeys(List<String> requestedKeys, Set<String> availableColumns) {
        if (requestedKeys == null || requestedKeys.isEmpty()) {
            return List.of();
        }
        List<String> resolved = new ArrayList<>();
        for (String key : requestedKeys) {
            if (key == null || key.isBlank()) {
                continue;
            }
            String trimmed = key.trim();
            String match = null;
            for (String col : availableColumns) {
                if (col.equals(trimmed) || col.equalsIgnoreCase(trimmed)) {
                    match = col;
                    break;
                }
            }
            if (match != null && !resolved.contains(match)) {
                resolved.add(match);
            }
        }
        return resolved;
    }

    private String extractSqlState(Throwable ex) {
        Throwable current = ex;
        while (current != null) {
            if (current instanceof SQLException sqlEx && sqlEx.getSQLState() != null) {
                return sqlEx.getSQLState();
            }
            current = current.getCause();
        }
        return null;
    }

    private String resolveDatabaseErrorMessage(String sqlState) {
        if ("57014".equals(sqlState)) {
            return "That analytics query took too long to run. Try narrowing the date range or asking a simpler question.";
        }
        if ("42501".equals(sqlState) || "25006".equals(sqlState)) {
            return "Database access denied: only read-only SELECT access on inventory tables is allowed.";
        }
        if ("42P01".equals(sqlState) || "42703".equals(sqlState) || "42601".equals(sqlState)) {
            return "I generated an invalid database query for that question. Please try rephrasing it.";
        }
        return "I couldn't run that query against the read-only analytics database right now. Please check database configuration and try again.";
    }

    private AiChatResponse emptyResponse(
            String message,
            String chartTitle,
            String xAxisKey,
            List<String> yAxisKeys,
            String executedSql) {
        return new AiChatResponse(
                message,
                AiChartType.NONE,
                chartTitle,
                xAxisKey,
                yAxisKeys != null ? yAxisKeys : List.of(),
                List.of(),
                executedSql
        );
    }
}
