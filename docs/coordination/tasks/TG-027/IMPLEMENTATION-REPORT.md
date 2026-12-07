# TG-027 v0.2.1 implementation report — ACCEPTED

## Review scope

Review the working tree on `feature/TG-027-structured-outputs-validation` against local parent `9da32af`. The [brief](TASK-BRIEF.md) and [approved plan](IMPLEMENTATION-PLAN.md) name predecessor v0.2.1. The committed and technically accepted predecessor is TG-026 v0.2.2. Codex owns backend delivery, integration testing and this report. Antigravity delivered C4 and owns the independent review. The roadmap count at submission is 26/58. Incremental spend is USD 0.00.

## Implementation and control evidence

| Boundary | Implementation and verification |
|---|---|
| Authentication and object access | The existing Self route authenticates a candidate with a live profile. ExtractionController rejects extra query parameters and the identity filter supplies Cache-Control: no-store. ExtractionRepository binds account and resume IDs in one parameterized query, joins the latest job and checks both revocation flags and the extraction source revision. Foreign and revoked resumes return 404. Pending work returns 409 EXTRACTION_PENDING and unsuccessful terminal work returns 409 INVALID_STATE. |
| Untrusted input and provider output | Stage2ExtractionService checks local fixture provenance, sends only the redacted window and refuses paid dispatch. Stage 1 eligibility precedes provider invocation. ProviderOutputValidator bounds UTF-8 bytes and array sizes, rejects duplicate keys, trailing tokens, unexpected fields, sensitive signals, embedded instructions, NUL and isolated surrogate code units. Model output cannot set server IDs or provenance. Detection uses explicit rules on curated synthetic fixtures. General personal-data and instruction detection in arbitrary CVs is outside the demonstrated coverage. |
| Evidence and minimization | EvidenceOffsetResolver requires one exact occurrence, checks code-point bounds and masks, then compares the source slice. Unsupported suggestions add their category to unknownFields. A wholly unsupported proposal fails. The read DTO exposes validated values and ranges and omits file bytes, raw quotes and normalized source text. The six-entry demo-1 taxonomy resolves whole terms and its declared aliases. |
| Transaction and retry | The existing worker executes the provider outside its write transaction. Its publish path locks the profile, resume and job, verifies the live lease, generation and revisions, then writes extraction and completion together. Hard denial terminates immediately. Retryable responses use bounded worker backoff. Generation fencing protects against stale workers. Bounded input, bounded suggestions and the existing claim mechanism govern per-job work. Load benchmarking belongs to a later milestone. |
| UI and provenance | EvidenceInspectorPanel consumes extractionId, versions, sourceRevision, suggestions, nullable skill fields, unknownFields and half-open /text ranges. The HTTP layer supplies the correlation ID. C4 preserves original array indexes for ACCEPT_FROM_CV and omits evidence fields for KEEP_INDEPENDENTLY. React renders values as text. The panel handles pending reads, invalid state, revision reload and keyboard focus restoration. |

The task-level security review used the access control, validation, API and data-protection areas of [OWASP ASVS 5.0](https://owasp.org/www-project-application-security-verification-standard/), object/function authorization and resource limits in the [API Top 10](https://owasp.org/API-Security/editions/2023/en/0x11-t10/), and prompt injection, sensitive information disclosure and improper output handling in the [LLM Top 10](https://genai.owasp.org/llm-top-10/). Independent review and application-wide Level 2 assessment are separate gates.

## Round 1 contract ruling and remediation

Antigravity confirmed that the frozen TG-006 FactWrite contract and V2 require a canonical ID and taxonomy version for every SKILL write. C4 disables both save actions for unresolved skills and displays the reason. Antigravity also fixed C4's conflict recovery, cross-resume save sequencing and stale screening banner. Codex preserved those frontend changes. See the [Round 1 verdict](REVIEW-REPORT.md) and [FactWrite contract](../../../api/API-CONTRACT.md).

| Finding | Round 2 submission |
|---|---|
| HIGH-1 | Stage 2 admits only the current processing-job generation with a live lease. The provider receives a domain-separated HMAC-derived UUID and durable attempt ordinal. Keys come from `AI_OPERATION_KEY_HMAC_KEY`. Local and test profiles can use an ephemeral key when it is unset. Tests cover key derivation, distinct attempts and denial of a stale generation while the successor has a live lease. |
| HIGH-2 | Reject ISO control, Unicode format and isolated surrogate code points. Forbid untrimmed values and original terms. Quotes may contain LF for verbatim multiline evidence with a null line index. |
| HIGH-3 | Enforce token boundaries including punctuation used by programming-language names and dotted terms. A SKILL must use matching normalized terms or resolve both terms to the same canonical ID. |
| MEDIUM-1 | Match negation in the relevant clause, including contractions and zero-experience phrasing. Exempt benign phrases and certificate numbers. |
| MEDIUM-2 | Check sensitive age, race and health terms in context. Validate model version length, visible text and control/format exclusions before creating the extraction payload. |
| MEDIUM-4 | Add strict parser, evidence and regression tests. Live HTTP tests check no profile, invalid query parameters, no-store headers and both pending states. Cleanup and lease/cancellation checks verify the resulting database rows. |
| LOW-1 | Stage 2 emits structured outcomes with an opaque key, bounded provider/model identifiers and fixed safe reasons. Provider text, quotes and raw job identifiers stay outside the event. |
| LOW-2 | Use a dedicated ExtractionView with ordered unknown fields. Read live profile, resume and extraction in a read-only REPEATABLE READ transaction. Obtain taxonomy version through the lookup and clear canonical IDs on unresolved mappings. Correct the integration test's malformed dash. |

## v0.1.0 verification history

Windows local workspace, Java 21.0.13, offline Maven and a dedicated local `talentgraph_test` database. Database connection settings came from the private local environment. Only one Maven process used the database slot.

| Command | Observed result |
|---|---|
| `npm.cmd run format:check` in frontend | PASS for changed Java and frontend sources using the repository formatter. |
| `npm.cmd run lint`, `npm.cmd run typecheck`, `npm.cmd test`, `npm.cmd run build` | PASS. TypeScript clean, 14 Vitest files and 62/62 tests passed, Vite production build succeeded. |
| `mvn.cmd -o -B test` in backend | PASS, 123 tests, zero failures, errors, skips or CI-regex warnings. |
| `mvn.cmd -o -B test '-Dgroups=postgres-it' '-Dtest.excludedGroups='` in backend | PASS on PostgreSQL 18.0, 36 tests, zero failures, errors, skips or CI-regex warnings. The CI sensitive-log checks passed for both Maven logs and the unit log contained a correlated request. |
| `python -B docs/coordination/tasks/TG-027/verify.py` | PASS for local links, six frozen document hashes, seven applied migrations, credential patterns and the module graph. |
| Gitleaks on the review package | PASS, zero findings with CI configuration. |
| `python -B scripts/automation/test_scheduler.py` | PASS for the isolated scheduler regression suite. |

Two earlier integration runs exposed test setup assumptions. The cross-owner case now creates the other candidate's profile before exercising the Self route. Separate test contexts isolate per-peer login buckets. Each document fixture saves eligible suggestions with their original evidence index, verifies immediate denial after revocation and runs the actual cleanup processor before checking derived rows. Production authentication, rate limits and deletion semantics were preserved.

Gitleaks 8.30.1 used `gitleaks dir . --config .gitleaks.toml --redact --no-banner` on a temporary checkout-equivalent copy of tracked and non-ignored untracked files. An additional scan of the developer machine's entire workspace found seven matches, all confined to the Git-ignored local `.env`. No values were printed or added to the review package. The ignore policy and scanner rules are unchanged.

## v0.2.0 verification

| Command | Observed result |
|---|---|
| `npm.cmd run format:check` | PASS for changed Java and frontend sources. Formatting the worker against the repository baseline verified that its only semantic delta is forwarding generation and attempts to Stage 2. |
| `mvn.cmd -o -B test` | PASS, 183 tests, zero failures, errors, skips or CI-regex warnings. Correlated request and NFR-08 sensitive-log checks passed. |
| `mvn.cmd -o -B test '-Dgroups=postgres-it' '-Dtest.excludedGroups='` | PASS on PostgreSQL 18.0, 36 tests, zero failures, errors, skips or CI-regex warnings. The captured integration log passed the NFR-08 sensitive-log check. |
| `npm.cmd run lint`, `npm.cmd run typecheck`, `npm.cmd test`, `npm.cmd run build` | PASS, 63/63 Vitest in 14 files and Vite production build completed. |
| `python -B docs/coordination/tasks/TG-027/verify.py`, `python -B docs/change-requests/verify_cr001.py`, `python -B scripts/automation/test_scheduler.py` | PASS, including six frozen document hashes, seven applied migrations and the existing module graph. |
| Gitleaks 8.30.1, CI configuration and redaction | PASS, zero leaks in tracked and non-ignored untracked review files. |

The first Round 2 database run found duplicate `no-store` directives. The controller now uses the existing identity filter's header. The live assertion still requires exactly one directive.

## Round 2 dispositions

Antigravity independently verified all nine Round 1 findings closed, with zero critical or high findings. Codex addressed the two backend findings from [Round 2](REVIEW-REPORT.md).

| Finding | Change and regression coverage |
|---|---|
| R2-MEDIUM-1 | Reject a missing job ID or a nonpositive attempt ordinal before deriving the HMAC. Strip surrounding whitespace for placeholder detection and preserve configured key bytes for valid keys. Ephemeral keys require all effective profiles to be local, test or postgres-it. Tests cover mixed active and default profiles, a padded placeholder under prod, a missing ID and zero or negative attempts. |
| R2-LOW-1 | Reject a model version with surrounding whitespace before saving a payload. The existing invalid-version test now covers a padded value. |
| R2-MEDIUM-2 | Antigravity fixed C4's profile-reload spinner and added a deferred-reload regression assertion. Codex ran the supplied frontend without changes. |

## v0.2.1 verification

| Command | Observed result |
|---|---|
| `mvn.cmd -o -B test` | PASS, 186 tests with zero failures, errors, skips or CI-regex warnings. The correlated request and NFR-08 sensitive-log checks passed. |
| `mvn.cmd -o -B test '-Dgroups=postgres-it' '-Dtest.excludedGroups='` | PASS on live PostgreSQL 18.0, 36 tests with zero failures, errors, skips or CI-regex warnings. The NFR-08 sensitive-log check passed. |
| `npm.cmd run format:check`, `npm.cmd run lint`, `npm.cmd run typecheck`, `npm.cmd test`, `npm.cmd run build` | PASS, including Java and frontend formatting, 63 Vitest tests in 14 files and the Vite production build. |
| `python -B docs/coordination/tasks/TG-027/verify.py`, `python -B docs/change-requests/verify_cr001.py`, `python -B scripts/automation/test_scheduler.py` | PASS. Six frozen Phase 1 document hashes and seven applied Flyway migrations match. |
| Gitleaks 8.30.1 with CI configuration and redaction | PASS, zero leaks in tracked and non-ignored untracked review files. |

## v0.2.1 review source fingerprint

SHA-256 `30300e967d7cd0fe203cdaaf89709d08abc50b8b14209aebd835de5e07d151cb`. This uses the same source paths and hashing procedure as v0.2.0 below.

Codex handed the database verification slot to Antigravity for Round 3 on 2026-12-07. Antigravity matched this fingerprint, closed all 12 findings and returned REVIEW_PASS and the local DB and commit slot. Codex then recorded delegated technical acceptance at 27/58 (Phase 4 5/7, M4.2 2/4). Incremental and cumulative spend were USD 0.00. See the [independent verdict](REVIEW-REPORT.md) and [acceptance log](../../../product/ACCEPTANCE-LOG.md).

The staged source fingerprint is `2809f13b470686fe5a4837a8fc6775137815fa86d6fd3ef0a545751ab2ed9128`. The sole byte difference from the reviewed workspace is CRLF versus LF in the unchanged synthetic fixture manifest. Its staged blob matches the TG-026 parent. All changed review sources preserve their reviewed bytes.

## Interview notes

See the task-specific Vietnamese explanation in [interview notes](INTERVIEW-NOTES.md).

## v0.2.0 review source fingerprint

SHA-256 `8ecad9400e44632e4a94461fefc1158c77e60cb846ec50300602a54518dc264b`. To reproduce it, sort tracked and non-ignored untracked paths from `git ls-files --cached --others --exclude-standard`, retain files in backend/src and frontend/src and the TG-027 verifier, and hash the concatenation of each UTF-8 Git path, a NUL byte and its raw SHA-256 file digest. The v0.1.0 fingerprint and verdict are recorded in the [Round 1 review](REVIEW-REPORT.md).

Antigravity verified this fingerprint in Round 2. The outcome and follow-up findings are recorded in the [review report](REVIEW-REPORT.md).
