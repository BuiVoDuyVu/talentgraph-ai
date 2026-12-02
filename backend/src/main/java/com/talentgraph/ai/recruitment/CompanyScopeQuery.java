package com.talentgraph.ai.recruitment;

import static com.talentgraph.ai.shared.api.ApiErrorCode.NOT_FOUND;

import com.talentgraph.ai.shared.api.ApiException;
import com.talentgraph.ai.shared.ports.CompanyScopeAuthorizer;
import java.util.UUID;
import org.springframework.context.annotation.Lazy;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Read-only port exposing active company & recruiter membership authorization via shared SPI
 * without introducing cross-module dependency cycles.
 */
@Service
public class CompanyScopeQuery implements CompanyScopeAuthorizer {
    private final JdbcTemplate db;

    public CompanyScopeQuery(@Lazy JdbcTemplate db) {
        this.db = db;
    }

    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public void requireActiveCompanyMember(UUID companyId, UUID recruiterAccountId) {
        var rows = db.queryForList("""
                SELECT 1
                FROM company c
                JOIN membership m ON m.company_id = c.id
                WHERE c.id = ? AND c.enabled = TRUE
                  AND m.account_id = ? AND m.active = TRUE
                """, Integer.class, companyId, recruiterAccountId);
        if (rows.isEmpty()) {
            throw new ApiException(NOT_FOUND, null);
        }
    }
}
