-- TG-047: DB & Vector Index Optimization (forward-only; V1-V9 untouched).
CREATE EXTENSION IF NOT EXISTS pg_trgm WITH SCHEMA public;

-- Partial expression HNSW index for 1536-dim embeddings (embedding.vec is untyped vector in V4).
-- Keeps e.model_version parameterized at query time and skips non-1536 rows cleanly.
CREATE INDEX embedding_vec_hnsw_1536
    ON public.embedding
    USING hnsw ((vec::vector(1536)) vector_cosine_ops)
    WITH (m = 16, ef_construction = 64)
    WHERE dimensions = 1536;

-- Composite index supporting (model_version, dimensions, content_hash) lookups and index-only document_id scans.
CREATE INDEX embedding_model_dim_hash
    ON public.embedding (model_version, dimensions, content_hash)
    INCLUDE (document_id);

-- Secondary partial B-tree indexes aligned with AuditTrailService.listRedacted() predicates.
CREATE INDEX audit_event_redacted_action_id
    ON public.audit_event (action_type, id)
    WHERE reason_code IS NOT NULL;

CREATE INDEX audit_event_redacted_target_id
    ON public.audit_event (target_ref, id)
    WHERE reason_code IS NOT NULL;

CREATE INDEX audit_event_redacted_occurred_id
    ON public.audit_event (occurred_at, id)
    WHERE reason_code IS NOT NULL;

-- GIN index for canonical skill array containment queries (canonical_skill_ids @> ?::uuid[]).
CREATE INDEX search_document_canonical_skills_gin
    ON public.search_document
    USING gin (canonical_skill_ids);

-- Trigram GIN expression index aligned with lower(sd.location) LIKE lower(?) ESCAPE '\'.
CREATE INDEX search_document_location_trgm
    ON public.search_document
    USING gin (lower(location) gin_trgm_ops)
    WHERE location IS NOT NULL;
