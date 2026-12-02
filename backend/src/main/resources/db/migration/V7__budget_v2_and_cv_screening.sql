-- CR-001 (Master Project Update V2.0): forward-only upgrade from V1-V6 baseline.
-- 1) Raise lifetime project budget ceiling from USD 10.00 to USD 100.00 (ADR-013) without editing V5.
-- 2) Introduce orthogonal Stage 1 CV Quality Gate persistence owned by Resumes (ADR-014, ADR-016).

DO $$
DECLARE
    constraint_row RECORD;
BEGIN
    FOR constraint_row IN
        SELECT conname
        FROM pg_constraint
        WHERE conrelid = 'public.project_budget'::regclass
          AND contype = 'c'
          AND pg_get_constraintdef(oid) ILIKE '%cap_usd%'
    LOOP
        EXECUTE format('ALTER TABLE public.project_budget DROP CONSTRAINT %I', constraint_row.conname);
    END LOOP;

    FOR constraint_row IN
        SELECT conname
        FROM pg_constraint
        WHERE conrelid = 'public.budget_envelope'::regclass
          AND contype = 'c'
          AND pg_get_constraintdef(oid) ILIKE '%authorized_ceiling%'
    LOOP
        EXECUTE format('ALTER TABLE public.budget_envelope DROP CONSTRAINT %I', constraint_row.conname);
    END LOOP;
END
$$;

ALTER TABLE project_budget
    ADD CONSTRAINT project_budget_cap_usd_v2_check
    CHECK (cap_usd > 0 AND cap_usd <= 100.000000);

ALTER TABLE budget_envelope
    ADD CONSTRAINT budget_envelope_ceiling_v2_check
    CHECK (authorized_ceiling BETWEEN 0 AND 100.000000);

UPDATE project_budget
SET cap_usd = 100.000000,
    updated_at = CURRENT_TIMESTAMP
WHERE id = 1;

ALTER TABLE processing_job
    ADD CONSTRAINT processing_job_resume_id_id_key UNIQUE (resume_id, id);

CREATE TABLE cv_screening_result (
    processing_job_id UUID PRIMARY KEY,
    profile_id UUID NOT NULL,
    resume_id UUID NOT NULL,
    screening_status TEXT NOT NULL CHECK (screening_status IN (
        'PENDING_SCREENING',
        'VALID',
        'INVALID_FILE',
        'QUARANTINED',
        'DUPLICATE',
        'SUSPECTED_SPAM',
        'NEEDS_REVIEW',
        'PROCESSING_FAILED'
    )),
    reason_codes TEXT[] NOT NULL DEFAULT '{}',
    evidence_summary TEXT NOT NULL DEFAULT '',
    quality_score SMALLINT CHECK (quality_score IS NULL OR quality_score BETWEEN 0 AND 100),
    confidence_level TEXT NOT NULL DEFAULT 'LOW' CHECK (confidence_level IN ('HIGH', 'MEDIUM', 'LOW')),
    rule_version TEXT NOT NULL DEFAULT 'stage1-v2.0.0',
    processing_duration_ms INTEGER CHECK (processing_duration_ms IS NULL OR processing_duration_ms >= 0),
    retry_eligible BOOLEAN NOT NULL DEFAULT FALSE,
    human_review_required BOOLEAN NOT NULL DEFAULT FALSE,
    stage2_eligible BOOLEAN NOT NULL DEFAULT FALSE,
    normalized_text_sha256 CHAR(64) CHECK (normalized_text_sha256 IS NULL OR normalized_text_sha256 ~ '^[0-9a-f]{64}$'),
    simhash64 BIGINT,
    duplicate_of_resume_id UUID,
    reviewed_by_account_id UUID REFERENCES account(id),
    review_decision TEXT CHECK (review_decision IS NULL OR review_decision IN ('APPROVE_FOR_STAGE2', 'CONFIRM_NON_ELIGIBLE')),
    review_reason_code TEXT,
    reviewed_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (resume_id, processing_job_id) REFERENCES processing_job(resume_id, id),
    FOREIGN KEY (profile_id, resume_id) REFERENCES resume(profile_id, id),
    FOREIGN KEY (profile_id, duplicate_of_resume_id) REFERENCES resume(profile_id, id),
    CHECK (duplicate_of_resume_id IS NULL OR duplicate_of_resume_id <> resume_id),
    CHECK (NOT (stage2_eligible AND screening_status <> 'VALID')),
    CHECK (
        (review_decision IS NULL AND reviewed_at IS NULL AND review_reason_code IS NULL AND reviewed_by_account_id IS NULL)
        OR
        (review_decision IS NOT NULL AND reviewed_at IS NOT NULL AND review_reason_code IS NOT NULL AND reviewed_by_account_id IS NOT NULL)
    )
);

CREATE INDEX cv_screening_owner_resume ON cv_screening_result (profile_id, resume_id);
CREATE INDEX cv_screening_owner_norm_hash ON cv_screening_result (profile_id, normalized_text_sha256)
    WHERE normalized_text_sha256 IS NOT NULL;
CREATE INDEX cv_screening_owner_simhash ON cv_screening_result (profile_id, simhash64)
    WHERE simhash64 IS NOT NULL;
CREATE INDEX cv_screening_review_queue ON cv_screening_result (updated_at DESC, processing_job_id ASC)
    WHERE human_review_required = TRUE AND review_decision IS NULL;
CREATE INDEX cv_screening_duplicate_ref ON cv_screening_result (profile_id, duplicate_of_resume_id)
    WHERE duplicate_of_resume_id IS NOT NULL;

DO $$
BEGIN
    IF EXISTS (SELECT FROM pg_roles WHERE rolname = 'talentgraph_app') THEN
        GRANT SELECT, INSERT, UPDATE, DELETE ON cv_screening_result TO talentgraph_app;
    END IF;
END
$$;
