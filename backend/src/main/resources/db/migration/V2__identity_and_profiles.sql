CREATE TABLE account (
    id UUID PRIMARY KEY,
    login TEXT NOT NULL UNIQUE CHECK (login = lower(btrim(login)) AND login <> ''),
    password_digest TEXT NOT NULL,
    role TEXT NOT NULL CHECK (role IN ('CANDIDATE', 'RECRUITER', 'ADMIN')),
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    session_epoch BIGINT NOT NULL DEFAULT 0 CHECK (session_epoch >= 0),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE session (
    id UUID PRIMARY KEY,
    account_id UUID NOT NULL REFERENCES account(id),
    verifier_digest TEXT NOT NULL UNIQUE,
    epoch_at_issue BIGINT NOT NULL DEFAULT 0 CHECK (epoch_at_issue >= 0),
    issued_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    expires_at TIMESTAMPTZ NOT NULL,
    revoked_at TIMESTAMPTZ
);

CREATE TABLE profile (
    id UUID PRIMARY KEY,
    account_id UUID NOT NULL REFERENCES account(id) UNIQUE,
    headline TEXT NOT NULL,
    location TEXT,
    experience_band TEXT CHECK (experience_band IN ('ENTRY', 'MID', 'SENIOR')),
    synthetic_fixture BOOLEAN NOT NULL DEFAULT FALSE,
    fixture_provenance_hash TEXT,
    discovery_opt_in BOOLEAN NOT NULL DEFAULT FALSE,
    revision BIGINT NOT NULL DEFAULT 0 CHECK (revision >= 0),
    revoked_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CHECK (NOT discovery_opt_in OR (synthetic_fixture AND fixture_provenance_hash IS NOT NULL AND revoked_at IS NULL))
);

CREATE TABLE profile_fact (
    id UUID PRIMARY KEY,
    profile_id UUID NOT NULL REFERENCES profile(id),
    extraction_id UUID,
    fact_type TEXT NOT NULL CHECK (fact_type IN ('SKILL', 'EXPERIENCE', 'EDUCATION', 'PROJECT', 'CERTIFICATE', 'LANGUAGE')),
    canonical_skill_id UUID,
    taxonomy_version TEXT,
    assertion_status TEXT NOT NULL CHECK (assertion_status IN ('SUPPORTED', 'CONFIRMED_MISSING')),
    value TEXT NOT NULL,
    provenance_kind TEXT NOT NULL CHECK (provenance_kind IN ('EXTRACTION_ACCEPTED', 'OWNER_AUTHORED')),
    evidence_path TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CHECK ((provenance_kind = 'EXTRACTION_ACCEPTED' AND assertion_status = 'SUPPORTED' AND extraction_id IS NOT NULL AND evidence_path IS NOT NULL) OR (provenance_kind = 'OWNER_AUTHORED' AND extraction_id IS NULL AND evidence_path IS NULL)),
    CHECK ((fact_type = 'SKILL' AND canonical_skill_id IS NOT NULL AND taxonomy_version IS NOT NULL) OR (fact_type <> 'SKILL' AND canonical_skill_id IS NULL AND taxonomy_version IS NULL))
);

CREATE TABLE cleanup (
    id UUID PRIMARY KEY,
    owner_account_id UUID REFERENCES account(id),
    target_id UUID NOT NULL,
    target_scope TEXT NOT NULL CHECK (target_scope IN ('PROFILE', 'RESUME')),
    profile_id UUID REFERENCES profile(id),
    resume_id UUID,
    state TEXT NOT NULL CHECK (state IN ('PENDING', 'IN_PROGRESS', 'FAILED', 'COMPLETED')),
    generation BIGINT NOT NULL DEFAULT 0 CHECK (generation >= 0),
    lease_until TIMESTAMPTZ,
    next_attempt_at TIMESTAMPTZ,
    completed_at TIMESTAMPTZ,
    step_receipts JSONB NOT NULL DEFAULT '{}'::jsonb,
    requested_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (target_scope, target_id)
);

CREATE UNIQUE INDEX fact_current_skill ON profile_fact (profile_id, canonical_skill_id, taxonomy_version) WHERE canonical_skill_id IS NOT NULL;
CREATE UNIQUE INDEX cleanup_live_profile ON cleanup (profile_id) WHERE target_scope = 'PROFILE' AND profile_id IS NOT NULL;
CREATE UNIQUE INDEX cleanup_live_resume ON cleanup (resume_id) WHERE target_scope = 'RESUME' AND resume_id IS NOT NULL;
