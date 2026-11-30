# TalentGraph AI — Budget Policy

**Decision:** 2026-11-29 | **Version:** 1.0 | Owner-imposed ceiling; implementation controls and allocations proposed.

## Hard project constraint

USD 10 maximum total incremental spending throughout the portfolio project, not per month. Include provider charges, hosting, taxes/fees and other paid resources. Existing ChatGPT/Gemini subscriptions and hardware are assumed sunk resources; no new paid subscription, upgrade, renewal specifically for this project, VPS or domain is authorized. Local electricity/network are existing resources, not measured here. If the owner intends those to count, the available budget must be reduced accordingly.

| Envelope | Proposed maximum |
|---|---:|
| AI development | USD 5 |
| Evaluation | USD 2 |
| Unallocated reserve | USD 3 |
| Total | USD 10 |

These are proposed envelopes, not authorization to spend. Current verified account billing: unavailable; recorded project spend: USD 0 based on available work evidence. Reconcile billing before any paid use.

## Execution gates

- Local Docker Compose, open-source dependencies and existing entitlements first. Check actual license/CI/free-tier quotas before enabling services. No automatic paid upgrades or public paid AI endpoint.
- Use mock provider for CI and default local mode, synthetic fixtures, deterministic matching, scoped content/model/version cache, deduplication, bounded tokens and batch size. Distinguish mock from real evaluation. Generate the large synthetic corpus algorithmically. Consider local embeddings if hardware and quality evaluation justify it; do not change the provider baseline without review.
- Before each paid experiment record explicit owner approval, current pricing, estimated worst-case input/output/embedding charges, retries, taxes/fees and actual billing already incurred. Disable paid calls if prices or remaining allowance cannot be reconciled.
- Reserve cost atomically before each paid request. Available allowance = approved envelope minus settled spend minus outstanding worst-case reservations. Do not release uncertain reservations after timeout until reconciled. No retry without a fresh affordable reservation. Fail closed if unavailable. Never assume provider billing notifications are a hard cap; delayed billing and provider-side uncertainty remain residual risks.
- Track settled cost, outstanding reservations, remaining project allowance, request count, model/version and token usage without secrets or raw resumes. Stop on anomaly. No real charges authorized in this document.

## Impact and release

TG-026 provider gate; TG-029 usage and reservation ledger; TG-037 synthetic generation; TG-041 controlled evaluation; TG-046 scoped dedup/cache; TG-053 reproducible local Docker/Nginx demo, optional verified free tier with TLS and synthetic-only controls. Keep 58 task IDs. A recorded demo, startup instructions and evidence are sufficient when free public hosting is unsuitable. No public deployment of real hiring use.

## Acceptance

The Product Owner accepted the TG-001 v0.3.0 amendment and TG-002 v0.2.0 SRS on 2026-11-29. FR-19 and AC-19a–d cover budget control. The proposed envelopes still require separate spending approval. Actual tests and implementation are deferred to their scheduled tasks. No spending, provider call, software test, or deployment occurred in this amendment.
