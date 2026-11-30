# TalentGraph AI — User Stories

**TG-002 | v0.2.0 | ACCEPTED | 2026-11-29**

One story per baseline functional requirement. M = MVP, A = optional advanced. Acceptance scenarios are in ACCEPTANCE-SCENARIOS.md. All personas and data used in recruiter demo are fictional.

| Story | FR | Priority | As a… I want… so that… |
|---|---|---|---|
| US-01 | FR-01 | M | As a user, I want secure sign-in and the correct role so that I access only my workspace. |
| US-02 | FR-02 | M | As a candidate, I want to edit my professional profile and control demo visibility so that I control my information. |
| US-03 | FR-03 | M | As an authorized recruiter, I want to manage company and job listings so that candidates can discover valid fictional opportunities. |
| US-04 | FR-04 | M | As a candidate, I want to browse, inspect and save published jobs so that I can revisit suitable opportunities. |
| US-05 | FR-05 | M | As a candidate, I want to apply once and track status so that I know my application progress. |
| US-06 | FR-06 | M | As a demo recruiter, I want to review applications and record manual stage changes so that simulated workflow is traceable. |
| US-07 | FR-07 | M | As a candidate, I want to upload a supported synthetic CV and see status so that I need not enter every detail manually. |
| US-08 | FR-08 | M | As a candidate, I want durable processing and safe retry so that a temporary failure does not silently lose my work. |
| US-09 | FR-09 | M | As a candidate, I want evidence-backed extracted qualifications and unknowns so that I can review suggestions. |
| US-10 | FR-10 | M | As a candidate, I want skill aliases normalized without losing original terms so that search is consistent. |
| US-11 | FR-11 | M | As a search maintainer, I want versioned embeddings so that retrieval uses compatible, current representations. |
| US-12 | FR-12 | M | As a candidate or demo recruiter, I want keyword and semantic search with filters so that I discover relevant eligible records. |
| US-13 | FR-13 | M | As a search maintainer, I want deterministic fusion so that combined ranking is reproducible and evaluable. |
| US-14 | FR-14 | M | As a candidate, I want explainable job-fit components so that I understand evidence and limitations. |
| US-15 | FR-15 | M | As a candidate, I want skill-gap guidance so that I can choose what to learn or document next. |
| US-16 | FR-16 | M | As a demo recruiter, I want to inspect and manually shortlist fictional eligible profiles so that I can explore search results without automated decisions. |
| US-17 | FR-17 | M | As an admin, I want scoped moderation and processing/usage summaries so that I can maintain demo integrity. |
| US-18 | FR-18 | M | As a candidate, I want to delete my profile and resume data so that it is no longer accessible or searchable. |
| US-19 | FR-19 | M | As an operator, I want AI gates, budget reservations and usage limits so that paid calls stay within the approved allocation and are observable. |
| US-20 | FR-20 | M | As a search user, I want transparent keyword fallback so that I can continue when semantic retrieval is unavailable. |
| US-21 | FR-21 | A | As a demo recruiter, I want evidence-based comparison and analytics so that I can inspect fictional profiles. |
| US-22 | FR-22 | A | As a candidate, I want version history and notifications so that I can track document changes. |
| US-23 | FR-23 | A | As an admin, I want version analytics and controlled taxonomy changes so that I can monitor and improve the demo. |

## Journey-level stories

Candidate: authenticate → profile → synthetic CV → processing status → evidence review → discover jobs → explanation/skill gap → save/apply → track → privacy/delete. Recruiter: authorized company → job publication/moderation → search eligible fictional profiles → manual shortlist → review applications → manual stage transitions. Admin: privileged authentication → scoped moderation → usage/processing visibility → audit. Failure paths are part of each story, not separate features to postpone.
