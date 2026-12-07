# TalentGraph AI — Budget Policy

**Decision:** 2026-12-07 (`CR-002` — Enterprise InfoSec & USD 20.00 Ceiling) | **Version:** `2.1.0` (tightens `2.0.0` USD 100.00 ceiling from `CR-001` / 2026-12-02 and preserves `1.0` USD 10.00 historical audit trail) | Owner-imposed ceiling; implementation controls and allocations approved.

## Hard project constraint

**USD 20.00 maximum total incremental spending** throughout the entire portfolio project (not per month), including provider API charges, embeddings, cloud/storage, security/performance testing, tooling, taxes, fees, and any other additional project expense. **USD 20.00 is a hard maximum ceiling — NOT a spending target.** Existing ChatGPT/Gemini subscriptions and local workstation hardware are sunk resources; no automatic paid subscription, tier upgrade, renewal specifically for this project, paid VPS, or paid domain is authorized.

| Envelope | Proposed Maximum |
|---|---:|
| AI API and Embeddings | USD 6.00 |
| AI Evaluation and Experiments | USD 4.00 |
| Cloud and Storage | USD 2.00 |
| Security and Performance Testing | USD 2.00 |
| Development Tooling | USD 1.00 |
| Reserve | USD 5.00 |
| **Total Hard Lifetime Cap** | **USD 20.00** |

These envelopes are proposed ceilings, **not authorization to spend**. Adjustments between envelopes may be proposed when justified, provided the total NEVER exceeds **USD 20.00**. Current verified external billing: unavailable (reconcile before any paid use); recorded project spend through `TG-027` (`27/58`): **USD 0.00** (`0.00%` of cap).

## Alert thresholds & hard stop (`ADR-013` / `ADR-017`)

- Deterministic budget alert thresholds enforced in `AiBudgetProperties` and `AI Usage` (exact `BigDecimal` arithmetic):
  - **25%** (`USD 5.000000`) -> `ALERT_25`
  - **50%** (`USD 10.000000`) -> `ALERT_50`
  - **75%** (`USD 15.000000`) -> `ALERT_75`
  - **90%** (`USD 18.000000`) -> `ALERT_90`
  - **100%** (`USD 20.000000`) -> `HARD_STOP_100` (fail-closed refusal of all further paid dispatches)
- Enforced across three independent layers: PostgreSQL `CHECK` constraints (`V8__budget_cap_usd20.sql` delivered in `CR-002` Codex implementation, forward-only preserving `V1`–`V7`), Spring Boot startup validation (`AiBudgetProperties`), and transactional ledger reservations (`TG-029`).

## Cost optimization & execution gates

- Free and open-source tools first; local processing first (`Docker Compose`, local PostgreSQL 18 + `pgvector`, local Java PDFBox/POI parsing, Gitleaks, Trivy, OWASP ZAP, k6).
- **Stage 1 CV Quality Gate (`Resumes`, verified in `TG-024`/`TG-025`) runs deterministically locally BEFORE any paid AI call** to block invalid, corrupt, encrypted, unsafe, spam, keyword-stuffed, prompt-injection, or owner-duplicate resumes at `USD 0.00`.
- Mock AI provider remains the default for local development, CI, and automated tests (`AI_PROVIDER_MODE=mock`, `AI_PAID_DISPATCH_ENABLED=false`, `OPENAI_API_KEY=`).
- Before each paid experiment, record explicit Product Owner approval, current provider pricing, evaluation objective, estimated worst-case input/output/embedding charges, retries, taxes/fees, and actual billing already incurred. Disable paid dispatch if pricing or remaining allowance cannot be reconciled.
- Reserve worst-case cost atomically under `project_budget` -> `budget_envelope` row locks before every paid request (`Available = approved ceiling - settled - held - dispatching - uncertain`). Reconcile estimated vs actual usage; retain unresolved `UNCERTAIN` reservations after provider timeouts until verified; never retry without a fresh affordable reservation; prevent concurrent requests from exceeding remaining budget; fail closed on errors.
- Apply embedding caching, owner-scoped deduplication, batch processing where appropriate, token/context minimization, and quality-per-dollar model selection (Levels 0–3, `ADR-015`). Track settled spend, outstanding holds, alert level, average cost per screened resume, and Stage 1 avoided AI calls without secrets or raw CVs.

## Impact and release

`CR-001` (`V7` Stage 1 CV Screening table & initial V2.0 baseline, accepted); **`CR-002`** (`V8` forward-only `USD 20.00` cap, config/CI sync & `ENTERPRISE-INFOSEC-CODING-STANDARD.md`); `TG-024`–`TG-027` (accepted, `USD 0.00`); `TG-028` skill normalization; `TG-029` atomic **`USD 20.00`** ledger, `25/50/75/90/100%` alerts & Live Demo #3; `TG-037`–`TG-043` synthetic evaluation & ablation; `TG-046` Redis scoped cache/dedup; `TG-053` local Docker/Nginx demo plus optional free-tier evaluation. Keep **58 task IDs (`TG-001`–`TG-058`)** unchanged.

## Acceptance history

- `2026-11-29`: Product Owner accepted `TG-001 v0.3.0` (`USD 10.00` initial cap) and `TG-002 v0.2.0` SRS.
- `2026-12-02`: Product Owner authorized Master Project Update V2.0 (`CR-001`, `V7`), setting a `USD 100.00` ceiling with `25/50/75/90%` alerts and `100%` hard stop.
- `2026-12-07`: Product Owner authorized **[CR-002](../change-requests/CR-002-ENTERPRISE-INFOSEC-USD20.md)** (`ADR-017`), tightening the hard lifetime ceiling to **`USD 20.00`** (`6 / 4 / 2 / 2 / 1 / 5 USD` proposed envelopes) via forward-only `V8__budget_cap_usd20.sql` while retaining `USD 0.00` mock default, `25/50/75/90/100%` guardrails, and mandatory per-experiment spending approval.
