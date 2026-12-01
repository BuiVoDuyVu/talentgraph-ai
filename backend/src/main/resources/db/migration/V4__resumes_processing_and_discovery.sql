CREATE TABLE resume (
    id UUID PRIMARY KEY,
    profile_id UUID NOT NULL REFERENCES profile(id),
    request_key UUID NOT NULL,
    object_key TEXT NOT NULL UNIQUE,
    content_digest CHAR(64) NOT NULL,
    source_revision BIGINT NOT NULL DEFAULT 0 CHECK (source_revision >= 0),
    media_type TEXT NOT NULL CHECK (media_type IN ('application/pdf', 'application/vnd.openxmlformats-officedocument.wordprocessingml.document')),
    byte_size INTEGER NOT NULL CHECK (byte_size BETWEEN 1 AND 10485760),
    revoked_at TIMESTAMPTZ,
    uploaded_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (profile_id, request_key),
    UNIQUE (profile_id, id)
);

CREATE TABLE processing_job (
    id UUID PRIMARY KEY,
    resume_id UUID NOT NULL REFERENCES resume(id),
    processing_version INTEGER NOT NULL CHECK (processing_version >= 1),
    state TEXT NOT NULL CHECK (state IN ('PENDING', 'PROCESSING', 'COMPLETED', 'FAILED', 'CANCELLED')),
    generation BIGINT NOT NULL DEFAULT 0 CHECK (generation >= 0),
    attempts INTEGER NOT NULL DEFAULT 0 CHECK (attempts >= 0),
    lease_until TIMESTAMPTZ,
    next_attempt_at TIMESTAMPTZ,
    safe_reason TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (resume_id, processing_version),
    CHECK (state <> 'PROCESSING' OR (lease_until IS NOT NULL AND generation > 0))
);

CREATE TABLE extraction (
    processing_job_id UUID PRIMARY KEY REFERENCES processing_job(id),
    source_revision BIGINT NOT NULL DEFAULT 0 CHECK (source_revision >= 0),
    schema_version TEXT NOT NULL,
    prompt_version TEXT NOT NULL,
    model_version TEXT NOT NULL,
    taxonomy_version TEXT NOT NULL,
    payload_json JSONB NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE search_document (
    id UUID PRIMARY KEY,
    profile_id UUID REFERENCES profile(id),
    job_id UUID REFERENCES job(id),
    authorized_text TEXT NOT NULL,
    source_revision BIGINT NOT NULL DEFAULT 0 CHECK (source_revision >= 0),
    content_hash CHAR(64) NOT NULL,
    fts_vector TSVECTOR NOT NULL,
    projection_version TEXT NOT NULL,
    canonical_skill_ids UUID[] NOT NULL DEFAULT '{}',
    experience_band TEXT,
    location TEXT,
    employment_type TEXT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CHECK (num_nonnulls(profile_id, job_id) = 1)
);

CREATE TABLE embedding (
    document_id UUID NOT NULL REFERENCES search_document(id) ON DELETE CASCADE,
    model_version TEXT NOT NULL,
    content_hash CHAR(64) NOT NULL,
    vec vector NOT NULL,
    dimensions INTEGER NOT NULL CHECK (dimensions > 0),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (document_id, model_version, content_hash),
    CHECK (vector_dims(vec) = dimensions),
    CHECK (vector_norm(vec) > 0)
);

ALTER TABLE profile_fact ADD FOREIGN KEY (extraction_id) REFERENCES extraction(processing_job_id);
ALTER TABLE cleanup ADD FOREIGN KEY (resume_id) REFERENCES resume(id);
ALTER TABLE cleanup ADD FOREIGN KEY (profile_id, resume_id) REFERENCES resume(profile_id, id);
CREATE UNIQUE INDEX search_profile ON search_document (profile_id) WHERE profile_id IS NOT NULL;
CREATE UNIQUE INDEX search_job ON search_document (job_id) WHERE job_id IS NOT NULL;
