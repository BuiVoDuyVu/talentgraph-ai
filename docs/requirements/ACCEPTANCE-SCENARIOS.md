# TalentGraph AI — Acceptance Scenarios & Traceability

**TG-002 | v0.2.0 | ACCEPTED | 2026-11-29**

These are specification scenarios, not executed tests. Each row is a compact Given / When / Then specification. All fixture records are fictional. Test layers are proposed. Actual test IDs and results will be linked during implementation.

| Scenario | Given | When | Then | Layer |
|---|---|---|---|---|
| AC-01a / FR-01 / US-01 | valid candidate credentials | sign in | candidate session granted | Integration |
| AC-01b | anonymous, expired or candidate session | access protected/admin route or self-assign admin | denied; no privilege change | Integration |
| AC-02a / FR-02 / US-02 | candidate owns profile | update own fields | persisted and visible to owner | Integration |
| AC-02b | private or opted-out profile | other user reads/searches it | no private data or retrieval hit | Integration |
| AC-03a / FR-03 / US-03 | authorized recruiter, valid job and moderation state | publish job | published listing visible | Integration |
| AC-03b | unauthorized recruiter or invalid transition | edit or publish foreign job | denied; record unchanged | Integration |
| AC-04a / FR-04 / US-04 | published job | browse and save twice | one saved relationship; detail visible | E2E |
| AC-04b | draft/closed job or no results | search or apply | ineligible job not discoverable for new applications; empty state distinct from errors | E2E |
| AC-05a / FR-05 / US-05 | candidate, open published job | apply | one application; own status visible | E2E |
| AC-05b | duplicate concurrent request or closed job | submit | at most one application; invalid request safe error | Integration |
| AC-06a / FR-06 / US-06 | scoped application and allowed transition | recruiter manually changes stage | stage and audit recorded | Integration |
| AC-06b | foreign application or conflicting/invalid transition | update | no unauthorized overwrite or automatic decision | Integration |
| AC-07a / FR-07 / US-07 | valid synthetic text PDF or DOCX | upload | private object and processing reference; no synchronous provider wait | E2E |
| AC-07b | empty, corrupted, oversized, unsupported or scan-only fixture | upload/process | safe validation/processing error and no extraction from unsupported content | Integration |
| AC-08a / FR-08 / US-08 | durable pending job | worker processes | status transitions and one logical result | Integration |
| AC-08b | interruption, duplicate claim or transient timeout | restart/retry | bounded attempts; no duplicate logical output | Integration |
| AC-08c | deletion/cancellation during processing | stale worker completes | no resurrected record; cancelled output discarded | Integration |
| AC-09a / FR-09 / US-09 | synthetic CV with explicit skills and absent education | extract | evidence-backed skills; education unknown | Unit/Integration |
| AC-09b | malformed model response or CV containing instructions | validate/process | invalid response rejected; instructions ignored; no invented facts or tool action | Integration |
| AC-10a / FR-10 / US-10 | known alias and distinct related terms | normalize | alias maps; distinct terms remain distinct; original retained | Unit |
| AC-10b | unknown ambiguous skill | normalize | unresolved/unknown; no fabricated mapping | Unit |
| AC-11a / FR-11 / US-11 | same authorized content/model version | request embedding twice | compatible vector reused where valid | Integration |
| AC-11b | changed content, deleted data or incompatible version | retrieve | old vector invalidated/excluded; failure visible | Integration |
| AC-12a / FR-12 / US-12 | fixed corpus and common filters | keyword/semantic search | same eligible universe and stable pagination | Integration |
| AC-12b | private or noneligible fictional profile | natural language search/direct lookup | excluded; no data leak | Integration |
| AC-13a / FR-13 / US-13 | fixed ranked lists | fuse | expected RRF order with documented tie-break | Unit |
| AC-13b | empty lists or duplicates | fuse | deterministic result, no duplicated item | Unit |
| AC-14a / FR-14 / US-14 | job/profile with evidence and unknowns | view match | component explanations, unknown label, no hiring probability | E2E |
| AC-14b | missing evidence or incompatible scoring input | calculate | explicit unknown/unavailable behavior; no arbitrary zero substitution | Unit |
| AC-15a / FR-15 / US-15 | job requires documented and undemonstrated skills | view gaps | supported/confirmed missing/unknown distinguished | E2E |
| AC-15b | insufficient information | request guidance | no unsupported diagnosis or invented credential | Unit |
| AC-16a / FR-16 / US-16 | eligible fictional profiles and authorized recruiter | search and manually shortlist | one scoped shortlist entry with allowed evidence | E2E |
| AC-16b | opted-out/real/private record or automated action request | search/shortlist | excluded or denied; no automatic hiring action | Integration |
| AC-17a / FR-17 / US-17 | authorized admin | moderate job or inspect usage | scoped action and redacted audit | Integration |
| AC-17b | nonadmin or raw private CV request | call admin action | denied; no sensitive content | Integration |
| AC-18a / FR-18 / US-18 | profile, object, vector and cache | accepted deletion | access/search revoked; cleanup tracked and verified | Integration |
| AC-18b | partial cleanup failure | retry | idempotent cleanup; no premature physical-erasure claim | Integration |
| AC-19a / FR-19 / US-19 | AI disabled, quota exhausted or unknown remaining allowance | attempt provider call | zero paid request; safe status | Integration |
| AC-19b | enabled synthetic experiment | call mock/provider with approval | model/usage/cost estimate logged without CV/secrets; reservation reconciled | Integration |
| AC-19c | two concurrent paid requests each fit individually but not together | reserve worst-case cost | at most affordable reservations succeed; rejected request never reaches provider | Integration |
| AC-19d | provider timeout or unknown final billed usage | retry or settle | uncertain cost stays reserved until reconciled; no unapproved retry | Integration |
| AC-20a / FR-20 / US-20 | semantic provider unavailable | search | authorized keyword fallback visibly labeled | E2E |
| AC-20b | both retrieval paths unavailable | search | retriable error, not fake empty success | E2E |
| AC-21 / FR-21 / US-21 | optional approved scope and eligible fictional profiles | compare | allowed evidence shown; no automated decision | Deferred |
| AC-22 / FR-22 / US-22 | optional approved scope and resume versions | view/delete versions | scoped access and deletion propagation | Deferred |
| AC-23 / FR-23 / US-23 | optional approved scope and authorized admin | change taxonomy/view analytics | versioned audited change and traceable summaries | Deferred |

Subsequent rows with abbreviated AC IDs inherit the corresponding FR/US numeric suffix. NFR verification is mapped in SRS section 3; technical targets in section 5. These scenarios do not decide all lifecycle details, security limits or API status codes; those remain TG-003/006/008 decisions.

## Traceability checklist

FR-01–23 ↔ US-01–23 ↔ AC-01–23 groups. NFR-01–10 ↔ SRS section 3 verification intent. MVP release gate ↔ TG-036; advanced evaluation ↔ TG-037–043; hardening ↔ TG-044–051. Every accepted implementation task must identify affected IDs, actual test commands/results and unresolved defects. No test is recorded as passed at TG-002.
