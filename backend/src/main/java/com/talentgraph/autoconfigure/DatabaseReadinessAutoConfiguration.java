package com.talentgraph.autoconfigure;

import com.talentgraph.ai.shared.health.DatabaseReadinessIndicator;
import javax.sql.DataSource;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.jdbc.JdbcTemplateAutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;

@AutoConfiguration(after = JdbcTemplateAutoConfiguration.class)
@ConditionalOnBean(DataSource.class)
public class DatabaseReadinessAutoConfiguration {
    @Bean
    DatabaseReadinessIndicator databaseReadinessIndicator(JdbcTemplate jdbc) {
        return new DatabaseReadinessIndicator(jdbc);
    }
}
