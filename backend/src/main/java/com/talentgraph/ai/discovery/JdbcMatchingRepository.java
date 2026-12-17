package com.talentgraph.ai.discovery;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import com.talentgraph.ai.discovery.MatchingEngine.CandidateEvidence;
import com.talentgraph.ai.discovery.MatchingEngine.CandidateSkillFact;
import com.talentgraph.ai.discovery.MatchingEngine.JobCandidate;
import com.talentgraph.ai.discovery.MatchingEngine.SkillKey;
import com.talentgraph.ai.discovery.SemanticQueryEmbedding.Model;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.context.annotation.Lazy;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcMatchingRepository {

    private final JdbcTemplate jdbc;
    private final ObjectReader requirements;

    JdbcMatchingRepository(@Lazy JdbcTemplate jdbc, ObjectMapper mapper) {
        this.jdbc = jdbc;
        this.requirements = mapper.readerForListOf(JobPublic.Requirement.class);
    }

    Optional<CandidateEvidence> findLiveCandidateEvidence(UUID accountId) {
        List<ProfileHeader> headers = jdbc.query(
            """
            SELECT id, revision, location, experience_band
            FROM profile
            WHERE account_id = ? AND revoked_at IS NULL
            """,
            (row, index) ->
                new ProfileHeader(
                    row.getObject("id", UUID.class),
                    row.getLong("revision"),
                    row.getString("location"),
                    row.getString("experience_band")
                ),
            accountId
        );
        if (headers.isEmpty()) return Optional.empty();
        ProfileHeader header = headers.getFirst();
        Map<SkillKey, CandidateSkillFact> skills = new LinkedHashMap<>();
        jdbc.query(
            """
            SELECT canonical_skill_id, taxonomy_version, assertion_status, value
            FROM profile_fact
            WHERE profile_id = ?
              AND fact_type = 'SKILL'
              AND canonical_skill_id IS NOT NULL
              AND taxonomy_version IS NOT NULL
            ORDER BY canonical_skill_id ASC, taxonomy_version ASC
            """,
            row -> {
                UUID skillId = row.getObject("canonical_skill_id", UUID.class);
                String taxonomy = row.getString("taxonomy_version");
                String status = row.getString("assertion_status");
                String value = row.getString("value");
                skills.put(
                    new SkillKey(skillId, taxonomy),
                    new CandidateSkillFact(skillId, taxonomy, status, value)
                );
            },
            header.id()
        );
        return Optional.of(
            new CandidateEvidence(
                header.id(),
                header.revision(),
                header.location(),
                header.experienceBand(),
                skills
            )
        );
    }

    List<JobCandidate> loadEligibleJobCandidates(
        CandidateEvidence candidate,
        Model activeModel,
        int poolSize
    ) {
        if (activeModel == null) {
            return jdbc.query(
                """
                SELECT j.id, j.company_id, j.title, j.description, j.requirements_text, j.requirements,
                       j.location, j.employment_type, j.experience_band, j.published_at, j.content_revision
                FROM job j
                JOIN company c ON c.id = j.company_id
                JOIN search_document sd ON sd.job_id = j.id
                WHERE c.enabled
                  AND j.state = 'PUBLISHED'
                  AND j.cleared_content_revision = j.content_revision
                  AND sd.job_id IS NOT NULL
                  AND sd.source_revision = j.content_revision
                  AND sd.projection_version = ?
                ORDER BY j.published_at DESC, j.id DESC
                LIMIT ?
                """,
                (row, index) -> new JobCandidate(JdbcSearchCorpus.job(row, requirements), null),
                DiscoveryProjectionPort.PROJECTION_VERSION,
                poolSize
            );
        }
        String sql = """
            WITH profile_vec AS MATERIALIZED (
                SELECT pe.vec AS vec
                FROM search_document psd
                JOIN embedding pe ON pe.document_id = psd.id
                WHERE psd.profile_id = ?
                  AND psd.source_revision = ?
                  AND psd.projection_version = ?
                  AND pe.model_version = ?
                  AND pe.dimensions = ?
                  AND pe.content_hash = psd.content_hash
                  AND vector_dims(pe.vec) = ?
                  AND vector_norm(pe.vec) > 0
                  AND (pe.vec <=> pe.vec) > '-Infinity'::float8
                  AND (pe.vec <=> pe.vec) < 'Infinity'::float8
                LIMIT 1
            ),
            job_pool AS MATERIALIZED (
                SELECT j.id, j.company_id, j.title, j.description, j.requirements_text, j.requirements,
                       j.location, j.employment_type, j.experience_band, j.published_at, j.content_revision,
                       sd.id AS doc_id, sd.content_hash AS doc_hash
                FROM job j
                JOIN company c ON c.id = j.company_id
                JOIN search_document sd ON sd.job_id = j.id
                WHERE c.enabled
                  AND j.state = 'PUBLISHED'
                  AND j.cleared_content_revision = j.content_revision
                  AND sd.job_id IS NOT NULL
                  AND sd.source_revision = j.content_revision
                  AND sd.projection_version = ?
                ORDER BY j.published_at DESC, j.id DESC
                LIMIT ?
            ),
            scored AS (
                SELECT jp.*,
                       CASE
                           WHEN pv.vec IS NOT NULL
                            AND je.vec IS NOT NULL
                            AND vector_dims(je.vec) = vector_dims(pv.vec)
                           THEN je.vec <=> pv.vec
                       END AS raw_distance
                FROM job_pool jp
                LEFT JOIN profile_vec pv ON TRUE
                LEFT JOIN embedding je
                  ON je.document_id = jp.doc_id
                 AND je.model_version = ?
                 AND je.dimensions = ?
                 AND je.content_hash = jp.doc_hash
                 AND vector_dims(je.vec) = ?
                 AND vector_norm(je.vec) > 0
                 AND (je.vec <=> je.vec) > '-Infinity'::float8
                 AND (je.vec <=> je.vec) < 'Infinity'::float8
            )
            SELECT id, company_id, title, description, requirements_text, requirements,
                   location, employment_type, experience_band, published_at, content_revision,
                   CASE
                       WHEN raw_distance > '-Infinity'::float8 AND raw_distance < 'Infinity'::float8
                       THEN ROUND(GREATEST(0.0, LEAST(2.0, raw_distance))::numeric, 6)
                   END AS cosine_distance
            FROM scored
            """;
        List<Object> args = new ArrayList<>(11);
        args.add(candidate.profileId());
        args.add(candidate.revision());
        args.add(DiscoveryProjectionPort.PROJECTION_VERSION);
        args.add(activeModel.space());
        args.add(activeModel.dimensions());
        args.add(activeModel.dimensions());
        args.add(DiscoveryProjectionPort.PROJECTION_VERSION);
        args.add(poolSize);
        args.add(activeModel.space());
        args.add(activeModel.dimensions());
        args.add(activeModel.dimensions());
        return jdbc.query(
            sql,
            (row, index) ->
                new JobCandidate(
                    JdbcSearchCorpus.job(row, requirements),
                    row.getBigDecimal("cosine_distance")
                ),
            args.toArray()
        );
    }

    Optional<JobCandidate> findEligibleJobCandidateById(
        CandidateEvidence candidate,
        UUID jobId,
        Model activeModel
    ) {
        if (activeModel == null) {
            List<JobCandidate> rows = jdbc.query(
                """
                SELECT j.id, j.company_id, j.title, j.description, j.requirements_text, j.requirements,
                       j.location, j.employment_type, j.experience_band, j.published_at, j.content_revision
                FROM job j
                JOIN company c ON c.id = j.company_id
                WHERE j.id = ?
                  AND c.enabled
                  AND j.state = 'PUBLISHED'
                  AND j.cleared_content_revision = j.content_revision
                """,
                (row, index) -> new JobCandidate(JdbcSearchCorpus.job(row, requirements), null),
                jobId
            );
            return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
        }
        String sql = """
            WITH profile_vec AS MATERIALIZED (
                SELECT pe.vec AS vec
                FROM search_document psd
                JOIN embedding pe ON pe.document_id = psd.id
                WHERE psd.profile_id = ?
                  AND psd.source_revision = ?
                  AND psd.projection_version = ?
                  AND pe.model_version = ?
                  AND pe.dimensions = ?
                  AND pe.content_hash = psd.content_hash
                  AND vector_dims(pe.vec) = ?
                  AND vector_norm(pe.vec) > 0
                  AND (pe.vec <=> pe.vec) > '-Infinity'::float8
                  AND (pe.vec <=> pe.vec) < 'Infinity'::float8
                LIMIT 1
            ),
            target_job AS MATERIALIZED (
                SELECT j.id, j.company_id, j.title, j.description, j.requirements_text, j.requirements,
                       j.location, j.employment_type, j.experience_band, j.published_at, j.content_revision,
                       sd.id AS doc_id, sd.content_hash AS doc_hash
                FROM job j
                JOIN company c ON c.id = j.company_id
                LEFT JOIN search_document sd
                  ON sd.job_id = j.id
                 AND sd.source_revision = j.content_revision
                 AND sd.projection_version = ?
                WHERE j.id = ?
                  AND c.enabled
                  AND j.state = 'PUBLISHED'
                  AND j.cleared_content_revision = j.content_revision
            ),
            scored AS (
                SELECT tj.*,
                       CASE
                           WHEN pv.vec IS NOT NULL
                            AND je.vec IS NOT NULL
                            AND vector_dims(je.vec) = vector_dims(pv.vec)
                           THEN je.vec <=> pv.vec
                       END AS raw_distance
                FROM target_job tj
                LEFT JOIN profile_vec pv ON TRUE
                LEFT JOIN embedding je
                  ON je.document_id = tj.doc_id
                 AND je.model_version = ?
                 AND je.dimensions = ?
                 AND je.content_hash = tj.doc_hash
                 AND vector_dims(je.vec) = ?
                 AND vector_norm(je.vec) > 0
                 AND (je.vec <=> je.vec) > '-Infinity'::float8
                 AND (je.vec <=> je.vec) < 'Infinity'::float8
            )
            SELECT id, company_id, title, description, requirements_text, requirements,
                   location, employment_type, experience_band, published_at, content_revision,
                   CASE
                       WHEN raw_distance > '-Infinity'::float8 AND raw_distance < 'Infinity'::float8
                       THEN ROUND(GREATEST(0.0, LEAST(2.0, raw_distance))::numeric, 6)
                   END AS cosine_distance
            FROM scored
            """;
        List<Object> args = new ArrayList<>(11);
        args.add(candidate.profileId());
        args.add(candidate.revision());
        args.add(DiscoveryProjectionPort.PROJECTION_VERSION);
        args.add(activeModel.space());
        args.add(activeModel.dimensions());
        args.add(activeModel.dimensions());
        args.add(DiscoveryProjectionPort.PROJECTION_VERSION);
        args.add(jobId);
        args.add(activeModel.space());
        args.add(activeModel.dimensions());
        args.add(activeModel.dimensions());
        List<JobCandidate> rows = jdbc.query(
            sql,
            (row, index) ->
                new JobCandidate(
                    JdbcSearchCorpus.job(row, requirements),
                    row.getBigDecimal("cosine_distance")
                ),
            args.toArray()
        );
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    private record ProfileHeader(UUID id, long revision, String location, String experienceBand) {}
}
