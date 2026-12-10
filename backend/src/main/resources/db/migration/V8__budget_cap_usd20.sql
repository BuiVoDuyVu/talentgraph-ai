-- Use the DDL lock order for the preflight as well, so a writer cannot
-- change allocations or ledger exposure between validation and the constraint changes.
LOCK TABLE public.project_budget, public.budget_envelope, public.cost_entry IN ACCESS EXCLUSIVE MODE;

DO $$
DECLARE
    constraint_row RECORD;
BEGIN
    IF NOT EXISTS (SELECT 1 FROM public.project_budget WHERE id = 1) THEN
        RAISE EXCEPTION 'Project budget singleton is missing';
    END IF;

    IF EXISTS (
        SELECT 1 FROM public.budget_envelope WHERE authorized_ceiling > 20.000000
    ) OR (
        SELECT COALESCE(SUM(authorized_ceiling), 0) FROM public.budget_envelope
    ) > 20.000000 THEN
        RAISE EXCEPTION 'Budget envelope allocation exceeds the USD 20.000000 cap';
    END IF;

    IF (
        SELECT COALESCE(SUM(CASE
            WHEN state = 'SETTLED' THEN COALESCE(actual_settled, reserved_max)
            WHEN state = 'RELEASED' THEN 0
            ELSE reserved_max
        END), 0)
        FROM public.cost_entry WHERE project_id = 1
    ) > 20.000000 THEN
        RAISE EXCEPTION 'Project cost exposure exceeds the USD 20.000000 cap';
    END IF;

    FOR constraint_row IN
        SELECT c.conname
        FROM pg_constraint c
        JOIN pg_attribute a ON a.attrelid = c.conrelid AND a.attnum = ANY (c.conkey)
        WHERE c.conrelid = 'public.project_budget'::regclass
          AND c.contype = 'c'
          AND a.attname = 'cap_usd'
          AND c.conkey = ARRAY[a.attnum]
    LOOP
        EXECUTE format('ALTER TABLE public.project_budget DROP CONSTRAINT %I', constraint_row.conname);
    END LOOP;

    FOR constraint_row IN
        SELECT c.conname
        FROM pg_constraint c
        JOIN pg_attribute a ON a.attrelid = c.conrelid AND a.attnum = ANY (c.conkey)
        WHERE c.conrelid = 'public.budget_envelope'::regclass
          AND c.contype = 'c'
          AND a.attname = 'authorized_ceiling'
          AND c.conkey = ARRAY[a.attnum]
    LOOP
        EXECUTE format('ALTER TABLE public.budget_envelope DROP CONSTRAINT %I', constraint_row.conname);
    END LOOP;
END
$$;

UPDATE public.project_budget
SET cap_usd = 20.000000,
    updated_at = CURRENT_TIMESTAMP
WHERE id = 1;

ALTER TABLE public.project_budget
    ADD CONSTRAINT project_budget_cap_usd_v21_check
    CHECK (cap_usd > 0 AND cap_usd <= 20.000000);

ALTER TABLE public.budget_envelope
    ADD CONSTRAINT budget_envelope_ceiling_v21_check
    CHECK (authorized_ceiling BETWEEN 0 AND 20.000000);
