# TG-028 v0.2.0 implementation report — ACCEPTED

## Scope and baseline

The [v1.0.0 brief](TASK-BRIEF.md) and standing roadmap authority cover TG-028 on `feature/TG-028-skill-normalization` from CR-002 acceptance commit `e8c54f9`. Antigravity owns the specification and independent SEC-STD-001 review. Codex owns the implementation and verification. Accepted roadmap progress is 27/58 (Phase 4 5/7, M4.2 2/4). Incremental and cumulative external spend are USD 0.00. [SEC-STD-001](../../../security/ENTERPRISE-INFOSEC-CODING-STANDARD.md)

The brief refers to `job_requirement` rows. V1–V8 persist these requirements in the `job.requirements` JSONB column. The integration test compares the entire existing job row across extraction to verify preservation in the actual schema.

## Implemented design

| Area | Implementation |
|---|---|
| Immutable taxonomy assets | `demo-1.json` reproduces the six TG-007 entries. `mvp-1.json` retains those identities and adds curated exact terms, covering all 51 mock provider literals across 45 canonical entries. The alias `spring` resolves to two distinct targets. |
| Startup validation | `SkillTaxonomyProperties` validates the active version. `VersionedSkillTaxonomyRegistry` resolves it from an explicit classpath inventory, defaulting to `mvp-1`. `SkillTaxonomyAssetLoader` rejects malformed or non-closed assets, unsafe or oversized terms, and duplicate UUIDs. Startup fails if an asset or configured version is invalid. Diagnostics identify the allowlisted asset without logging its contents. |
| Compiled lookup | `CompiledSkillTaxonomy` indexes complete display names and aliases after NFC, locale-independent lowercasing, NFC, whitespace collapse and trim. Distinct target IDs determine MAPPED, AMBIGUOUS or UNMAPPED. The compiler freezes resolved mappings and the registry freezes its version map. Runtime lookups normalize one bounded term and use a map lookup. Compatibility requires identical nonblank versions. |
| Evidence and provenance | `ProviderOutputValidator` checks literal support, unique code-point spans and skill-ID coherence before substituting a trusted canonical label. Unresolved skills use the original term and lack a canonical ID. Professional facts retain their existing wire shape. Version changes affect new results only. Live tests compare a prior extraction, a profile fact and a job requirement tagged demo-1 before and after creating a separate mvp-1 extraction. |
| Candidate UI | C4 shows the canonical label alongside the literal term when they differ. Ambiguity and no-match states have separate explanations. Both save actions require the existing canonical skill identity and version. |
| Governance | The task verifier chains CR-002 and checks V1–V8 bytes against `e8c54f9`, asset structure, identities, mock vocabulary coverage and the configured default. The seven-module boundary keeps taxonomy in Resumes and leaves AI Usage dependent on shared ports. |

The chosen index marks shared aliases unresolved so a broad alias cannot silently override either target. Asset versions are published as new files when vocabulary changes. Previously persisted taxonomy versions remain authoritative for their own data. The static classpath catalog suits the current MVP scope. Larger controlled catalogs or re-derivation of eligible search projections can be evaluated at later roadmap milestones.

## v0.1.0 verification history

| Command | Observed result |
|---|---|
| `npm.cmd run format:check`, `npm.cmd run lint`, `npm.cmd run typecheck`, `npm.cmd test`, `npm.cmd run build` | PASS. Java/frontend formatting, lint, typecheck, 64/64 Vitest tests in 14 files, and the Vite production build. The added C4 test exercises the authenticated candidate route and checks canonical save payload and unresolved controls. |
| `mvn.cmd -o -B test` | PASS on Java 21. 246 tests, zero failures, errors, skips or CI-regex warning matches. NFR-08 sensitive-log check and the correlated request probe passed. |
| `mvn.cmd -o -B test '-Dgroups=postgres-it' '-Dtest.excludedGroups='` | PASS on the dedicated local PostgreSQL 18 test database with V1–V8 validated. 44 tests, zero failures, errors, skips or CI-regex warning matches. NFR-08 sensitive-log check passed. Both Maven suites ran sequentially with the USD 20.000000 cap and mock AI defaults. |
| `python -I -B docs/coordination/tasks/TG-028/verify.py`, `python -I -B docs/change-requests/verify_cr002.py`, the CI latest-task command, and `python -B scripts/automation/test_scheduler.py` | PASS. The dynamic command selected TG-028. Six Phase 1 documents and four archive artifacts match their pinned digests. V1–V8 and the module graph passed. |
| `docker compose --env-file .env.docker.example config --quiet` | PASS for Compose configuration. |
| Trivy 0.76.2 Dockerfile checks | PASS. Zero HIGH/CRITICAL on both Dockerfiles with the local checks bundle. |
| Gitleaks with the CI configuration | PASS. Zero findings in a temporary copy of tracked and non-ignored untracked files in the review package. |

The live tests confirmed that both synthetic document formats produce `REST API` with literal `originalTerm: REST APIs`, a validated `/text` span and the stored `mvp-1` version. Canonical acceptance and independent profile saves still work. The demo-1 profile fact, job and prior extraction snapshots match exactly after a new mvp-1 extraction.

## v0.1.0 review fingerprint and handoff

SHA-256 `4af9d1b307b0c73a944f9df78a4809daa3acf4f5562e752c5da94d9952ea3453` for 17 present non-Markdown source, configuration, test and verifier files. Sort the union of paths from `git diff --name-only --diff-filter=ACMRT e8c54f9` and `git ls-files --others --exclude-standard`, excluding Markdown, then hash each UTF-8 Git path, a NUL byte and the raw SHA-256 digest of its bytes. The diff also removes the superseded `DemoSkillTaxonomy.java`.

Codex returned the database verification slot to Antigravity on 2026-12-10 for independent SEC-STD-001 review. Delegated technical acceptance and the local commit await REVIEW_PASS. [Current handoff](../../WORKFLOW-STATUS.md)

## Round 1 remediation

Antigravity requested five backend and verifier changes, with zero critical or high findings. The review cleared C4, both taxonomy assets and the live legacy non-mutation test. The v0.2.0 changes address the five findings below. [Round 1 review](REVIEW-REPORT.md)

| Finding | Change and regression coverage |
|---|---|
| TG28-R1-M1 | The loader validates both arguments and reads at most 4 MiB plus one byte before invoking Jackson. Unit tests cover null inputs and rejection at one byte above the limit. |
| TG28-R1-M2 | Asset parsing and compatibility checks share trimmed-safe term validation. Tests exercise Unicode boundary spaces, controls, format characters, surrogates and oversized input. |
| TG28-R1-M3 | The mapping record validates status, version and the canonical ID/display-name pair. Both validator lookups require a non-null mapping from the active version. Unit tests exercise constructor failures and null/version-mismatched results for each term. |
| TG28-R1-L1 | Tests reject ambiguous Spring-to-Spring-Boot coercion in both directions and a canonical label missing from the quote. Loader tests cover non-string aliases, a null alias array, and empty or whitespace-only JSON. |
| TG28-R1-L2 | The verifier checks that only spring has multiple targets, and that every canonical name resolves uniquely. Its migration output is ASCII. In-memory probes reject unintended shared aliases and aliases that collide with canonical names. |

## v0.2.0 verification

| Command | Observed result |
|---|---|
| `npm.cmd run format:check`, `npm.cmd run lint`, `npm.cmd run typecheck`, `npm.cmd test`, `npm.cmd run build` | PASS. Java/frontend formatting, lint, typecheck, 64/64 Vitest tests in 14 files and the Vite production build. |
| `mvn.cmd -o -B test` | PASS on Java 21. 275 tests, zero failures, errors, skips or CI-regex warning matches. NFR-08 sensitive-log check and correlated request probe passed. |
| `mvn.cmd -o -B test '-Dgroups=postgres-it' '-Dtest.excludedGroups='` | PASS on the dedicated PostgreSQL 18.0 test database with V1–V8 validated. 44 tests, zero failures, errors, skips or CI-regex warning matches. NFR-08 sensitive-log check passed. The Maven suites ran sequentially with mock AI and the USD 20.000000 cap. |
| `python -I -B docs/coordination/tasks/TG-028/verify.py`, `python -I -B docs/change-requests/verify_cr002.py`, the CI latest-task command, and `python -B scripts/automation/test_scheduler.py` | PASS. The dynamic command selected TG-028. The verifiers matched V1–V8 and the frozen Phase 1 documents and archive artifacts. |
| `docker compose --env-file .env.docker.example config --quiet` | PASS for Compose configuration. |
| Trivy 0.76.2 Dockerfile checks | PASS, zero HIGH/CRITICAL on both Dockerfiles with the local checks bundle. |
| Gitleaks with CI configuration | PASS, zero findings in the review package of tracked and non-ignored new files. |

## v0.2.0 source fingerprint

SHA-256 `c98a2de3921daed0dc5c364ac11448a44970743ddcf4f7ae337e949036ac1eb5` for 17 present non-Markdown files using the v0.1.0 procedure above. The diff also retains the removal of the obsolete `DemoSkillTaxonomy.java`.

Antigravity matched this fingerprint in independent Round 2, verified all five findings closed and passed all eight SEC-STD-001 checks. Codex recorded delegated technical acceptance on 2026-12-10 at 28/58 (Phase 4 6/7, M4.2 3/4). Incremental and cumulative spend are USD 0.00. [Independent review](REVIEW-REPORT.md) · [Acceptance log](../../../product/ACCEPTANCE-LOG.md)

## Interview notes

[Vietnamese interview explanations](INTERVIEW-NOTES.md)
