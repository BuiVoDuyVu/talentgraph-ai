# Backend owner cross-check for TG-026

The owner assigned Codex the backend handoff on the local TG-026 branch. The parent is TG-025 commit `f461038`. Antigravity authored the provider implementation. This report records Codex's source inspection and corrections. Independent review belongs to Antigravity.

| Scope | Backend-owner assessment |
|---|---|
| TG-018, TG-005/006 D2 | ProfileService binds account, profile and fact identifiers. Accepting a CV-derived fact checks the live owned resume, source revision and completed job under locks. An owner-authored fact clears extraction provenance. Synthetic profile discovery checks verified provenance and opt-in. |
| TG-019 | CompanyAndJobService restricts company changes by membership and revision. The public directory builds filters from fixed SQL fragments and binds values, the keyset tuple and limit. |
| TG-020/021, TG-005 D1 | ApplicationService locks account/session, company, profile and job before submission. PipelineService locks the application for stage transitions. ApplicationPurgeAdapter locks affected application IDs in order, freezes identifying state, clears actor references and removes saved jobs and shortlist entries during cleanup. |
| TG-023, TG-008 | ResumeService checks private ownership and revocation. CleanupProcessor and journal replay acquire domain locks before the journal cursor. Profile/resume purge includes screening rows, duplicate references and extraction dependencies. Review covered the private storage and database boundary using synthetic data. |
| CR-001, ADR-013/014 | V7 adds the USD 100 constraint and screening state. The code reads live exposure from PostgreSQL. A read-only snapshot cannot reserve concurrent calls against the same remaining balance. TG-029 owns transactional reservations; real paid dispatch requires that gate and separate spending approval. |
| TG-024, ADR-016 | Checked owner-scoped duplicate queries, live resume filters and the prior parser review dispositions. Stage 1 unit and integration coverage is evidence for the tested inputs. Dataset-level false-positive and fairness metrics remain Phase 6 work. |
| TG-025, TG-007 | Claims use short transactions and SKIP LOCKED. Publication checks the generation and database lease after locking profile, resume and job. Human review locks the resume before the job and screening row. These lock paths and the integration tests cover specific concurrent schedules. |
| TG-026, ADR-015 | The gateway checks eligibility and synthetic provenance before routing. The HTTP adapter bounds response bytes, applies a deadline and disables redirects. The mock embedding path uses unsigned SHA-256 buckets. The verifier checks all seven modules, the shared package, and absence of AI Usage dependencies on other business modules. |

## Corrections submitted for review

1. The API key gate validated a trimmed value in two paths. Leading and trailing control characters or whitespace could pass despite the printable, non-whitespace contract. Both paths now validate the original value. The existing gateway regression includes leading space and trailing newline cases.
2. The mandatory repository verifier rejected a user-info URI fixture and provider-shaped synthetic strings. Replaced them with a reserved example address and distinct local markers. The HTTP contract test still verifies the Authorization header and checks that neither the local key nor the error-body marker appears in the safe error.
3. Added the missing TG-026 verifier named by brief v1.0.0. It reuses the existing workspace scans, checks frozen file bytes and applied migrations against the accepted Git parent, then verifies module dependencies. The historical TG-025 command retains its default acceptance checks.

## Evidence limits

The supplied handoff describes ten Round 1 findings. At audit time the task directory contained the brief and implementation report but no independent REVIEW-REPORT.md. Codex cannot attest to the disposition of all ten from that statement. Antigravity should supply the versioned review record and independently verify this revision. See the [implementation report](IMPLEMENTATION-REPORT.md) for execution results.
