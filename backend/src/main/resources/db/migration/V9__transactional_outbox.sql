CREATE TABLE public.outbox_event (
    id UUID PRIMARY KEY,
    processing_job_id UUID NOT NULL REFERENCES public.processing_job(id) ON DELETE CASCADE,
    processing_version INTEGER NOT NULL CHECK (processing_version >= 1),
    event_type TEXT NOT NULL CHECK (event_type IN ('RESUME_PROCESSING_REQUESTED')),
    schema_version TEXT NOT NULL CHECK (schema_version = 'resume-job-v1'),
    correlation_id UUID NOT NULL,
    payload_json JSONB NOT NULL CHECK (
        jsonb_typeof(payload_json) = 'object' AND octet_length(payload_json::text) <= 4096
    ),
    state TEXT NOT NULL CHECK (state IN ('PENDING', 'PUBLISHING', 'PUBLISHED', 'FAILED', 'CANCELLED')),
    attempts INTEGER NOT NULL DEFAULT 0 CHECK (attempts >= 0),
    generation BIGINT NOT NULL DEFAULT 0 CHECK (generation >= 0),
    lease_until TIMESTAMPTZ,
    next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    published_at TIMESTAMPTZ,
    last_error_code TEXT CHECK (last_error_code IS NULL OR last_error_code IN (
        'BROKER_UNAVAILABLE', 'BROKER_UNCONFIRMED', 'BROKER_UNROUTED', 'ATTEMPTS_EXHAUSTED', 'JOB_NOT_PENDING'
    )),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (processing_job_id, event_type),
    CHECK (state <> 'PUBLISHING' OR (lease_until IS NOT NULL AND generation > 0)),
    CHECK (state <> 'PUBLISHED' OR (published_at IS NOT NULL AND lease_until IS NULL)),
    CHECK (state <> 'PENDING' OR lease_until IS NULL),
    -- Restrict even direct inserts to the opaque envelope. Recheck before sending.
    CHECK (payload_json = jsonb_build_object(
        'schemaVersion', schema_version, 'messageId', id, 'jobId', processing_job_id,
        'processingVersion', processing_version, 'correlationId', correlation_id,
        'enqueuedAt', payload_json ->> 'enqueuedAt'
    ) AND coalesce(payload_json ->> 'enqueuedAt', '') ~
        '^[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}([.][0-9]{1,9})?Z$')
);

CREATE INDEX outbox_event_due ON public.outbox_event (next_attempt_at, id) WHERE state = 'PENDING';
CREATE INDEX outbox_event_expiry ON public.outbox_event (lease_until, id) WHERE state = 'PUBLISHING';
CREATE INDEX outbox_event_job ON public.outbox_event (processing_job_id);

DO $$
BEGIN
    IF EXISTS (SELECT FROM pg_roles WHERE rolname = 'talentgraph_app') THEN
        GRANT SELECT, INSERT, UPDATE, DELETE ON public.outbox_event TO talentgraph_app;
    END IF;
END $$;
