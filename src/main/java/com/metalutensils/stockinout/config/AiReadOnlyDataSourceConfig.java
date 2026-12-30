package com.metalutensils.stockinout.config;

import com.zaxxer.hikari.HikariDataSource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.jdbc.DataSourceProperties;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;

@Slf4j
@Configuration
public class AiReadOnlyDataSourceConfig {

    @Primary
    @Bean
    @ConfigurationProperties("spring.datasource")
    public DataSourceProperties primaryDataSourceProperties() {
        return new DataSourceProperties();
    }

    @Primary
    @Bean(name = "dataSource")
    @ConfigurationProperties("spring.datasource.hikari")
    public HikariDataSource primaryDataSource(
            @Qualifier("primaryDataSourceProperties") DataSourceProperties properties) {
        return properties.initializeDataSourceBuilder()
                .type(HikariDataSource.class)
                .build();
    }

    @Bean(name = "aiReadOnlyDataSourceProperties")
    @ConfigurationProperties("app.ai.datasource")
    public DataSourceProperties aiReadOnlyDataSourceProperties() {
        return new DataSourceProperties();
    }

    @Bean(name = "aiReadOnlyDataSource")
    @ConfigurationProperties("app.ai.datasource.hikari")
    public HikariDataSource aiReadOnlyDataSource(
            @Qualifier("aiReadOnlyDataSourceProperties") DataSourceProperties aiProps,
            @Qualifier("primaryDataSourceProperties") DataSourceProperties primaryProps) {
        // Reuse the exact main datasource URL (no separate AI_DB_URL required)
        if (aiProps.getUrl() == null || aiProps.getUrl().isBlank()) {
            aiProps.setUrl(primaryProps.getUrl());
        }
        HikariDataSource ds = aiProps.initializeDataSourceBuilder()
                .type(HikariDataSource.class)
                .build();
        ds.setReadOnly(true);

        if (aiProps.getPassword() == null || aiProps.getPassword().isBlank()) {
            log.warn("AI_DB_PASSWORD is not configured. Create ai_readonly_user in Supabase using "
                    + "src/main/resources/sql/ai_readonly_role.sql and set AI_DB_PASSWORD before calling POST /api/v1/ai/ask.");
        }
        if (aiProps.getUsername() != null && aiProps.getUsername().equalsIgnoreCase(primaryProps.getUsername())) {
            log.warn("AI read-only datasource is using the same username ('{}') as the primary read-write datasource! "
                    + "Switch AI_DB_USERNAME to a dedicated SELECT-only role (ai_readonly_user) in production.",
                    aiProps.getUsername());
        }
        log.info("Configured restricted read-only DataSource for AI analytics reusing main DB URL (user: {})", aiProps.getUsername());
        return ds;
    }

    @Bean(name = "aiReadOnlyJdbcTemplate")
    public JdbcTemplate aiReadOnlyJdbcTemplate(
            @Qualifier("aiReadOnlyDataSource") DataSource aiReadOnlyDataSource,
            @Value("${app.ai.query.statement-timeout-ms:5000}") int statementTimeoutMs,
            @Value("${app.ai.query.max-rows:50}") int maxRows) {
        JdbcTemplate jdbcTemplate = new JdbcTemplate(aiReadOnlyDataSource);
        int timeoutSeconds = Math.max(1, (int) Math.ceil(statementTimeoutMs / 1000.0));
        jdbcTemplate.setQueryTimeout(timeoutSeconds);
        jdbcTemplate.setMaxRows(maxRows);
        return jdbcTemplate;
    }

    @Bean(name = "aiReadOnlyTransactionManager")
    public PlatformTransactionManager aiReadOnlyTransactionManager(
            @Qualifier("aiReadOnlyDataSource") DataSource aiReadOnlyDataSource) {
        return new DataSourceTransactionManager(aiReadOnlyDataSource);
    }

    @Bean(name = "aiReadOnlyTransactionTemplate")
    public TransactionTemplate aiReadOnlyTransactionTemplate(
            @Qualifier("aiReadOnlyTransactionManager") PlatformTransactionManager transactionManager,
            @Value("${app.ai.query.statement-timeout-ms:5000}") int statementTimeoutMs) {
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setReadOnly(true);
        template.setTimeout(Math.max(1, (int) Math.ceil(statementTimeoutMs / 1000.0)));
        return template;
    }
}
