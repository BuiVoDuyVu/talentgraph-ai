CREATE TABLE audit_event (
    id UUID PRIMARY KEY,
    action_type TEXT NOT NULL,
    reason_code TEXT,
    occurred_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    correlation_id UUID NOT NULL,
    actor_ref TEXT,
    target_type TEXT,
    target_ref TEXT,
    metadata_json JSONB NOT NULL DEFAULT '{}'::jsonb
);

CREATE TABLE project_budget (
    id SMALLINT PRIMARY KEY CHECK (id = 1),
    cap_usd NUMERIC(14,6) NOT NULL CHECK (cap_usd > 0 AND cap_usd <= 10.000000),
    reconciled BOOLEAN NOT NULL DEFAULT FALSE,
    execution_gate_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE budget_envelope (
    id UUID PRIMARY KEY,
    project_id SMALLINT NOT NULL DEFAULT 1 REFERENCES project_budget(id),
    purpose TEXT NOT NULL UNIQUE,
    authorized_ceiling NUMERIC(14,6) NOT NULL CHECK (authorized_ceiling BETWEEN 0 AND 10.000000),
    approval_evidence TEXT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (project_id, id)
);

CREATE TABLE cost_entry (
    id UUID PRIMARY KEY,
    project_id SMALLINT NOT NULL DEFAULT 1 REFERENCES project_budget(id),
    envelope_id UUID,
    operation_key TEXT NOT NULL UNIQUE,
    kind TEXT NOT NULL,
    state TEXT NOT NULL CHECK (state IN ('HELD', 'DISPATCHING', 'UNCERTAIN', 'SETTLED', 'RELEASED')),
    reserved_max NUMERIC(14,6) NOT NULL CHECK (reserved_max >= 0),
    actual_settled NUMERIC(14,6) CHECK (actual_settled >= 0),
    approval_ref TEXT,
    model_usage_json JSONB NOT NULL DEFAULT '{}'::jsonb,
    provider TEXT,
    billing_ref TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (project_id, envelope_id) REFERENCES budget_envelope(project_id, id),
    CHECK (billing_ref IS NULL OR provider IS NOT NULL)
);

CREATE TABLE revocation_cursor (
    id SMALLINT PRIMARY KEY CHECK (id = 1),
    last_sequence BIGINT NOT NULL DEFAULT 0 CHECK (last_sequence >= 0),
    last_mac_hex CHAR(64),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE UNIQUE INDEX cost_confirmed_bill ON cost_entry (provider, billing_ref) WHERE billing_ref IS NOT NULL;
INSERT INTO project_budget (id, cap_usd, reconciled, execution_gate_enabled) VALUES (1, 10.000000, FALSE, FALSE);
INSERT INTO revocation_cursor (id, last_sequence) VALUES (1, 0);

CREATE VIEW audit_event_redacted WITH (security_invoker = false) AS
SELECT id, action_type, reason_code, occurred_at, correlation_id, actor_ref, target_type, target_ref
FROM audit_event;

REVOKE ALL ON audit_event, audit_event_redacted FROM PUBLIC;
DO $$
BEGIN
    IF EXISTS (SELECT FROM pg_roles WHERE rolname = 'talentgraph_app') THEN
        GRANT SELECT, INSERT, UPDATE, DELETE ON
            account, session, profile, profile_fact, cleanup, company, membership, job,
            saved_job, application, stage_event, shortlist, resume, processing_job,
            extraction, search_document, embedding, project_budget, budget_envelope,
            cost_entry, revocation_cursor TO talentgraph_app;
        REVOKE ALL ON audit_event, audit_event_redacted FROM talentgraph_app;
        GRANT INSERT ON audit_event TO talentgraph_app;
        GRANT SELECT ON audit_event_redacted TO talentgraph_app;
    END IF;
END
$$;
