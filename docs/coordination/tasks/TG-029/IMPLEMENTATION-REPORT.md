# TG-029 v0.2.0 implementation report

## v0.2.0 Round 1 remediation

TG-029 v0.2.0 is `READY_FOR_REVIEW` on `feature/TG-029-ai-usage-tracking` at parent `61b0f60`. Codex returns the execution and database slots to Antigravity for Round 2 SEC-STD-001 review and Live Phase 4 Demo #3. Technical acceptance and local commit await `REVIEW_PASS` and demo evidence. Accepted progress is 28/58, Phase 4 6/7 and M4.2 3/4. Cumulative spend is USD 0.00 under the USD 20.00 lifetime cap.

[Antigravity's Round 1 review](REVIEW-REPORT.md) returned `CHANGES_REQUESTED` on v0.1.0. Codex implemented the following changes on the same branch and parent. The reviewer owns the closure verdict.

| Finding | Remediation and evidence |
| --- | --- |
| `TG29-R1-H1` | An exception while settling a verified charge invokes `markUncertainAndFreeze`. The ledger holds the project, applicable envelope and entry locks in canonical order, retains full reserved exposure in `UNCERTAIN` for a dispatching entry, and disables the project execution gate in the same transaction. Extraction and embedding return non-retryable uncertain failures. Blank provider IDs normalize to a missing reference. Live loopback cases cover duplicate and malformed nonblank billing references with a verified overage, rejection of the next dispatch, and successful settlement of a blank ID as SQL `NULL`. The fallback unit test covers a second database failure and checks the redacted warning. If recovery cannot reach PostgreSQL, the persisted `DISPATCHING` hold remains funded and the response still prohibits automatic retry. |
| `TG29-R1-H2` | Oversized HTTP responses retain uncertain exposure except for redirects and confirmed rejections (`400`, `401`, `403`, `429`). Provider tests and live loopback cases verify oversized `408`, `409`, `422` and `499` retain the complete hold where applicable. |
| `TG29-R1-M1` | The verifier's lexical pass strips Java comments while preserving strings, characters and text blocks. It rejects HTTP annotations under `aiusage`, checks both Admin route declarations against explicit method/path allowlists, and rejects nonliteral registrations and unsanctioned budget-related routes. Isolated verifier probes exercised these negative cases. |
| `TG29-R1-L1` | The two Admin actions explicitly return `Cache-Control: no-store`. The authorization filter deduplicates the identical Admin header without removing the eager policy on denied requests. The existing live assertion continues to require one header. `readBudget()` now owns a read-only `REPEATABLE_READ` transaction for direct SPI calls. |
| `TG29-R1-L2` | Reader unit tests cover utilization rounding, the percentage clamp and metadata redaction. Paid-dispatch unit tests cover verified release, explicit uncertainty, active-transaction refusal, settlement freeze, and redaction and hold retention when recovery throws. |

### v0.2.0 verification

| Gate | Observed result |
| --- | --- |
| Formatting | `npm.cmd run format:check` passed for Java and frontend. All five A4 source/test digests matched the Round 1 revision. |
| Frontend | `npm.cmd run lint`, `npm.cmd run typecheck`, `npm.cmd test` and `npm.cmd run build` passed. Vitest passed **69/69** cases in 15 files. |
| Maven unit | `mvn.cmd -o -B test` passed **315/315** on Java 21. Zero failures, errors, skips or CI-regex warnings. The NFR-08 unit request-correlation probe and sensitive-log scan passed. |
| Live PostgreSQL | `mvn.cmd -o -B test -Dgroups=postgres-it -Dtest.excludedGroups=` passed **65/65** on PostgreSQL 18.0 with V1–V8 validated and `AI_LIFETIME_CAP_USD=20.000000`. Zero failures, errors, skips, CI-regex warnings or NFR-08 sensitive-log matches. |
| Governance | `python -I -B docs/coordination/tasks/TG-029/verify.py`, `python -I -B docs/change-requests/verify_cr002.py`, the CI dynamic latest-task verifier, and `python -I -B scripts/automation/test_scheduler.py` passed. The chain verified V1–V8 bytes against `61b0f60`, six frozen Phase 1 documents, four archive artifacts, the mock defaults and the USD 20.00 ceiling. |
| Compose and Trivy | `docker compose --env-file .env.docker.example config --quiet` passed. Trivy Dockerfile scans found **0 HIGH/CRITICAL** findings on backend and frontend. |
| Gitleaks | The redacted scan of tracked and nonignored working-tree files with `.gitleaks.toml` found **0 leaks**. |

### v0.2.0 source fingerprint

`aacabe4a6ee24c161bf44998f762f5e83c2189f82c3b942da8254f50e8c9348d` across **30 non-Markdown files** relative to `61b0f60`. The fingerprint combines the sorted repo-relative UTF-8 paths, one NUL after each path and the binary SHA-256 digests of the corresponding files, including untracked source.

### v0.1.0 implementation and verification baseline

- **Submitted revision:** TG-029 v0.1.0 on `feature/TG-029-ai-usage-tracking`, based on accepted TG-028 commit `61b0f6037cc05f4f263b3e61119eef8ba4ed567d`.
- **Specification:** [Antigravity task brief v1.0.0](TASK-BRIEF.md). Independent review applies [SEC-STD-001](../../../security/ENTERPRISE-INFOSEC-CODING-STANDARD.md) and Live Phase 4 Demo #3.
- **Budget:** USD 20.000000 lifetime cap. Incremental and cumulative cost USD 0.00. Accepted progress is 28/58, Phase 4 6/7 and M4.2 3/4.

## Implementation

| Area | Behavior and boundaries |
| --- | --- |
| Atomic ledger | `AiUsageLedger` serializes money changes through the singleton project row, then the applicable envelope and cost-entry rows. The repository computes exact six-decimal exposure and preserves full reserves for `HELD`, `DISPATCHING` and `UNCERTAIN`. Admission checks the opaque attempt key before financial gates under the same lock. Verified settlements and non-AI imports record the actual cost. Overages and cap-level exposure freeze dispatch atomically. Reconciliation resolves uncertain holds through internal ledger methods. |
| Provider gateway | The Spring-wired gateway uses `AiDispatchGate` for provenance, provider settings, transport and tariffs, then leaves financial authorization to the locked ledger. `HELD` and `DISPATCHING` commit in separate short transactions before extraction or embedding HTTP starts. Active caller transactions fail closed before dispatch. Verified usage settles. Confirmed provider rejection releases the hold, including the legacy TG-026 zero-cost sentinel. Ambiguous billing retains the reserve. Mock uses the existing providers and creates zero holds. |
| Failure recovery | An exception after dispatch attempts to persist `UNCERTAIN`. If the database cannot write that state, the committed `DISPATCHING` row still consumes its full reserve. An unconfirmed dispatch transition is also kept funded for reconciliation. Duplicate operation keys and failed admission create no additional HTTP calls. Paid extraction at the Stage 2 worker retains its existing policy guard. Legacy isolated TG-026 adapters can make unledgered HTTP only to loopback under test-only profiles. |
| Admin APIs | `AiUsageAdminPort` keeps `aiusage` dependent only on `shared`. The administration service joins budget telemetry with screening counters in a read-only snapshot. Both GET routes require Admin and return `Cache-Control: no-store`. Cursor signatures bind to the admin account and endpoint. Entry keys order by timestamp descending and opaque operation key ascending. The entry projection exposes validated fields and excludes unrecognized operation identifiers, billing and approval references, and raw provider metadata. |
| A4 UI | The Admin workspace mounts a read-only budget monitor using the approved A4 visual hierarchy and existing tokens. It displays exact micro-USD amounts, explicit alert and gate states, non-binding envelopes, and keyset-paginated entries. Each read has its own loading, recovery and stale-response handling, with correlation IDs sent to Technical Details. Wide tables scroll inside keyboard-focusable regions. |

The project lock favors deterministic accounting over parallel budget writes. It is held only for short PostgreSQL transactions. A database lock across network time would serialize provider latency and delay recovery. Read-only keyset pagination keeps cursor boundaries stable for entries with identical timestamps. Multiple budgets would require a separate scoped design and review.

## Verification

| Gate | Observed result |
| --- | --- |
| Frontend and Java formatting | `npm.cmd run format:check` in `frontend/` passed. |
| Frontend lint, types, tests and build | `npm.cmd run lint`, `npm.cmd run typecheck`, `npm.cmd test` and `npm.cmd run build` passed. **69/69** Vitest cases across 15 files, including five A4 cases. |
| Maven unit | `mvn.cmd -o -B test` on Java 21 passed **298/298**. Zero failures, errors, skips or CI-regex warnings. The NFR-08 log scan found no sensitive matches and the unit request probes retained correlation IDs. |
| Live PostgreSQL integration | `mvn.cmd -o -B test -Dgroups=postgres-it -Dtest.excludedGroups=` passed **58/58** against the dedicated loopback PostgreSQL **18.0** database, with eight Flyway migrations validated. Zero failures, errors, skips, CI-regex warnings or NFR-08 sensitive log matches. Live cases covered both hold races, committed `DISPATCHING` before HTTP, verified settlement, confirmed release, uncertain billing, duplicate refusal after freeze, overage, non-AI import, RBAC and cursor redaction. |
| A4 viewport smoke check | Headless Chrome rendered the Vite production build against local synthetic API responses at **1440×960** and **390×844**. Both viewports stayed within their document width, including a populated cost table. No console or page errors. The refresh target was 44 pixels high. The mobile cost table scrolls within its focusable region. |
| Governance | TG-029 and CR-002 isolated Python verifiers, CI's dynamic latest-task selection of TG-029, and `scripts/automation/test_scheduler.py` passed. V1–V8 are byte-identical to `61b0f60`. The verifier chain confirms the six frozen Phase 1 files, all four archive artifacts, mock-only defaults and the seven-module DAG. |
| Compose and Trivy | `docker compose --env-file .env.docker.example config --quiet` passed. Trivy 0.76.2 Dockerfile configuration scans reported **0 HIGH/CRITICAL** for backend and frontend. |
| Gitleaks | Redacted scan of tracked and nonignored working-tree files with `.gitleaks.toml` found **0 leaks**. |

## Live Phase 4 Demo #3 handoff

Antigravity owns the independent full-stack run in disposable Compose project `tg029demo`. Use `http://localhost:5173` with separate synthetic candidate and Admin accounts created for the demo. Retain `AI_PROVIDER_MODE=mock`, `AI_PAID_DISPATCH_ENABLED=false`, `AI_LIFETIME_CAP_USD=20.000000` and an empty provider key. Follow the candidate CV upload through Stage 1 `VALID`, Stage 2 `mvp-1` and C4 canonical fact acceptance, then open Admin A2 screening and A4 usage. Record the 1440×960 and 390×844 browser facts, screenshots, console results, and disposal of the demo stack. A4 feedback should establish whether the mock label, disabled gate, USD 20.000000 cap and zero paid holds are clear, and whether a keyboard user can inspect and navigate the entries and their empty states. The mock run leaves paid alert scenarios to automated tests and synthetic loopback evidence.

## Source fingerprint

SHA-256 of the sorted non-Markdown source set from `61b0f60`, including nonignored untracked files. Each record is the UTF-8 repository-relative path, a NUL byte and the binary SHA-256 digest of its file contents.

`fa0245c2147da0ed21998c83a1222c23f659e8f9a38040ca421e2b507c843df9` across **27 files**. Antigravity matched this fingerprint in Round 1 and deferred Demo #3 to the corrected candidate.
