package com.metalutensils.stockinout.service;

import com.metalutensils.stockinout.exception.BusinessValidationException;
import org.springframework.stereotype.Component;

import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Validates AI-generated SQL to guarantee strictly read-only, single-statement PostgreSQL queries.
 * Acts as a defense-in-depth guardrail alongside the read-only Supabase database role.
 */
@Component
public class SqlSafetyValidator {

    private static final Pattern MARKDOWN_FENCE_PATTERN =
            Pattern.compile("^```(?:sql|postgresql)?\\s*(.*?)\\s*```$", Pattern.DOTALL | Pattern.CASE_INSENSITIVE);

    private static final Pattern START_ALLOWED_PATTERN =
            Pattern.compile("^\\s*(SELECT|WITH)\\b", Pattern.CASE_INSENSITIVE);

    private static final Pattern LOCKING_READ_PATTERN =
            Pattern.compile("\\bFOR\\s+(UPDATE|SHARE|NO\\s+KEY\\s+UPDATE|KEY\\s+SHARE)\\b", Pattern.CASE_INSENSITIVE);

    private static final Pattern IDENTIFIER_TOKEN_PATTERN =
            Pattern.compile("\\b([a-zA-Z_][a-zA-Z0-9_]*)\\b");

    private static final Set<String> FORBIDDEN_TOKENS = Set.of(
            // DML / DDL / DCL / TCL / utility commands
            "insert", "update", "delete", "drop", "alter", "truncate", "create",
            "replace", "merge", "grant", "revoke", "commit", "rollback", "savepoint",
            "set", "reset", "copy", "call", "do", "execute", "prepare", "deallocate",
            "vacuum", "analyze", "reindex", "cluster", "lock", "listen", "notify",
            "discard", "comment", "security", "owner", "into", "explain", "show",
            "reassign", "refresh", "import",
            // Dangerous PostgreSQL functions / side-effects
            "pg_sleep", "pg_terminate_backend", "pg_cancel_backend",
            "pg_read_file", "pg_read_binary_file", "pg_write_file", "pg_ls_dir",
            "set_config", "dblink", "dblink_exec", "lo_import", "lo_export",
            // System and internal Supabase schemas
            "pg_catalog", "information_schema", "auth", "storage", "vault",
            "supabase_functions", "pgsodium", "extensions"
    );

    public String validateAndSanitize(String rawSql) {
        if (rawSql == null || rawSql.isBlank()) {
            throw new BusinessValidationException("Generated SQL query is empty");
        }

        String sql = stripMarkdownFences(rawSql.trim());

        // Reject comments outside string literals (prevents hidden keyword smuggling)
        String masked = maskSingleQuotedLiteralsAndCheckComments(sql);

        // Strip a single trailing semicolon; reject any additional semicolons (multi-statement)
        String trimmedSql = sql.trim();
        String trimmedMasked = masked.trim();
        if (trimmedMasked.endsWith(";")) {
            trimmedSql = trimmedSql.substring(0, trimmedSql.length() - 1).trim();
            trimmedMasked = trimmedMasked.substring(0, trimmedMasked.length() - 1).trim();
        }
        if (trimmedMasked.isEmpty()) {
            throw new BusinessValidationException("Generated SQL query is empty");
        }
        if (trimmedMasked.indexOf(';') >= 0) {
            throw new BusinessValidationException("Multiple SQL statements are not allowed");
        }

        if (!START_ALLOWED_PATTERN.matcher(trimmedMasked).find()) {
            throw new BusinessValidationException("Only read-only SELECT or WITH queries are permitted");
        }

        if (LOCKING_READ_PATTERN.matcher(trimmedMasked).find()) {
            throw new BusinessValidationException("Locking SELECT clauses (FOR UPDATE/SHARE) are not permitted");
        }

        Matcher tokenMatcher = IDENTIFIER_TOKEN_PATTERN.matcher(trimmedMasked);
        while (tokenMatcher.find()) {
            String token = tokenMatcher.group(1).toLowerCase();
            if (FORBIDDEN_TOKENS.contains(token)) {
                throw new BusinessValidationException("Disallowed SQL keyword or schema detected: " + token.toUpperCase());
            }
        }

        return trimmedSql;
    }

    private String stripMarkdownFences(String sql) {
        Matcher matcher = MARKDOWN_FENCE_PATTERN.matcher(sql);
        if (matcher.matches()) {
            return matcher.group(1).trim();
        }
        return sql;
    }

    /**
     * Masks single-quoted SQL string literals as '' so searches like ILIKE '%delete%'
     * do not cause false positives, while rejecting SQL comments and dollar-quoted strings
     * outside single quotes.
     */
    private String maskSingleQuotedLiteralsAndCheckComments(String sql) {
        StringBuilder out = new StringBuilder(sql.length());
        int len = sql.length();
        boolean inString = false;

        for (int i = 0; i < len; i++) {
            char c = sql.charAt(i);
            char next = (i + 1 < len) ? sql.charAt(i + 1) : '\0';

            if (inString) {
                if (c == '\'') {
                    if (next == '\'') {
                        // Escaped quote '' inside string literal
                        i++;
                    } else {
                        inString = false;
                        out.append('\'');
                    }
                }
                continue;
            }

            if (c == '-' && next == '-') {
                throw new BusinessValidationException("SQL line comments (--) are not permitted");
            }
            if (c == '/' && next == '*') {
                throw new BusinessValidationException("SQL block comments (/* */) are not permitted");
            }
            if (c == '$' && (next == '$' || Character.isLetter(next) || next == '_')) {
                throw new BusinessValidationException("Dollar-quoted SQL strings are not permitted");
            }
            if (c == '\'') {
                inString = true;
                out.append('\'');
                continue;
            }

            out.append(c);
        }

        if (inString) {
            throw new BusinessValidationException("Unterminated string literal in generated SQL");
        }

        return out.toString();
    }
}
