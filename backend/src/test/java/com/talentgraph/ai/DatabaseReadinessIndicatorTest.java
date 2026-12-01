package com.talentgraph.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.talentgraph.ai.shared.health.DatabaseReadinessIndicator;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;

class DatabaseReadinessIndicatorTest {
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final DatabaseReadinessIndicator indicator = new DatabaseReadinessIndicator(jdbc);
    private static final String VECTOR = "SELECT 1 FROM pg_extension WHERE extname = 'vector'";

    @Test
    void readyWithConnectionAndVector() {
        when(jdbc.queryForObject("SELECT 1", Integer.class)).thenReturn(1);
        when(jdbc.queryForObject(VECTOR, Integer.class)).thenReturn(1);
        assertThat(indicator.isReady()).isTrue();
    }

    @Test
    void missingExtensionFailsClosed() {
        when(jdbc.queryForObject("SELECT 1", Integer.class)).thenReturn(1);
        when(jdbc.queryForObject(VECTOR, Integer.class)).thenThrow(new EmptyResultDataAccessException(1));
        assertThat(indicator.isReady()).isFalse();
    }

    @Test
    void connectionFailureFailsClosed() {
        when(jdbc.queryForObject("SELECT 1", Integer.class))
                .thenThrow(new DataAccessResourceFailureException("unavailable"));
        assertThat(indicator.isReady()).isFalse();
    }
}
