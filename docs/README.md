# TalentGraph AI — Documentation Portal & Folder Map

Central index for all specifications, architecture diagrams, security baselines, governance trackers, and multi-agent coordination records inside `F:\talentgraph-ai\docs`.

---

## 1. Live Governance & Project Trackers (`docs/`)

| File | Purpose |
|---|---|
| [PROJECT-CONTEXT.md](PROJECT-CONTEXT.md) | Executive project summary, tech stack, host inventory, and milestone history |
| [TASK-BOARD.md](TASK-BOARD.md) | Live 58-task roadmap status (`TG-001`–`TG-058`) and milestone progress |
| [DECISION-LOG.md](DECISION-LOG.md) | Product Owner decisions, approvals, and governance rulings |
| [BUDGET-TRACKER.md](BUDGET-TRACKER.md) | Detailed lifetime expenditure transaction ledger and remaining allowance (see also milestone summary in [product/BUDGET-TRACKER.md](product/BUDGET-TRACKER.md)) |
| [CHANGE-LOG.md](CHANGE-LOG.md) | Chronological record of document and baseline updates |
| [KNOWLEDGE-BASE.md](KNOWLEDGE-BASE.md) | Technical deep-dive notes and engineering trade-offs |
| [INTERVIEW-HANDBOOK.md](INTERVIEW-HANDBOOK.md) | Vietnamese + English technical Q&A preparation for SWE interviews |

---

## 2. Product, Requirements & Change Requests

| Folder / File | Scope |
|---|---|
| [product/PRD.md](product/PRD.md) | Product Requirements Document (`TG-001`) |
| [product/MVP-SCOPE.md](product/MVP-SCOPE.md) | MVP vs deferred scope boundaries |
| [product/PRODUCT-ROADMAP.md](product/PRODUCT-ROADMAP.md) | 8-phase, 58-task delivery plan (`TG-001`–`TG-058`) |
| [evaluation/EVALUATION-REPORT.md](evaluation/EVALUATION-REPORT.md) | Phase 6 evidence, reproducible evaluation, missed targets, and the Phase 7 handoff |
| [product/BUDGET-POLICY.md](product/BUDGET-POLICY.md) | Hard lifetime budget cap, envelopes, alert thresholds, and paid-AI gate |
| [product/ACCEPTANCE-LOG.md](product/ACCEPTANCE-LOG.md) | Formal authorization, review, and acceptance audit trail |
| [product/BUDGET-TRACKER.md](product/BUDGET-TRACKER.md) | Per-milestone budget acceptance log |
| [requirements/SRS.md](requirements/SRS.md) & [SRS-V2-ADDENDUM.md](requirements/SRS-V2-ADDENDUM.md) | Functional (`FR-01`–`FR-33`) and ISO/IEC 25010 Non-Functional (`NFR-01`–`NFR-14`) requirements |
| [requirements/USER-STORIES.md](requirements/USER-STORIES.md) & [ACCEPTANCE-SCENARIOS.md](requirements/ACCEPTANCE-SCENARIOS.md) | User stories and testable acceptance scenarios |
| [requirements/BUSINESS-RULES.md](requirements/BUSINESS-RULES.md), [USE-CASES.md](requirements/USE-CASES.md), [STATE-TRANSITIONS.md](requirements/STATE-TRANSITIONS.md), [PERMISSION-MATRIX.md](requirements/PERMISSION-MATRIX.md), [REQUIREMENTS-TRACEABILITY.md](requirements/REQUIREMENTS-TRACEABILITY.md) | Behavioral contracts, state machines, RBAC matrix, and RTM (`TG-003`) |
| [change-requests/CR-001-MASTER-UPDATE-V2.0.md](change-requests/CR-001-MASTER-UPDATE-V2.0.md) | Master Project Update V2.0 (Enterprise MVP, Two-Stage CV Screening, Flyway `V7`) |
| [change-requests/CR-002-ENTERPRISE-INFOSEC-USD20.md](change-requests/CR-002-ENTERPRISE-INFOSEC-USD20.md) | Enterprise InfoSec Coding Standard (`SEC-STD-001`), As-Is/To-Be sync (`TG-027`), forward-only `V8` tightening budget ceiling to **`USD 20.00`**, and `verify_cr002.py` transition |

---

## 3. Architecture, API, Security & UI/UX Specifications

> **Frozen Phase 1 SHA-256 Baselines:** The 6 files marked **FROZEN** below are cryptographically verified by `TG-*/verify.py` and CI. Never edit them directly; publish forward-only addenda instead.

| Domain | Baseline Document | V2.0+ Addendum / Companion |
|---|---|---|
| **System Architecture** | [architecture/SYSTEM-ARCHITECTURE.md](architecture/SYSTEM-ARCHITECTURE.md) | [architecture/ARCHITECTURE-V2-DIAGRAMS.md](architecture/ARCHITECTURE-V2-DIAGRAMS.md) (As-Is, Target MVP, Scalable Evolution, C4, ERD, DFD, STRIDE) |
| **Architecture Decisions** | [architecture/ADRS.md](architecture/ADRS.md) *(FROZEN — `ADR-001`..`012`)* | [architecture/ADRS-V2.md](architecture/ADRS-V2.md) (`ADR-013`..`016`+) |
| **Database & ERD** | [architecture/DATABASE-DESIGN.md](architecture/DATABASE-DESIGN.md) *(FROZEN)* | Forward-only Flyway migrations in `backend/src/main/resources/db/migration/` (`V1`–`V7+`) |
| **AI Pipeline** | [architecture/AI-PIPELINE-DESIGN.md](architecture/AI-PIPELINE-DESIGN.md) *(FROZEN)* | Two-Stage CV Quality Gate & Tiered AI strategy (`ADR-014`, `ADR-015`) |
| **API Contract** | [api/API-CONTRACT.md](api/API-CONTRACT.md) *(FROZEN)* | [api/API-CONTRACT-V2-ADDENDUM.md](api/API-CONTRACT-V2-ADDENDUM.md) |
| **Security & Privacy** | [security/SECURITY-PRIVACY-DESIGN.md](security/SECURITY-PRIVACY-DESIGN.md) *(FROZEN)* | [security/ENTERPRISE-INFOSEC-CODING-STANDARD.md](security/ENTERPRISE-INFOSEC-CODING-STANDARD.md) *(MANDATORY from `CR-002` — `SEC-STD-001`)* |
| **UI/UX Design** | [design/UI-UX-SPEC.md](design/UI-UX-SPEC.md) *(FROZEN — Figma `v0.2.0`)* | [design/UI-UX-SPEC-V2-ADDENDUM.md](design/UI-UX-SPEC-V2-ADDENDUM.md) |

---

## 4. Multi-Agent Coordination, Tasks & Archive (`docs/coordination/`)

| Path | Contents |
|---|---|
| [coordination/WORKFLOW-STATUS.md](coordination/WORKFLOW-STATUS.md) | Active Antigravity ↔ Codex handoff log & DB/commit slot ownership |
| [coordination/PROTOCOL.md](coordination/PROTOCOL.md) | Shared workspace coordination rules |
| [coordination/SOFTWARE-ENGINEERING-DIRECTIVE-v2.0.md](coordination/SOFTWARE-ENGINEERING-DIRECTIVE-v2.0.md) | Product Owner V2.0 engineering directive |
| `coordination/tasks/TG-XXX/` | Per-task briefs (`TASK-BRIEF.md`), plans, `IMPLEMENTATION-REPORT.md`, independent `REVIEW-REPORT.md`, `INTERVIEW-NOTES.md`, demo evidence, and `verify.py` scripts |
| [coordination/automation/README.md](coordination/automation/README.md) | Local Windows scheduler (`TalentGraph-Workflow`) runbook & runtime state |
| `coordination/archive/` | Historical point-in-time snapshots ([2026-12-01 snapshot](coordination/archive/PROJECT-STATUS-SNAPSHOT-2026-12-01.md), [2026-12-02 handoff](coordination/archive/HANDOFF-PROMPTS-2026-12-02.md)) archived cleanly out of top-level folders |

---

## 5. Companion Operational Guides

- [Repository Overview & Quick Start](../README.md)
- [Infrastructure Configuration (`infra/`)](../infra/README.md)
- [Scripts & Local Automation (`scripts/`)](../scripts/README.md)
