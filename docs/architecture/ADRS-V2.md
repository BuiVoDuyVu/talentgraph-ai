# Architecture Decision Records — V2.0/V2.1 Addendum (ADR-013 to ADR-017)

- **Version:** `2.1.0` (`2026-12-07`)
- **Status:** `ACCEPTED — Explicit PO Approval` (Master Project Update V2.0 / `CR-001` + Enterprise InfoSec & USD 20 Ceiling / `CR-002`)
- **Companion Baseline:** Preserves frozen Phase 1 [`ADRS.md`](ADRS.md) (`ADR-001`–`ADR-012`) byte-for-byte without mutating historical records.

## Addendum Index

| ID | Title | Status | Supersedes / Extends | Verification Milestones |
|---|---|---|---|---|
| [ADR-013](#adr-013) | USD 100.00 Lifetime Project Budget Cap with 25/50/75/90/100% Alert & Hard-Stop Guard | SUPERSEDED BY [ADR-017](#adr-017) (ceiling lowered to USD 20.00; 25/50/75/90/100% alert mechanics retained) | Supersedes USD 10 ceiling in [ADR-011](ADRS.md#adr-011) | CR-001 (historical) |
| [ADR-014](#adr-014) | Orthogonal Two-Stage CV Screening Pipeline (`cv_screening_result`) Inside Resumes Module | ACCEPTED — Explicit PO Approval | Extends [ADR-001](ADRS.md#adr-001), [ADR-003](ADRS.md#adr-003), [ADR-009](ADRS.md#adr-009) | CR-001, TG-024, TG-025, TG-027, TG-040–043 |
| [ADR-015](#adr-015) | Four-Level Cost-Aware AI Execution Strategy (Levels 0–3) | ACCEPTED — Explicit PO Approval | Extends [ADR-009](ADRS.md#adr-009) | TG-024, TG-026, TG-029, TG-041 |
| [ADR-016](#adr-016) | Privacy-Preserving Owner-Scoped Exact & Near-Duplicate Detection in Phase 4 | ACCEPTED — Explicit PO Approval | Extends [ADR-004](ADRS.md#adr-004), [ADR-005](ADRS.md#adr-005) | TG-024, TG-025, TG-046, TG-048 |
| [ADR-017](#adr-017) | Tightened USD 20.00 Lifetime Budget Ceiling (`V8`) & Mandatory Enterprise InfoSec Coding Standard | ACCEPTED — Explicit PO Approval (`CR-002`) | Supersedes USD 100 ceiling in [ADR-013](#adr-013); extends [ADR-010](ADRS.md#adr-010), [ADR-011](ADRS.md#adr-011) | CR-002, TG-028, TG-029, TG-048, TG-058 |

---

## ADR-013

**USD 100.00 Lifetime Project Budget Cap with 25/50/75/90/100% Alert & Hard-Stop Guard**

- **Context:** Master Project Update V2.0 elevates TalentGraph AI to an enterprise-oriented MVP prototype requiring larger controlled synthetic evaluations, security/performance testing, and realistic optional cloud/AI experiments while maintaining strict financial discipline.
- **Decision:** Raise the hard lifetime additional project spending ceiling from `USD 10.00` to **`USD 100.00`** via forward-only Flyway migration `V7__budget_v2_and_cv_screening.sql` (never altering applied `V1`–`V6`). Proposed non-binding envelopes: AI API & Embeddings (`USD 25`), AI Evaluation & Experiments (`USD 15`), Cloud & Storage (`USD 10`), Security & Performance Testing (`USD 10`), Development Tooling (`USD 5`), Reserve (`USD 35`). Implement deterministic budget alert tiers at **25%, 50%, 75%, 90%** and a fail-closed **100% hard stop** in `AiBudgetProperties` and `AI Usage`. Keep `AI_PROVIDER_MODE=mock` and `AI_PAID_DISPATCH_ENABLED=false` by default; paid dispatch still requires explicit Product Owner approval and reconciled billing.
- **Consequences:** Preserves zero-spend default (`USD 0.00` current spend) and atomic worst-case holds (`HELD`/`DISPATCHING`/`UNCERTAIN`) while allowing future controlled experiments without arbitrary starvation.

---

## ADR-014

**Orthogonal Two-Stage CV Screening Pipeline (`cv_screening_result`) Inside Resumes Module**

- **Context:** Running paid LLM extraction or embedding generation on empty, corrupt, spam, non-resume, duplicate, or prompt-injection documents wastes budget and degrades downstream ranking quality. Simultaneously, accepted `TG-003`/`TG-005`/`TG-006`/`TG-023` contracts pin `processing_job.state` to `{PENDING, PROCESSING, COMPLETED, FAILED, CANCELLED}`.
- **Decision:** Keep `processing_job.state` strictly unchanged for job execution lifecycle and add an orthogonal `cv_screening_result` table owned by `Resumes` (`V7`) storing Stage 1 `screening_status` (`PENDING_SCREENING`, `VALID`, `INVALID_FILE`, `QUARANTINED`, `DUPLICATE`, `SUSPECTED_SPAM`, `NEEDS_REVIEW`, `PROCESSING_FAILED`), machine-readable `reason_codes`, redacted `evidence_summary`, `quality_score` (`0..100` usability/processability ONLY), `confidence_level`, `rule_version`, timing, `retry_eligible`, `human_review_required`, and `stage2_eligible`. Only `stage2_eligible = TRUE` documents may enter Stage 2 AI extraction or embedding. Uncertain, scanned, multilingual, junior, or poorly formatted resumes route to `NEEDS_REVIEW` or candidate resubmission — NEVER automatic spam rejection or automatic candidate rejection. `cv_screening_result` is purged synchronously/durably with D1/D2 deletion (`FR-18`).
- **Consequences:** Zero breaking schema/API drift on accepted `TG-023`, clear module boundary (`Resumes` owns Stage 1, `Discovery` owns Stage 2 matching/ranking, `AI Usage` owns cost gating), and future extractability to an independent worker service.

---

## ADR-015

**Four-Level Cost-Aware AI Execution Strategy (Levels 0–3)**

- **Context:** Enterprise recruitment systems balance extraction accuracy, latency, hallucination risk, and cost per resume.
- **Decision:** Structure document processing into four explicit tiers:
  - **Level 0 (Deterministic Local Rules):** File signature, MIME, size, archive/zip-bomb bounds, encryption/active-content blocks, exact SHA-256 duplicate check (`USD 0`).
  - **Level 1 (Lightweight Local Text Analysis):** Java PDFBox/POI text extraction, Unicode normalization, readability/spam/keyword-stuffing/prompt-injection heuristics, normalized-text hash & 64-bit SimHash near-duplicate detection (`USD 0`).
  - **Level 2 (Cost-Efficient AI Extraction):** Default bounded structured extraction model (`mock` in dev/CI; `gpt-4o-mini` class when explicitly approved) with strict JSON schema and code-point evidence validation.
  - **Level 3 (Stronger AI Fallback):** Optional escalation strictly for genuinely complex edge cases ONLY when measured Phase 6 benchmark quality-per-dollar evidence justifies it and within the approved USD 100 budget.
- **Consequences:** Maximizes avoided paid AI calls before Level 2/3 dispatch and enables direct ablation measurement in Phase 6 (`TG-041`/`TG-043`).

---

## ADR-016

**Privacy-Preserving Owner-Scoped Exact & Near-Duplicate Detection in Phase 4**

- **Context:** Detecting exact and near-duplicate CV uploads prevents redundant extraction/embedding spend and duplicate search clutter, and is required for Stage 1 correctness immediately in Phase 4 rather than waiting until Phase 7 Redis caching.
- **Decision:** Persist binary `resume.content_digest` (SHA-256), `cv_screening_result.normalized_text_sha256`, and `cv_screening_result.simhash64` (64-bit SimHash over normalized token shingles, Hamming distance threshold calibrated in Phase 6) strictly scoped by `profile_id` (`INDEX (profile_id, normalized_text_sha256)`). Queries NEVER join across different profiles or accounts, preventing cross-candidate existence oracle leaks. Duplicate or revised resumes are never treated as fraud.
- **Consequences:** Immediately eliminates redundant extraction/embedding on owner re-uploads in Phase 4 while strictly preserving privacy boundaries (`TG-008` / OWASP API Security).

---

## ADR-017

**Tightened USD 20.00 Lifetime Budget Ceiling (`V8`) & Mandatory Enterprise InfoSec Coding Standard**

- **Context:** On `2026-12-07`, following `TG-027` acceptance (`27/58`, `USD 0.00` spent), the Product Owner directed tightening total lifetime incremental spending to a maximum of **`USD 20.00`** (prioritizing quality and cost efficiency) and enforcing an explicit enterprise Information Security coding baseline across all subsequent work (`CR-002` through `TG-058`).
- **Decision:**
  1. Tighten the hard lifetime project ceiling from `USD 100.00` (`ADR-013`) to **`USD 20.000000`** via forward-only Flyway migration **`V8__budget_cap_usd20.sql`** (preserving applied `V1`–`V7` byte-for-byte). Adopt proposed non-binding envelopes: AI API & Embeddings (`USD 6.00`), AI Evaluation & Experiments (`USD 4.00`), Cloud & Storage (`USD 2.00`), Security & Performance Testing (`USD 2.00`), Development Tooling (`USD 1.00`), Reserve (`USD 5.00`). Retain exact deterministic `BigDecimal` alert tiers at **25% (`USD 5`), 50% (`USD 10`), 75% (`USD 15`), 90% (`USD 18`)**, and fail-closed **100% hard stop (`USD 20`)**. Keep `AI_PROVIDER_MODE=mock` and `AI_PAID_DISPATCH_ENABLED=false` (`USD 0.00` default).
  2. Establish [ENTERPRISE-INFOSEC-CODING-STANDARD.md](../security/ENTERPRISE-INFOSEC-CODING-STANDARD.md) (`SEC-STD-001`, aligning OWASP ASVS 5.0 L2, OWASP API Top 10:2023, OWASP LLM Top 10:2025, NIST SSDF, ISO/IEC 25010:2023, ISO/IEC 27001:2022 Annex A.8, and NFR-08 redacted telemetry) as a mandatory implementation and independent adversarial review gate in [AGENTS.md](../../AGENTS.md).
  3. Supersede `verify_cr001.py` operationally with `verify_cr002.py` in CI while preserving `verify_cr001.py` and `TG-025..027/verify.py` historical records untouched.
- **Consequences:** Ensures `TG-029` builds the atomic AI usage ledger directly against the `USD 20.00` ceiling with zero rework, guarantees every PR from `CR-002` onward is audited against concrete enterprise InfoSec rules, and preserves `USD 0.00` baseline cost.
