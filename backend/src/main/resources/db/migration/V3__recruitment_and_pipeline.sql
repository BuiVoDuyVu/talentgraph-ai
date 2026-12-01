CREATE TABLE company (
    id UUID PRIMARY KEY,
    name TEXT NOT NULL,
    description TEXT NOT NULL,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    revision BIGINT NOT NULL DEFAULT 0 CHECK (revision >= 0),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE membership (
    company_id UUID NOT NULL REFERENCES company(id),
    account_id UUID NOT NULL REFERENCES account(id),
    active BOOLEAN NOT NULL DEFAULT TRUE,
    revision BIGINT NOT NULL DEFAULT 0 CHECK (revision >= 0),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (company_id, account_id)
);

CREATE TABLE job (
    id UUID PRIMARY KEY,
    company_id UUID NOT NULL REFERENCES company(id),
    title TEXT NOT NULL,
    description TEXT NOT NULL,
    requirements_text TEXT NOT NULL,
    requirements JSONB NOT NULL DEFAULT '[]'::jsonb CHECK (jsonb_typeof(requirements) = 'array'),
    location TEXT NOT NULL,
    employment_type TEXT NOT NULL CHECK (employment_type IN ('INTERN', 'FULL_TIME', 'PART_TIME', 'CONTRACT')),
    experience_band TEXT NOT NULL CHECK (experience_band IN ('ENTRY', 'MID', 'SENIOR')),
    state TEXT NOT NULL CHECK (state IN ('DRAFT', 'PUBLISHED', 'CLOSED')),
    published_at TIMESTAMPTZ,
    closed_at TIMESTAMPTZ,
    content_revision BIGINT NOT NULL DEFAULT 1 CHECK (content_revision >= 1),
    row_revision BIGINT NOT NULL DEFAULT 0 CHECK (row_revision >= 0),
    cleared_content_revision BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CHECK (state <> 'PUBLISHED' OR (published_at IS NOT NULL AND cleared_content_revision IS NOT NULL AND cleared_content_revision = content_revision)),
    CHECK (state <> 'CLOSED' OR closed_at IS NOT NULL)
);

CREATE TABLE saved_job (
    profile_id UUID NOT NULL REFERENCES profile(id),
    job_id UUID NOT NULL REFERENCES job(id),
    saved_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (profile_id, job_id)
);

CREATE TABLE application (
    id UUID PRIMARY KEY,
    profile_id UUID REFERENCES profile(id),
    job_id UUID NOT NULL REFERENCES job(id),
    submitted_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    submission_intent_digest TEXT,
    stage TEXT NOT NULL CHECK (stage IN ('SUBMITTED', 'IN_REVIEW', 'OFFERED', 'REJECTED')),
    revision BIGINT NOT NULL DEFAULT 0 CHECK (revision >= 0),
    subject_revoked BOOLEAN NOT NULL DEFAULT FALSE,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CHECK ((profile_id IS NULL) = (submission_intent_digest IS NULL))
);

CREATE TABLE stage_event (
    application_id UUID NOT NULL REFERENCES application(id),
    revision BIGINT NOT NULL DEFAULT 0 CHECK (revision >= 0),
    prior_revision BIGINT CHECK (prior_revision >= 0),
    prior_stage TEXT CHECK (prior_stage IN ('SUBMITTED','IN_REVIEW','OFFERED','REJECTED')),
    target_stage TEXT NOT NULL CHECK (target_stage IN ('SUBMITTED', 'IN_REVIEW', 'OFFERED', 'REJECTED')),
    command_id UUID NOT NULL,
    actor_kind TEXT NOT NULL CHECK (actor_kind IN ('CANDIDATE', 'RECRUITER')),
    redacted_actor_ref TEXT,
    occurred_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (application_id, revision),
    UNIQUE (application_id, command_id)
);

CREATE TABLE shortlist (
    company_id UUID NOT NULL REFERENCES company(id),
    profile_id UUID NOT NULL REFERENCES profile(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (company_id, profile_id)
);

CREATE UNIQUE INDEX application_live_candidate ON application (profile_id, job_id) WHERE profile_id IS NOT NULL;
