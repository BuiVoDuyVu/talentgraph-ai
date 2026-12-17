package com.talentgraph.ai.discovery;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectReader;
import com.talentgraph.ai.discovery.JdbcKeywordSearchRepository.ProfileRow;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.dao.DataRetrievalFailureException;

final class JdbcSearchCorpus {

    static final Corpus JOB = new Corpus(
        "j.id",
        "job j",
        """
        j.id, j.company_id, j.title, j.description, j.requirements_text, j.requirements,
        j.location, j.employment_type, j.experience_band, j.published_at, j.content_revision
        """,
        """
        FROM job j JOIN company c ON c.id = j.company_id JOIN search_document sd ON sd.job_id = j.id
        """,
        """
        c.enabled AND j.state = 'PUBLISHED' AND j.cleared_content_revision = j.content_revision
        AND sd.job_id IS NOT NULL AND sd.source_revision = j.content_revision
        """
    );

    static final Corpus PROFILE = new Corpus(
        "p.id",
        "profile p",
        "p.id, p.headline, p.location, p.experience_band",
        """
        FROM profile p JOIN account a ON a.id = p.account_id JOIN search_document sd ON sd.profile_id = p.id
        """,
        """
        p.revoked_at IS NULL AND p.synthetic_fixture AND p.fixture_provenance_hash IS NOT NULL
        AND p.discovery_opt_in AND a.role = 'CANDIDATE' AND a.enabled
        AND sd.profile_id IS NOT NULL AND sd.source_revision = p.revision
        """
    );

    private JdbcSearchCorpus() {}

    record Corpus(String id, String table, String fields, String from, String eligibility) {}

    static void appendEligibility(StringBuilder sql, List<Object> args, Corpus corpus) {
        sql.append(" WHERE ").append(corpus.eligibility()).append(" AND sd.projection_version = ? ");
        args.add(DiscoveryProjectionPort.PROJECTION_VERSION);
    }

    static void appendFilters(StringBuilder sql, List<Object> args, SearchFilters filters) {
        if (!filters.skills().isEmpty()) {
            predicate(sql, args, " AND sd.canonical_skill_ids @> ?::uuid[] ", filters.skillArray());
        }
        predicate(sql, args, " AND sd.experience_band = ? ", filters.experienceBand());
        predicate(sql, args, " AND sd.employment_type = ? ", filters.employmentType());
        if (filters.location() != null) {
            predicate(
                sql,
                args,
                " AND lower(sd.location) LIKE lower(?) ESCAPE '\\' ",
                SearchFilters.likeSubstring(filters.location())
            );
        }
    }

    private static void predicate(StringBuilder sql, List<Object> args, String condition, String value) {
        if (value == null) return;
        sql.append(condition);
        args.add(value);
    }

    static JobPublic job(ResultSet row, ObjectReader requirements) throws SQLException {
        try {
            return new JobPublic(
                row.getObject("id", UUID.class),
                row.getObject("company_id", UUID.class),
                row.getString("title"),
                row.getString("description"),
                row.getString("requirements_text"),
                requirements.readValue(row.getString("requirements")),
                row.getString("location"),
                row.getString("employment_type"),
                row.getString("experience_band"),
                row.getObject("published_at", OffsetDateTime.class).toInstant(),
                row.getLong("content_revision")
            );
        } catch (JsonProcessingException invalid) {
            throw new DataRetrievalFailureException("Stored job requirements are unavailable");
        }
    }

    static ProfileRow profile(ResultSet row) throws SQLException {
        return new ProfileRow(
            row.getObject("id", UUID.class),
            row.getString("headline"),
            row.getString("location"),
            row.getString("experience_band")
        );
    }
}
