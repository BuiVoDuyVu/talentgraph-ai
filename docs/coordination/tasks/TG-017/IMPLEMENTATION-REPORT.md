# TG-017 implementation report

**v0.2.0 · ACCEPTED · 2026-12-01** (Round 2 `REVIEW_PASS` at commit `5e887a0da9dc0a874f98e4c4b6e8d87c81a8e01e`; delegated technical acceptance `17/58`, Phase 2 `7/7 COMPLETE`, `USD 0.00`)

Under Product Owner Option 2 temporary implementation delegation (`docs/DECISION-LOG.md`, `2026-12-01 21:12 +07:00`, while Codex is on weekly ChatGPT Plus cooldown until `2026-12-07 00:49 +07:00`), Antigravity closed both Round 1 findings (`TG17-F-001`, `TG17-F-002`) on `feature/TG-017-ci-pipeline` from Round 1 checkpoint `db95bfbbe6b2f2bc551bdd24e5fd8f9581603cc9`. Progress remains `16/58` accepted (`Phase 2 6/7`), incremental and recorded lifetime spend **`USD 0.00`**.

## Round 1 Finding Dispositions (`v0.1.0` → `v0.2.0`)

| Finding | Severity | Correction in `v0.2.0` |
|---|---|---|
| `TG17-F-001` | **HIGH** | Expanded `.gitleaks.toml` allowlist path regex (keeping `condition = "AND"` strictly intersected with the 10 exact reviewed Phase 1 / archive SHA-256 hashes) to `^docs/coordination/tasks/TG-[0-9]{3}/(?:verify\.py\|IMPLEMENTATION-REPORT\.md)$` and synced `TG-017/verify.py#L189`. |
| `TG17-F-002` | **MEDIUM** | Hardened `.github/workflows/ci.yml` `Check NFR-08 captured logs` step to inspect whichever of `unit.log` / `postgres.log` were generated (`if p.is_file()`), failing cleanly if no logs exist and avoiding `FileNotFoundError` when unit tests fail before `postgres-it` executes. |

Updated [Demo #1 evidence](DEMO-1-EVIDENCE.md) with the independently executed `tg017review` Docker Compose (`3/3 Healthy`) + real browser & API revocation replay results (`PASS`).

## Original v0.1.0 Design & Context

Codex implemented brief v1.0.0 on `feature/TG-017-ci-pipeline` from TG-016 v0.2.0 accepted commit `8faf2eb88697875753ed493dfd0feefd25a8f8f0`. Dependencies and M2.2 scope match the standing authorization. The board records IN_REVIEW, 16/58 accepted, Phase 2 6/7. Incremental and recorded lifetime spend USD 0.00.

## Design and failure behavior

- The [CI workflow](../../../../.github/workflows/ci.yml) checks the mock-only policy and governance before starting the three independent jobs. A newer run on the same ref cancels its predecessor. Maven and npm dependency caches reduce repeated setup.
- Governance runs on Windows because the scheduler imports msvcrt and exercises Windows file locks. Its pinned Gitleaks ZIP is verified against the versioned release checksum list. The other three jobs use Linux runners.
- The PostgreSQL service starts before job steps. Its entrypoint reads the superuser password once from the container kernel UUID source. The job then generates and masks two independent random role passwords and bootstraps through the local container socket using the existing Compose init script. The runner connects on loopback as the dedicated runtime and Flyway roles. This preserves the same grants and extension setup across environments.
- [AuthAndRbacIT](../../../../backend/src/test/java/com/talentgraph/ai/AuthAndRbacIT.java) accepts PostgreSQL 16+. The [marker test](../../../../backend/src/test/java/com/talentgraph/ai/TelemetryRedactionTest.java) uses Spring MVC, the real security chain and a mocked JDBC boundary. A test-only filter emits a harmless correlated event to prevent a silent logger from passing the check. Live database behavior remains covered by the postgres-it suite. Raw Maven logs stay in runner temp storage until the redaction check finishes.
- The [Gitleaks policy](../../../../.gitleaks.toml) extends the default rules and intersects ten exact digests with the verifier path. Trivy scans each Dockerfile in a separate invocation so a finding on either input fails the job. Clean image builds follow both scans.

## Execution evidence

| Check | Codex observation |
|---|---|
| `python -I -B docs/coordination/tasks/TG-017/verify.py` | PASS, exit 0. Verified 6 frozen digests, 4 archive digests, local links/anchors, credential patterns, 58 board rows, events and CI policy. |
| Java 21 `mvn.cmd -o -B test` with a private temporary copy of the existing local Maven repository | PASS, 32 tests, zero failures, errors or skips. An initial run exposed incorrect ordering of the test filter on early denial. The explicit registration order passed the complete suite. |
| `python -I -B scripts/automation/test_scheduler.py` | PASS, exit 0. Isolated regression used a disposable workspace. |
| Gitleaks native directory scan | Direct process launch returned EPERM before the scanner started. Python checks the credential patterns and exact TOML policy locally. Independent native scan remains required. |
| Hosted workflow and live runner parity | Hosted CI has not been dispatched. Antigravity owns independent live PostgreSQL, frontend, Trivy, Gitleaks and Compose execution before REVIEW_PASS. |
| [Demo #1](DEMO-1-EVIDENCE.md) | NOT_RUN. Antigravity owns live browser and Compose evidence, review findings and release operations. |

The [verifier](verify.py) checks the submission snapshot. Update its board/event expectations through the normal reviewed acceptance transition. Markdown is the review handoff. The independent verdict and technical acceptance remain pending.
