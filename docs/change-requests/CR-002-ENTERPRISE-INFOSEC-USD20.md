# Change Request CR-002 — Enterprise InfoSec Standard, As-Is/To-Be Sync & USD 20.00 Budget Ceiling

- **Change Request ID:** `CR-002` (`V2.1.0`)
- **Date:** `2026-12-07`
- **Authorizing Authority:** Product Owner **Bùi Võ Duy Vũ**
- **Prepared By:** Antigravity (Technical Lead / Solution Architect)
- **Implementation Owner:** Codex (Backend, Flyway `V8`, Config, CI, Tests & `verify_cr002.py`) + Antigravity Independent Adversarial Review
- **Branch & Baseline:** `feature/CR-002-enterprise-infosec-usd20` off `70a34ea` (`e030f26` = `TG-027 v0.2.1 ACCEPTED`, `27/58` tasks accepted, `USD 0.00` recorded spend, Flyway `V1`–`V7` applied)
- **Roadmap Impact:** **58 task IDs preserved (`TG-001`–`TG-058`)** — zero accepted tasks reset, zero historical Flyway migrations (`V1`–`V7`) modified, zero frozen Phase 1 SHA-256 baselines overwritten, mock default (`USD 0.00`) unchanged.

---

## 1. Enterprise Alignment Summary (7 Product Owner Pillars)

| Pillar | Status at `TG-027` (`27/58`) | `CR-002` Resolution |
|---|---|---|
| 1. Enterprise-oriented MVP Prototype | Established in `CR-001` | Refined to `V2.1.0` with strict cost discipline (`USD 20.00`) and auditable InfoSec coding gate. |
| 2. Scalable Modular Monolith | 7 acyclic modules + `shared.ports` verified through `TG-027` | Preserved intact; clean extraction seams kept for RabbitMQ Outbox (`TG-044`/`TG-045`) and Redis (`TG-046`). |
| 3. Functional & Non-Functional Requirements | `FR-01`–`FR-33`, `NFR-01`–`NFR-14` (`SRS-V2-ADDENDUM.md`) | Updated `v2.1.0` aligning `FR-30`, `FR-31`, `NFR-01`, `NFR-02`, `NFR-13` to `USD 20.00` and `SEC-STD-001`. |
| 4. Quality, Safety & Information Security Standards | Frozen `TG-008` design + general `AGENTS.md` rules | **Published [ENTERPRISE-INFOSEC-CODING-STANDARD.md](../security/ENTERPRISE-INFOSEC-CODING-STANDARD.md)** (`OWASP ASVS 5.0 L2`, `API Top 10`, `LLM Top 10`, `NIST SSDF`, `ISO 25010 & 27001 A.8`, `NFR-08`) and mandated in [AGENTS.md](../../AGENTS.md). |
| 5. As-Is & To-Be Architecture | Stale As-Is diagram at `TG-023` (`23/58`) | Refreshed [ARCHITECTURE-V2-DIAGRAMS.md](../architecture/ARCHITECTURE-V2-DIAGRAMS.md) As-Is to **`TG-027` (`27/58`)** and To-Be Target MVP / Scalable Evolution to **`USD 20.00`** + `V8`. |
| 6. Hard Lifetime Budget Ceiling **`USD 20.00`** | Currently `USD 100.00` (`CR-001` / `V7`) | Tightened via forward-only **`V8__budget_cap_usd20.sql`**, `AiBudgetProperties`, env/Docker/CI templates, and tests (`ADR-017`). |
| 7. Two-Stage CV Filter (`CV Quality Gate` + `Talent Matching Engine`) | Stage 1 verified (`TG-024`/`TG-025`); Stage 2 started (`TG-026`/`TG-027`) | Preserved and strengthened before `TG-028` (Skill Normalization) and `TG-029` (Atomic `USD 20.00` AI Usage Ledger). |

---

## 2. Budget Ceiling, Envelopes, Alert/Hard-Stop Thresholds & `TG-029` Atomic Accounting Contract (`ADR-017`)

### 2.1 Proposed Non-Binding Envelopes (`USD 20.00` Hard Lifetime Cap)

**USD 20.00 is a hard maximum lifetime ceiling across the entire project — NOT a spending target and NOT spending authorization.** Mock AI (`USD 0.00`) remains the default for local development, tests, and CI.

| Envelope | Proposed Ceiling (USD) | Share | Optimization Principle |
|---|---:|---:|---|
| AI API and Embeddings | `6.000000` | 30% | Stage 1 local filter (`USD 0`), Level 2 `gpt-4o-mini` + embedding dedup/cache |
| AI Evaluation and Experiments | `4.000000` | 20% | Held-out synthetic eval splits & ablation (`TG-037`–`TG-043`), explicit PO sign-off |
| Cloud and Storage | `2.000000` | 10% | Local Docker Compose first; optional free-tier evaluation only at `TG-053` |
| Security and Performance Testing | `2.000000` | 10% | Free OSS local tools first (Gitleaks, Trivy, OWASP ZAP, k6) |
| Development Tooling | `1.000000` | 5% | Free/OSS toolchain; never switch Codex subscription to API billing |
| Reserve | `5.000000` | 25% | Taxes, FX/provider fees, and reconciliation safety margin |
| **Total Hard Lifetime Cap** | **`20.000000`** | **100%** | **Enforced at DB (`V8`), Spring startup, and `TG-029` transactional ledger** |

### 2.2 Soft-Alert & Hard-Stop Thresholds (`AiBudgetProperties.BudgetAlertLevel`)

Evaluated deterministically with exact `BigDecimal` arithmetic (`exposure * 100` vs `cap * thresholdPercent`, zero floating-point drift):

| Alert State | % of Cap | Exact Exposure on `USD 20.00` | Required Behavior |
|---|---:|---:|---|
| `NONE` | `< 25%` | `< USD 5.000000` | Normal gated operation (still requires explicit PO approval + reconciled billing for paid mode). |
| `ALERT_25` | `>= 25%` | `>= USD 5.000000` | Soft alert: log redacted budget milestone & surface badge in `A4` Admin Budget Monitor (`TG-029`). |
| `ALERT_50` | `>= 50%` | `>= USD 10.000000` | Soft alert: require cost-per-resume review before next paid batch. |
| `ALERT_75` | `>= 75%` | `>= USD 15.000000` | Elevated soft alert: restrict paid experiments to held-out benchmark validation only. |
| `ALERT_90` | `>= 90%` | `>= USD 18.000000` | Critical warning: reserve headroom strictly for settlement/reconciliation and mandatory closure checks. |
| `HARD_STOP_100` | `>= 100%` | `>= USD 20.000000` | **Hard cap:** fail-closed refusal of all further paid AI dispatches; zero new holds admitted. |

### 2.3 Atomic Accounting Invariants Prepared for `TG-029`
- **Lock Order (`TG-005`):** Always lock `project_budget (id = 1) FOR UPDATE` -> `budget_envelope (id = ?) FOR UPDATE` before computing headroom or inserting a `cost_entry` hold.
- **Exact Spendable Headroom:** `available = min(project_headroom, envelope_headroom)` where `headroom = ceiling - settled - held - dispatching - uncertain`. All `HELD`, `DISPATCHING`, and `UNCERTAIN` entries count at full `reserved_max` (SQL fail-closed `WHEN 'RELEASED' THEN 0 ELSE reserved_max`).
- **Lifecycle & Idempotency:** Reserve worst-case bound (`HELD`) -> transition to `DISPATCHING` before provider I/O (never hold DB lock during HTTP) -> settle actual usage once (`SETTLED`) or release ONLY on confirmed zero exposure (`RELEASED`). Provider timeouts or oversized 2xx/5xx responses mark `UNCERTAIN` and retain full worst-case hold until reconciled — never fund a retry from an unresolved timeout.
- **Opaque Identity:** `cost_entry.operation_key` uses domain-separated HMAC-SHA-256 `<opaqueUuid>:<attempts>` (`ExtractionOperationKey` established in `TG-027`).

---

## 3. Forward-Only Migration Specification — `V8__budget_cap_usd20.sql`

> **Immutability Rule:** `V1`–`V7` are strictly immutable (verified byte-for-byte against `f461038` by `TG-026/verify.py` and `verify_cr002.py`). Codex MUST implement `V8` solely as a new forward-only migration file at `backend/src/main/resources/db/migration/V8__budget_cap_usd20.sql`.

Required SQL contract and **mandatory execution order** for `V8__budget_cap_usd20.sql`:
1. **Fail-closed pre-flight check (BEFORE modifying constraints or rows):**
   - Check BOTH row-level (`EXISTS (SELECT 1 FROM budget_envelope WHERE authorized_ceiling > 20.000000)`) AND aggregate sum (`(SELECT COALESCE(SUM(authorized_ceiling), 0) FROM budget_envelope) > 20.000000`). If either condition holds, abort migration loudly with `RAISE EXCEPTION` so no silent truncation or over-allocated envelope can slip through.
2. **Drop ONLY `CHECK` constraints (`contype = 'c'`) on the two target tables dynamically via `pg_constraint`:**
   - Drop `CHECK` (`contype = 'c'`) constraints referencing `cap_usd` on `public.project_budget` and `authorized_ceiling` on `public.budget_envelope` using `format('ALTER TABLE ... DROP CONSTRAINT %I', constraint_row.conname)` (never drop PK/FK/UNIQUE constraints).
3. **Update singleton `project_budget` row (`id = 1`) BEFORE adding the tightened CHECK constraints:**
   - `UPDATE project_budget SET cap_usd = 20.000000, updated_at = CURRENT_TIMESTAMP WHERE id = 1;`
   - Preserve `reconciled = FALSE`, `execution_gate_enabled = FALSE`, and all historical `cost_entry` / `budget_envelope` / `cv_screening_result` rows untouched. *(Executing `UPDATE` before `ADD CONSTRAINT` prevents immediate PostgreSQL CHECK rejection against the existing `100.000000` value.)*
4. **Add tightened `V2.1` CHECK constraints AFTER `UPDATE`:**
   - `ALTER TABLE project_budget ADD CONSTRAINT project_budget_cap_usd_v21_check CHECK (cap_usd > 0 AND cap_usd <= 20.000000);`
   - `ALTER TABLE budget_envelope ADD CONSTRAINT budget_envelope_ceiling_v21_check CHECK (authorized_ceiling BETWEEN 0 AND 20.000000);`
5. **Privilege preservation:** Do not grant any DDL or `UPDATE` on `project_budget.cap_usd` beyond existing `V5`/`V7` least-privilege grants.

---

## 4. Verifier & CI Transition Protocol (`verify_cr001.py` → `verify_cr002.py`)

To prevent regression conflicts when Codex changes `AI_LIFETIME_CAP_USD` from `100.000000` to `20.000000` and adds `V8`:

| Artifact | Current Behavior (`CR-001`) | `CR-002` Transition Rule (Codex Implementation) |
|---|---|---|
| `docs/change-requests/verify_cr001.py` | Asserts `migrations == [V1..V7]` and `100.000000` across configs. | **Keep untouched as historical `CR-001` archive script** (superseded operationally by `verify_cr002.py`; never run `verify_cr001.py` in CI or post-`CR-002` gates). |
| `docs/change-requests/verify_cr002.py` *(NEW)* | Does not exist yet. | **Authoritative active change-request verifier.** Must verify: (1) latest `TG-*/verify.py` passes (`6/6` frozen Phase 1 SHA-256 baselines, Markdown links, credential scan, acyclic 7-module DAG); (2) `V1`–`V7` match accepted commit `e030f26` byte-for-byte (`git diff --quiet e030f26 -- ...V1..V7`) AND `V8__budget_cap_usd20.sql` exists containing `cap_usd <= 20.000000`, `authorized_ceiling BETWEEN 0 AND 20.000000`, `SET cap_usd = 20.000000`, and fail-closed over-ceiling guard; (3) `application.yml`, `.env.example`, `.env.docker.example`, `docker-compose.yml`, and `.github/workflows/ci.yml` all pin `AI_LIFETIME_CAP_USD=20.000000`, `AI_PROVIDER_MODE=mock`, `AI_PAID_DISPATCH_ENABLED=false`, and empty `OPENAI_API_KEY`; (4) `CR-002-ENTERPRISE-INFOSEC-USD20.md`, `ENTERPRISE-INFOSEC-CODING-STANDARD.md`, `ADR-017` in `ADRS-V2.md`, `>= 14` Mermaid diagrams in `ARCHITECTURE-V2-DIAGRAMS.md`, `FR-24..33` and `NFR-01..14` in `SRS-V2-ADDENDUM.md` all exist. Complete Python type hints required (`AGENTS.md`). |
| `docs/coordination/tasks/TG-025/verify.py` & `TG-026/verify.py` & `TG-027/verify.py` | `TG-027/verify.py` -> `TG-026/verify.py` -> `TG-025/verify.py --workspace-only` (checks `V1`–`V7` immutability, skips legacy `TG-025` USD 100 check). | **ZERO changes required!** `TG-027/verify.py` remains 100% compatible with forward-only `V8` and `USD 20.00` config. Future `TG-028/verify.py`+ must chain `TG-027/verify.py` AND `verify_cr002.py`. |
| `.github/workflows/ci.yml` | Lines 15 & 33 check `AI_LIFETIME_CAP_USD = 100.000000`; runs latest `TG-*/verify.py` (line 40). | Update lines 15 & 33 to `"20.000000"` / `20.000000`, AND run **`python -I -B docs/change-requests/verify_cr002.py` ONLY** (replacing `verify_cr001.py` operationally — never invoke `verify_cr001.py` and `verify_cr002.py` in parallel). |

---

## 5. Codex Handoff Specification & Acceptance Criteria

### 5.1 Files for Codex to Create / Update on `feature/CR-002-enterprise-infosec-usd20`
1. **Create:** `backend/src/main/resources/db/migration/V8__budget_cap_usd20.sql` (per Section 3 above; zero edits to `V1`–`V7`).
2. **Update:** `backend/src/main/java/com/talentgraph/ai/aiusage/config/AiBudgetProperties.java` (`@DefaultValue("20.000000")`, `MAX_LIFETIME_CAP_USD = new BigDecimal("20.000000")`, validation error text `"at most USD 20.000000"`). Verify `AiDispatchGate.java` relies cleanly on `MAX_LIFETIME_CAP_USD`.
3. **Update Config & CI:** `backend/src/main/resources/application.yml`, `.env.example`, `.env.docker.example`, `docker-compose.yml`, `.github/workflows/ci.yml` (`20.000000` + `verify_cr002.py` step; keep `mock`, `paid-dispatch-enabled: false`, empty `OPENAI_API_KEY`).
4. **Update Tests:**
   - `backend/src/test/java/com/talentgraph/ai/AiBudgetPropertiesTest.java` (default `20.000000`, reject `20.000001`, exact alert boundaries at `5 / 10 / 15 / 18 / 20` USD).
   - `backend/src/test/java/com/talentgraph/ai/aiusage/AiProviderIntegrationTest.java` (update `100.000000` budget snapshot fixtures to `20.000000` and verify hard-stop at `20.000000`).
   - `backend/src/test/java/com/talentgraph/ai/PostgresSchemaAndFlywayIT.java` (assert Flyway versions `"1"`..`"8"`, `cap_usd = 20`, CHECK rejects `20.000001` on `project_budget` and `budget_envelope`, `reconciled = false`, `execution_gate_enabled = false`).
   - `backend/src/test/java/com/talentgraph/ai/AiDispatchGatePostgresIT.java` (update cap/exposure fixtures to `20.000000` and assert fail-closed refusal at `>= 20.000000`).
5. **Create Verifier:** `docs/change-requests/verify_cr002.py` (per Section 4 above, full Python type hints).
6. **Sync Official Trackers (only after independent Antigravity `REVIEW_PASS`):** `docs/product/BUDGET-TRACKER.md`, `docs/BUDGET-TRACKER.md`, `docs/DECISION-LOG.md`, `docs/PROJECT-CONTEXT.md`, `docs/TASK-BOARD.md`, `docs/coordination/WORKFLOW-STATUS.md`.

### 5.2 Mandatory Acceptance Criteria for `CR-002`
- `npm.cmd run format:check`, `lint`, `typecheck`, `63/63` Vitest, `vite build` **PASS**.
- `mvn.cmd -o -B test` (all unit tests) **PASS** with `0` CI-regex warnings and NFR-08 sensitive-log check **PASS**.
- Live PostgreSQL 18 IT (`-Dgroups=postgres-it`, applying `V1`–`V8` cleanly) **PASS** with `0` CI-regex warnings and NFR-08 sensitive-log check **PASS**.
- `python -B docs/coordination/tasks/TG-027/verify.py`, `python -B docs/change-requests/verify_cr002.py`, `python -B scripts/automation/test_scheduler.py` **PASS**.
- `docker compose --env-file .env.docker.example config --quiet` **PASS**; Gitleaks (`0` leaks) **PASS**.
- Independent Antigravity Adversarial Review (`REVIEW_PASS` with `0` open findings against [SEC-STD-001](../security/ENTERPRISE-INFOSEC-CODING-STANDARD.md)) recorded before Codex commits `CR-002` locally and starts `TG-028`.
