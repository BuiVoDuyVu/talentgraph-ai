package com.talentgraph.ai.shared.health;

import javax.sql.DataSource;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.jdbc.core.JdbcTemplate;

@ConditionalOnBean(DataSource.class)
public final class DatabaseReadinessIndicator implements ReadinessIndicator {
    private final JdbcTemplate jdbc;

    public DatabaseReadinessIndicator(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public String name() {
        return "database";
    }

    @Override
    public boolean isReady() {
        try {
            return Integer.valueOf(1).equals(jdbc.queryForObject("SELECT 1", Integer.class))
                    && Integer.valueOf(1).equals(jdbc.queryForObject(
                            "SELECT 1 FROM pg_extension WHERE extname = 'vector'", Integer.class));
        } catch (RuntimeException unavailable) {
            return false;
        }
    }
}
