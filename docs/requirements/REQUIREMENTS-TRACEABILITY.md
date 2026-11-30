# Requirements traceability

TG-003 v0.1.1 | ACCEPTED | 2026-11-29

The accepted [SRS](SRS.md), [stories](USER-STORIES.md) and [acceptance scenarios](ACCEPTANCE-SCENARIOS.md) define the identifiers below. Each row identifies its primary TG-003 contract. Shared access, deletion and budget rules also apply wherever the operation touches protected data or a provider. The final three rows preserve optional scope without granting implementation authority.

| Requirement | Story | Baseline acceptance scenarios | TG-003 rule and use case | Behavior |
|---|---|---|---|---|
| FR-01 | US-01 | AC-01a, AC-01b | [TG3-BR-01](BUSINESS-RULES.md#tg3-br-01) / [UC-01](USE-CASES.md#uc-01) | Identity and sessions |
| FR-02 | US-02 | AC-02a, AC-02b | [TG3-BR-02](BUSINESS-RULES.md#tg3-br-02) / [UC-02](USE-CASES.md#uc-02) | Profile control |
| FR-03 | US-03 | AC-03a, AC-03b | [TG3-BR-03](BUSINESS-RULES.md#tg3-br-03) / [UC-03](USE-CASES.md#uc-03) | Company authority and publication |
| FR-04 | US-04 | AC-04a, AC-04b | [TG3-BR-04](BUSINESS-RULES.md#tg3-br-04) / [UC-04](USE-CASES.md#uc-04) | Published listings and saves |
| FR-05 | US-05 | AC-05a, AC-05b | [TG3-BR-05](BUSINESS-RULES.md#tg3-br-05) / [UC-05](USE-CASES.md#uc-05) | Application uniqueness |
| FR-06 | US-06 | AC-06a, AC-06b | [TG3-BR-06](BUSINESS-RULES.md#tg3-br-06) / [UC-06](USE-CASES.md#uc-06) | Manual recruitment stages |
| FR-07 | US-07 | AC-07a, AC-07b | [TG3-BR-07](BUSINESS-RULES.md#tg3-br-07) / [UC-07](USE-CASES.md#uc-07) | Private ingestion |
| FR-08 | US-08 | AC-08a, AC-08b, AC-08c | [TG3-BR-08](BUSINESS-RULES.md#tg3-br-08) / [UC-08](USE-CASES.md#uc-08) | Durable claims and recovery |
| FR-09 | US-09 | AC-09a, AC-09b | [TG3-BR-09](BUSINESS-RULES.md#tg3-br-09) / [UC-09](USE-CASES.md#uc-09) | Evidence-bound extraction |
| FR-10 | US-10 | AC-10a, AC-10b | [TG3-BR-09](BUSINESS-RULES.md#tg3-br-09) / [UC-09](USE-CASES.md#uc-09) | Evidence-bound extraction |
| FR-11 | US-11 | AC-11a, AC-11b | [TG3-BR-10](BUSINESS-RULES.md#tg3-br-10) / [UC-10](USE-CASES.md#uc-10) | Eligible retrieval and fusion |
| FR-12 | US-12 | AC-12a, AC-12b | [TG3-BR-10](BUSINESS-RULES.md#tg3-br-10) / [UC-10](USE-CASES.md#uc-10) | Eligible retrieval and fusion |
| FR-13 | US-13 | AC-13a, AC-13b | [TG3-BR-10](BUSINESS-RULES.md#tg3-br-10) / [UC-10](USE-CASES.md#uc-10) | Eligible retrieval and fusion |
| FR-14 | US-14 | AC-14a, AC-14b | [TG3-BR-11](BUSINESS-RULES.md#tg3-br-11) / [UC-11](USE-CASES.md#uc-11) | Explainable fit and skill gaps |
| FR-15 | US-15 | AC-15a, AC-15b | [TG3-BR-11](BUSINESS-RULES.md#tg3-br-11) / [UC-11](USE-CASES.md#uc-11) | Explainable fit and skill gaps |
| FR-16 | US-16 | AC-16a, AC-16b | [TG3-BR-12](BUSINESS-RULES.md#tg3-br-12) / [UC-12](USE-CASES.md#uc-12) | Manual shortlist |
| FR-17 | US-17 | AC-17a, AC-17b | [TG3-BR-13](BUSINESS-RULES.md#tg3-br-13) / [UC-13](USE-CASES.md#uc-13) | Scoped administration |
| FR-18 | US-18 | AC-18a, AC-18b | [TG3-BR-14](BUSINESS-RULES.md#tg3-br-14) / [UC-14](USE-CASES.md#uc-14) | Deletion and revocation |
| FR-19 | US-19 | AC-19a, AC-19b, AC-19c, AC-19d | [TG3-BR-15](BUSINESS-RULES.md#tg3-br-15) / [UC-15](USE-CASES.md#uc-15) | Lifetime cost reservation |
| FR-20 | US-20 | AC-20a, AC-20b | [TG3-BR-10](BUSINESS-RULES.md#tg3-br-10) / [UC-10](USE-CASES.md#uc-10) | Eligible retrieval and fusion |
| FR-21 | US-21 | AC-21 | Deferred under change control | Synthetic comparison and advanced pipeline analytics |
| FR-22 | US-22 | AC-22 | Deferred under change control | Resume versions and notifications |
| FR-23 | US-23 | AC-23 | Deferred under change control | Advanced analytics and taxonomy administration |

## PRD rule lineage

| Accepted PRD rule | Refinement |
|---|---|
| BR-01 | Identity, profile ownership and company scope in TG3-BR-01 through TG3-BR-03 and the permission matrix |
| BR-02 | Publication, applications and stage revisions in TG3-BR-03, TG3-BR-05 and TG3-BR-06 |
| BR-03 | Owner corrections in TG3-BR-02 and TG3-BR-09 |
| BR-04 | Untrusted input in TG3-BR-07 and TG3-BR-09 |
| BR-05 | Evidence, original vocabulary and unknowns in TG3-BR-09 and TG3-BR-11 |
| BR-06 | Deterministic retrieval and fit in TG3-BR-10 and TG3-BR-11 |
| BR-07 | Manual synthetic actions in TG3-BR-06 and TG3-BR-12 |
| BR-08 | Private ingestion, minimal provider content and redacted admin views in TG3-BR-07, TG3-BR-09 and TG3-BR-13 |
| BR-09 | Scoped replay, claims and vector versions in TG3-BR-07, TG3-BR-08 and TG3-BR-10 |
| BR-10 | Paid execution and billing uncertainty in TG3-BR-15 |
| BR-11 | Revocation, purge and backup expiry in TG3-BR-14 |

## Non-functional verification intent

| Requirement | Contract or boundary | Evidence required in a later task |
|---|---|---|
| NFR-01 | Permission matrix, UC-01 and UC-03 | Denied cross-owner writes, foreign-company reads and privileged registration |
| NFR-02 | UC-07 and UC-09 | Corrupt, oversized, compressed and scan-only fixtures plus embedded instructions |
| NFR-03 | UC-05, UC-08 and UC-14 | Duplicate, restart, claim expiry and deletion races with one logical result |
| NFR-04 | UC-08 and UC-10 | Safe processing failure, labeled fallback and dual-path outage |
| NFR-05 | UC-09 through UC-11 | Record model, prompt, schema, taxonomy and scoring versions. Replay deterministic ranking fixtures. |
| NFR-06 | State transitions and SRS | Later module review, migration checks and API contracts at the scheduled tasks |
| NFR-07 | UC-04, UC-07 and UC-10 | Keyboard access, labels and distinct loading, empty, degraded and error states on desktop/mobile |
| NFR-08 | UC-13 and UC-15 | Redacted audit and usage records, concurrent reservations and reconciliation of ambiguous charges |
| NFR-09 | UC-02 and UC-14 | Opt-out, object/vector/cache purge, stale worker and restore checks |
| NFR-10 | UC-10 and UC-11 | Reproducible retrieval workload, labels and cache/provider conditions under Phase 6/7 |

## Critical cross-contract checks

| Decision point | Contracts to read together | Expected outcome |
|---|---|---|
| Close after commit, before retry | FR-03, FR-05, UC-03, UC-05 | Return the existing authorized application on identical replay. Reject a new application. |
| Opt-out while application is active | FR-02, FR-06, FR-16, FR-18, UC-02, UC-06, UC-12, UC-14 | Discovery disappears. Only the scoped workflow fields in the permission matrix survive opt-out. Deletion revokes affected personal projections. |
| Expiry or deletion before publication | FR-08, FR-18, UC-08, UC-14 | Reject an expired claim even before reassignment. If completion wins before deletion, deletion revokes that output. |
| Provider timeout before retry | FR-19, AC-19a, AC-19b, AC-19c, AC-19d, UC-15 | Preserve uncertain exposure in both limits. Duplicate delivery cannot redispatch the same attempt. Reconcile each charge once. |

## Review and handoff

The [permission matrix](PERMISSION-MATRIX.md) defines the actor and resource boundaries. The [transition tables](STATE-TRANSITIONS.md) define the allowed edges for jobs, resume processing and applications. The use cases describe guards, retries and observable outcomes. These are specifications for the later implementation tasks listed against each FR in the SRS.

Owner review covers the proposed manual stages, closed-job behavior, revision-specific moderation, search opt-out versus application access, and recovery outcomes. TG-006 owns wire-level conflicts and replay contracts. TG-007 owns parser limits and retry timing. TG-008 owns session revocation mechanics, controlled synthetic upload enforcement, retention and backup expiry. TG-034/042 own score aggregation and calibration. The state names and observable outcomes are the TG-003 decision. Later tasks select the mechanisms.
