package com.talentgraph.ai.discovery;

import java.util.UUID;
import org.springframework.context.annotation.Lazy;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DiscoveryProjectionPort {
    private final JdbcTemplate db;

    public DiscoveryProjectionPort(@Lazy JdbcTemplate db) {
        this.db = db;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public int invalidateProfileProjection(UUID profileId) {
        // embedding rows cascade on delete of search_document.
        return db.update("DELETE FROM search_document WHERE profile_id = ?", profileId);
    }
}
