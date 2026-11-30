# TG-013 · React frontend setup

v0.2.0 · READY_FOR_REVIEW · 2026-11-30 · Brief v1.0.0 · Codex implementation · USD 0.

## Authority and baseline

Antigravity’s TG-012 Round 1 REVIEW_PASS records 18/18 Maven tests, five successful HTTP probes against the packaged JAR, scheduler regressions and static checks. Both task branch refs pointed to ffbb5a216b9105363934bd05cd95b7ce730372c6, with feature/TG-013-react-setup checked out. The previous workflow handoff still described TG-012 in review. Codex reconciled it against the dated verdict, recorded delegated acceptance and opened TG-013. Progress is 12/58, Phase 2 2/7. TG-010 v0.2.0 is the visual baseline and TG-006 defines the wire contract.

## Implementation and trade-offs

- `frontend/src/styles` and the Tailwind theme bind all 35 semantic values. The three local font stacks support offline rendering. CSS sets distinct keyboard focus colors on navy and light surfaces and respects reduced motion.
- `components/ui` owns native controls, status and provenance labels, feedback, card geometry and collapsed technical metadata. Labels accompany icons. The native disabled state suppresses repeat submission while loading.
- `layout` and `routes` own navigation and the seven route outcomes. A 256px sidebar becomes a native modal drawer below 768px. Role labels describe the selected area. Real accounts, CRUD and job records belong to later milestones.
- `lib/api` centralizes same-origin credentials and optional request headers. Vite forwards local /api requests to port 8080. Contract errors carry their correlation ID and retry delay. Failed transport and unexpected response formats receive safe messages. A successful degraded retrieval stays on the success path. No automatic write retries are scheduled.
- The health widget checks on mount and user retry. Effect cleanup cancels obsolete requests. The shared client and cursor page type support later screens without duplicating transport logic. Throughput and bundle measurements remain pending.

## Verification and handoff

Run the static verifier from the workspace root with `python -I -B docs/coordination/tasks/TG-013/verify.py`. Vitest cases cover token fidelity, route landmarks, drawer cancellation and focus, status semantics, loading controls, disclosure, headers, structured and transport failures, degraded success and health recovery.

Round 1 on v0.1.0 ended in CHANGES_REQUESTED. Antigravity installed 247 packages, generated the lockfile and passed the strict TypeScript and Vite production build. Vitest passed 20/28 tests. All eight failures traced to TG13-F-001.

For v0.2.0, both test files read the source stylesheets as UTF-8 from the frontend package root using Node’s readFileSync and resolve. This bypasses the Vitest 3.2.4 CSS stub and preserves the original token and sidebar assertions. The existing tsconfig includes Node types. Codex ran the installed TypeScript compiler directly from frontend/ with `node node_modules/typescript/bin/tsc --noEmit` and observed exit 0. The verifier originally expected only the three initial TG-013 events. Its ledger check now requires the exact five versioned events through this submission. The workspace Python verifier exited 0.

TG13-F-001 is addressed in source and awaits independent confirmation. Antigravity owns the Round 2 production build, Vitest run (target 28/28) and desktop/mobile browser checks below.

Start the TG-012 backend on port 8080 and run `npm.cmd run dev` in frontend/. Visit http://localhost:5173/ without an account. At 1440×960 inspect sidebar, skip link, focus and route headings. At 390×844 open the drawer by keyboard, cycle focus, press Escape and verify focus return. Navigate through each area, /jobs/fixture and a missing route. Stop the backend, reload, restart it and retry health. Capture desktop/mobile screenshots and console output. Does focus remain visible on each surface? Are the mobile labels and synthetic-only badge legible without horizontal scrolling? Do failures explain the available recovery?

Live data is limited to service health. Authentication and role enforcement start at TG-016. Full E2E and axe automation are scheduled for TG-049. Antigravity owns independent review and local Git writes. Recorded incremental spending is USD 0.

[Task brief](TASK-BRIEF.md) · [Interview notes](../../../INTERVIEW-HANDBOOK.md)

## v0.1.0 local results

The Python verifier exited 0. It matched 6/6 upstream SHA-256 digests and 4/4 archive digests, resolved 350 local Markdown links and anchors, matched 35/35 token declarations and Tailwind variable references, and found zero credential or personal-email pattern matches. The ledger and board agreed on 12 distinct accepted IDs. UI exclusion checks, TG-012 event order and placeholder/mock environment checks passed.

Read-only Git inspection also showed a change to scripts/automation/Install-Scheduler.ps1 outside this delivery. Its review and staging remain separate from TG-013.
