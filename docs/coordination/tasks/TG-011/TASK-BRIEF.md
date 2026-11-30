# TASK-BRIEF — TG-011: Repository Initialization, Git Workflow & Updated AGENTS.md

## 1. Task ID
`TG-011` — Repository & `AGENTS.md` (Phase 2, Milestone `M2.1 Repository & Environment`)

## 2. Brief Version
`v1.1.0` (2026-11-30 — Reconciled with observed Codex `workspace-write` sandbox behavior where `.git` is read-only)

> **Observed Sandbox Boundary & Honest Division of Local Git Execution (`v1.1.0`):**
> - Codex's `workspace-write` sandbox intentionally mounts `.git/` read-only (never bypassed).
> - Under Product Owner **Bùi Võ Duy Vũ**'s **`Full Autonomous Development — Final Acceptance Only`** authorization (covering both Antigravity and Codex, including local Git commits from `TG-011`), **Codex** authors and verifies all tracked repository files, reports, and documentation, while **Antigravity (Release Manager)** executes sanctioned **local-only** `.git` commands (`git init`, `--local` config, `git add`, `git commit`, local feature branch management — ZERO remotes, ZERO pushes, ZERO destructive commands).
> - **Two-Step Commit Flow for `TG-011`:** (1) Antigravity initializes `.git` on `main`, configures repo-local `TalentGraph AI Local <demo@example.invalid>` and `core.autocrlf false`, and records Commit 1 (`chore(TG-011): initialize local repository foundation and Phase 1 baseline`); (2) Codex inspects the live local repository via read-only `.git` access, updates `TG-011/IMPLEMENTATION-REPORT.md` (with real Commit 1 SHA), `AGENTS.md`, and tracking docs to `READY_FOR_REVIEW`; (3) Antigravity commits those tracking/report updates as Commit 2 (`docs(TG-011): record TG-011 verification report and handoff`), independently executes `python docs/coordination/tasks/TG-011/verify.py` (expecting full `exit 0` including clean working tree), and issues `TG-011/REVIEW-REPORT.md`.

> **Phase 1 Gate Closure & Standing Authorization (`Full Autonomous Development — Final Acceptance Only`):**
> 1. **Close `TG-010 v0.1.0` (`10/58`, Phase 1 `10/10` COMPLETE):** Antigravity issued **`REVIEW_PASS`** in `docs/coordination/tasks/TG-010/REVIEW-REPORT.md` for `docs/design/UI-UX-SPEC.md` (`v0.1.0`, SHA-256 `88ef20bfb50185947c9422ed005386b9dd686b2c579849da520ddacda1f54813`), paired with Product Owner **Bùi Võ Duy Vũ**'s explicit `2026-11-30 08:41 AM` approval of `v0.2.0` Premium Redesign (`V2Qeu649wv6g7A5oOWXCvH`). Codex must first verify that exact SHA-256 and close `TG-010` as delegated **`ACCEPTED`** (**`10/58`**, **Phase 1 `10/10`**) across `ACCEPTANCE-LOG.md`, `TASK-BOARD.md`, `PROJECT-CONTEXT.md`, `CHANGE-LOG.md`, and `PRODUCT-ROADMAP.md` (summary line only).
> 2. **Execute `TG-011` (Phase 2 Start):** Under `AGENTS.md` / `DECISION-LOG.md` (`Full Autonomous Development — Final Acceptance Only`), Product Owner explicitly authorized local Git initialization and local commits from the scheduled Git milestone (`TG-011`). **EXCEPTION GUARD:** Strictly **LOCAL** Git only — **ZERO external remotes, ZERO `git push`, ZERO public repository publishing, ZERO destructive Git commands**.

## 3. Objective
Initialize a clean, secret-safe, reproducible **local** Git repository at `F:\talentgraph-ai` with `.gitignore`, `.gitattributes`, placeholder-only `.env.example`, initial `README.md`, `CONTRIBUTING.md` (branching, commits, review & security hygiene), updated Phase 2+ `AGENTS.md`, and an auditable initial local commit capturing the complete Phase 1 baseline (`TG-001`–`TG-010`) — ready for `TG-012` (Spring Boot) and `TG-013` (React).

## 4. Business Context
Phase 1 (`10/10` design & governance tasks) is complete. Before generating backend (`TG-012`) and frontend (`TG-013`) codebases, `TG-011` establishes deterministic line endings, strict secret exclusion (`.env` never tracked, `.env.example` placeholder-only), non-personal repo-local Git identity (preventing global personal email leakage into commit history), clear branch/commit discipline, and Phase 2+ agent operational rules in `AGENTS.md`.

## 5. Prerequisites
- All Phase 1 tasks (`TG-001`–`TG-010`) accepted (with `TG-010 v0.1.0` closing to `10/58` as Step 1 of this run).
- Local Git installed and verified on host (`git version 2.47.1.windows.2`).
- Existing immutable baseline artifacts preserved intact: `TalentGraph-AI-TG-001-v0.2/` and `TalentGraph-AI-Baseline-TG001-v0.3-TG002-v0.2.zip`.

## 6. Scope
1. **`.gitignore`:**
   - Exclude secrets & local configs: `.env`, `.env.*`, `!.env.example`, `*.pem`, `*.key`, `*.p12`, `*.jks`, `.local-data/`.
   - Exclude Java/Maven build artifacts: `target/`, `*.jar`, `*.war`, `*.ear`, `hs_err_pid*`.
   - Exclude Node/React/Vite/Playwright artifacts: `node_modules/`, `dist/`, `.vite/`, `coverage/`, `playwright-report/`, `test-results/`, `*.tsbuildinfo`.
   - Exclude OS/IDE/log/temp clutter: `.DS_Store`, `Thumbs.db`, `.idea/`, `*.iml`, `.vscode/`, `.settings/`, `.classpath`, `.project`, `*.log`, `logs/`, `tmp/`.
   - Explicitly preserve `TalentGraph-AI-Baseline-TG001-v0.3-TG002-v0.2.zip` and `TalentGraph-AI-TG-001-v0.2/` so verified historical hashes remain intact.
2. **`.gitattributes`:**
   - Enforce deterministic cross-platform line endings (`* text=auto eol=lf`, Windows scripts `*.cmd`/`*.bat`/`*.ps1` `eol=crlf`, binaries `*.zip`/`*.png`/`*.jpg`/`*.pdf`/`*.docx` `binary`).
3. **`.env.example` (Placeholder-Only Contract Aligned with `TG-004`–`TG-009`):**
   - Include clearly commented placeholder variables only (zero real keys/passwords/emails):
     - App & ports: `APP_ENV=local`, `SPRING_PROFILES_ACTIVE=local`, `SERVER_PORT=8080`, `FRONTEND_PORT=5173`, `CORS_ALLOWED_ORIGIN=http://localhost:5173`
     - PostgreSQL (`TG-005`/`TG-014`): `POSTGRES_HOST=localhost`, `POSTGRES_PORT=5432`, `POSTGRES_DB=talentgraph_local`, `POSTGRES_USER=talentgraph_app`, `POSTGRES_PASSWORD=CHANGE_ME_LOCAL_POSTGRES_PASSWORD`, `POSTGRES_ADMIN_USER=talentgraph_migrator`, `POSTGRES_ADMIN_PASSWORD=CHANGE_ME_LOCAL_MIGRATOR_PASSWORD`
     - Auth & Crypto (`TG-008`): `AUTH_JWT_KEY_ID=local-ed25519-v1`, `AUTH_JWT_PRIVATE_KEY_PATH=./.local-data/keys/ed25519-private.pem`, `AUTH_JWT_PUBLIC_KEY_PATH=./.local-data/keys/ed25519-public.pem`, `AUTH_COOKIE_SECURE=false` (comment: MUST be `true` in HTTPS staging/demo), `AUTH_COOKIE_SAME_SITE=Strict`
     - Private Storage & Revocation Journal (`TG-008`): `STORAGE_PROVIDER=local`, `STORAGE_LOCAL_ROOT=./.local-data/storage`, `REVOCATION_JOURNAL_PATH=./.local-data/journal/revocations.log`, `REVOCATION_JOURNAL_CHECKPOINT_PATH=./.local-data/journal/checkpoint.json`, `REVOCATION_JOURNAL_HMAC_KEY=CHANGE_ME_LOCAL_JOURNAL_HMAC_KEY`
     - Synthetic Admission & Budget HMAC (`TG-007`/`TG-008`): `SYNTHETIC_MANIFEST_HMAC_KEY=CHANGE_ME_LOCAL_MANIFEST_HMAC_KEY`, `AI_OPERATION_KEY_HMAC_KEY=CHANGE_ME_LOCAL_OPKEY_HMAC_KEY`
     - AI Pipeline & Hard Budget Gate (`TG-007`/`TG-008` — Mock Default, Paid Off): `AI_PROVIDER_MODE=mock`, `AI_PAID_DISPATCH_ENABLED=false`, `AI_LIFETIME_CAP_USD=10.000000`, `AI_EXTRACTION_MODEL=gpt-4o-mini`, `AI_EMBEDDING_MODEL=text-embedding-3-small`, `AI_EMBEDDING_DIMENSIONS=1536`, `OPENAI_API_KEY=` (empty placeholder; comment: NEVER populate or enable paid dispatch without explicit PO written approval)
     - Observability: `LOG_LEVEL=INFO`
4. **`README.md` (Initial Phase 2 Engineering Entrypoint — Final Showcase README Reserved for `TG-056`):**
   - Concise English repository overview: what TalentGraph AI is (synthetic-data recruitment & explainable AI search portfolio), current status (`Phase 1 complete 10/10; Phase 2 foundation in progress`), planned directory structure (`docs/`, `backend/` `TG-012`, `frontend/` `TG-013`, `infra/` `TG-015`), clickable links to accepted Phase 1 specs (`PRD`, `SRS`, `SYSTEM-ARCHITECTURE`, `DATABASE-DESIGN`, `API-CONTRACT`, `AI-PIPELINE-DESIGN`, `SECURITY-PRIVACY-DESIGN`, `ADRS`, `UI-UX-SPEC`), strict synthetic-data-only & `USD 10.000000` budget rules, and verified local prerequisites (`Java 21`, `Maven`, `Node.js`, `Git`; explicitly noting `backend/`, `frontend/`, and Docker Compose are not yet implemented at `TG-011`).
5. **`CONTRIBUTING.md`:**
   - Safe Git workflow rules: local `main` branch + `feature/TG-NNN-<slug>` task branches, Conventional Commits (`feat(TG-NNN):`, `fix(TG-NNN):`, `docs(TG-NNN):`, `chore(TG-NNN):`), prohibited destructive Git commands (`reset --hard`, `clean -fd`, force push, branch deletion without approval), prohibited remote/public pushes without explicit PO approval, mandatory pre-commit secret/email check, and independent Antigravity review + test gates.
6. **Updated `AGENTS.md`:**
   - Preserve all existing Product Owner governance, `Full Autonomous Development — Final Acceptance Only` policy, `TG-010 v0.2.0` design approval, `USD 10` cap, synthetic-only policy, exception gates, and file ownership rules verbatim.
   - Update delivery/toolchain guidance cleanly for Phase 2+: reflect Phase 1 completion (`10/10`), local Git rules (repo-local identity `demo@example.invalid`, no remote/push, no destructive commands), explicit Windows toolchain notes (`JAVA_HOME` Java 21 for Maven `mvn.cmd`, `npm.cmd`, mock-AI-first testing, `.env.example` placeholder hygiene).
7. **Local Git Repository Initialization & Clean Initial Commit:**
   - Run `git init -b main` in `F:\talentgraph-ai`.
   - Set **repo-local** identity ONLY (NEVER touch global Git config!):
     - `git config --local user.name "TalentGraph AI Local"`
     - `git config --local user.email "demo@example.invalid"`
     - `git config --local core.autocrlf false`
   - Verify `git remote -v` returns empty output (zero remotes).
   - Stage all tracked repository files (confirming `.env` is ignored via `git check-ignore -v .env`) and create clean initial commit on `main` (e.g. `chore(TG-011): initialize local repository foundation and Phase 1 baseline`), followed by recording the commit hash in `IMPLEMENTATION-REPORT.md` (note: updating `IMPLEMENTATION-REPORT.md` / tracking docs after initial commit can be either a second clean commit `docs(TG-011): record TG-011 verification report and handoff` so `git status` is clean at `READY_FOR_REVIEW`, without fabricating any commit hash before it exists!).

## 7. Out of Scope
- Adding any Git remote, pushing to GitHub/GitLab, or creating any public repository (strict Exception Gate!).
- Scaffolding Spring Boot (`TG-012`), React (`TG-013`), Flyway migrations (`TG-014`), Docker Compose (`TG-015`), or GitHub Actions CI (`TG-017`).
- Modifying accepted `TG-001`–`TG-010` baseline specifications or historical archive files.
- Installing any system-level software or spending > `USD 0`.

## 8. Technical Requirements
1. **Zero Personal Email Leakage in Git History:** Every commit author and committer email in `git log --all --format="%an <%ae> | %cn <%ce>"` MUST be `demo@example.invalid` (NEVER global personal email!).
2. **Zero Secrets & Valid `.env.example`:** Every secret variable in `.env.example` uses obvious placeholder values (`CHANGE_ME_...` or empty string); `AI_PROVIDER_MODE=mock` and `AI_PAID_DISPATCH_ENABLED=false` by default; `.env` is verified ignored by `git check-ignore`.
3. **Immutable Phase 1 Baselines:** All 6 Phase 1 technical digests (`TG-005`–`TG-010`) plus historical `TG-001 v0.2.0` and baseline ZIP SHA-256 hashes remain byte-for-byte unchanged!
4. **Honest Reporting:** Do not claim backend/frontend builds or CI exist yet; clearly mark runtime builds/tests as `NOT_VERIFIED` until `TG-012`/`TG-013`/`TG-017`.

## 9. Implementation Strategy
1. Verify `TG-010 v0.1.0` SHA-256 (`88ef20bfb50185947c9422ed005386b9dd686b2c579849da520ddacda1f54813`) against `docs/coordination/tasks/TG-010/REVIEW-REPORT.md` (`REVIEW_PASS`) and close `TG-010` as delegated `ACCEPTED` (`10/58`, Phase 1 `10/10`) across `ACCEPTANCE-LOG.md`, `TASK-BOARD.md`, `PROJECT-CONTEXT.md`, `CHANGE-LOG.md`, and `PRODUCT-ROADMAP.md` (summary line only).
2. Author `.gitignore`, `.gitattributes`, `.env.example`, `README.md`, `CONTRIBUTING.md`, and updated `AGENTS.md`.
3. Initialize local Git repo (`git init -b main`), set `--local` user.name/user.email (`demo@example.invalid`) and `core.autocrlf false`, verify zero remotes, commit foundation cleanly on `main`.
4. Run reproducible verification script checking:
   - All 6 Phase 1 technical SHA-256 digests (`TG-005`–`TG-010`) + baseline ZIP unchanged,
   - All local Markdown links and anchors across the repository,
   - `.git` exists, `main` branch active, `git remote -v` empty, repo-local `user.email == demo@example.invalid`, every commit author/committer email in `git log --all` == `demo@example.invalid`, `git check-ignore .env` succeeds, `.env.example` contains `AI_PROVIDER_MODE=mock`, `AI_PAID_DISPATCH_ENABLED=false`, `AI_LIFETIME_CAP_USD=10.000000`, and empty `OPENAI_API_KEY=`,
   - Distinct accepted task count in `ACCEPTANCE-LOG.md` equals `10/58` (`TG-001`–`TG-010`; `TG-011` `IN_REVIEW`),
   - Credential/secret/personal-email scan across workspace AND `git log --all` returns zero unexpected matches.
5. Write `docs/coordination/tasks/TG-011/IMPLEMENTATION-REPORT.md` (recording exact commit SHA(s), exact verification script & stdout, SHA-256 of `.gitignore`/`.gitattributes`/`.env.example`/`README.md`/`CONTRIBUTING.md`/`AGENTS.md`, and `NOT_VERIFIED` boundaries), synchronize tracking & knowledge docs (`WORKFLOW-STATUS.md` `READY_FOR_REVIEW`, `TASK-BOARD.md`, `ACCEPTANCE-LOG.md`, `CHANGE-LOG.md`, `PROJECT-CONTEXT.md`, `BUDGET-TRACKER.md`, `KNOWLEDGE-BASE.md`, `INTERVIEW-HANDBOOK.md` with >= 4 Vietnamese Git/repo hygiene & secret-management Q&As), create the final clean commit for the `TG-011` docs/report so `git status` is clean, and stop at `READY_FOR_REVIEW`.

## 10. Expected Deliverables
1. Closure of `TG-010 v0.1.0` to delegated `ACCEPTED` (`10/58`, Phase 1 `10/10` complete).
2. `.gitignore`, `.gitattributes`, `.env.example`, `README.md`, `CONTRIBUTING.md`, updated `AGENTS.md`.
3. Initialized local Git repository (`.git`, branch `main`, zero remotes, repo-local `demo@example.invalid`, clean `git status`, verifiable local commits).
4. `docs/coordination/tasks/TG-011/IMPLEMENTATION-REPORT.md` + synchronized tracking & knowledge docs.

## 11. File Ownership
- **Antigravity (Technical Lead / Reviewer / Release Manager):** Owns writing `docs/coordination/tasks/TG-011/TASK-BRIEF.md`, `docs/coordination/tasks/TG-011/REVIEW-REPORT.md`, and executing sanctioned **local-only** `.git` commands (`git init`, `--local` config, `git add`, `git commit`) in `F:\talentgraph-ai` because Codex's `workspace-write` sandbox mounts `.git` read-only.
- **Codex (Implementation Engineer):** Owns writing `.gitignore`, `.gitattributes`, `.env.example`, `README.md`, `CONTRIBUTING.md`, `AGENTS.md`, `docs/coordination/tasks/TG-011/verify.py`, `docs/coordination/tasks/TG-011/IMPLEMENTATION-REPORT.md`, and synchronized tracking/knowledge files.
- **Prohibited Changes:** Must NOT modify accepted `TG-001`–`TG-010` specifications (`PRD.md`, `MVP-SCOPE.md`, `BUDGET-POLICY.md`, `docs/requirements/*`, `SYSTEM-ARCHITECTURE.md`, `DATABASE-DESIGN.md`, `API-CONTRACT.md`, `AI-PIPELINE-DESIGN.md`, `SECURITY-PRIVACY-DESIGN.md`, `ADRS.md`, `UI-UX-SPEC.md`), historical baseline archive files, or prior `TASK-BRIEF.md`/`REVIEW-REPORT.md` files. Must NOT add any Git remote or execute `git push`.

## 12. Acceptance Criteria
1. **Phase 1 Clean Closure:** `TG-010 v0.1.0` closed accurately at `10/58` (`Phase 1 10/10`) matching verified SHA-256 `88ef20bfb50185947c9422ed005386b9dd686b2c579849da520ddacda1f54813`.
2. **Safe Local Git Foundation:** `.git` initialized on `main`, zero remotes, zero pushes, repo-local `user.email` = `demo@example.invalid` across all commits, clean `git status` at handoff.
3. **Secret & Config Hygiene:** `.gitignore` blocks `.env`/keys/build artifacts (`git check-ignore .env` passes); `.gitattributes` enforces LF/CRLF rules; `.env.example` contains placeholder values only with `AI_PROVIDER_MODE=mock`, `AI_PAID_DISPATCH_ENABLED=false`, `AI_LIFETIME_CAP_USD=10.000000`, and empty `OPENAI_API_KEY=`.
4. **Clear Repo Docs & Updated `AGENTS.md`:** `README.md`, `CONTRIBUTING.md`, and `AGENTS.md` are accurate, link cleanly to Phase 1 specs, preserve all PO governance/exception gates, and make zero false runtime claims.
5. **Immutable Baselines & Zero Spend:** All 6 Phase 1 technical digests + historical baseline hashes unchanged, zero credential/personal-email leaks in workspace or Git log, `USD 0` spend.

## 13. Testing Requirements
- **Automated Verification (Required now):** Reproducible script verifying all 6 Phase 1 SHA-256 digests, local Markdown links, Git repository state (`branch`, `remote -v`, `status`, commit author/committer emails, `git check-ignore .env`), `.env.example` safety defaults, `10/58` acceptance count, and workspace + Git log credential scan.
- **Deferred Runtime Checks (`NOT_VERIFIED`):** Maven build (`TG-012`), Vite/React build (`TG-013`), Flyway/PostgreSQL (`TG-014`), Docker Compose (`TG-015`), GitHub Actions CI (`TG-017`).

## 14. Security Considerations
- Never touch global Git config; enforce repo-local `demo@example.invalid` so real personal emails never enter Git objects.
- Never create or commit a real `.env`, private key, or API key.
- Never configure a remote or run `git push`.

## 15. Budget Constraints
- **Hard Total Project Cap:** `USD 10.00` lifetime across all 58 tasks.
- **Approved & Actual Spend for `TG-011`:** `USD 0.00`.

## 16. Risks and Trade-offs
1. **Including Phase 1 historical archives in Git:** Keeping `TalentGraph-AI-TG-001-v0.2/` and `TalentGraph-AI-Baseline-TG001-v0.3-TG002-v0.2.zip` preserved inside the repo (~30 KB total) keeps `ACCEPTANCE-LOG.md` hash checks reproducible without repository bloat.
2. **Updating `IMPLEMENTATION-REPORT.md` with commit hashes:** Creating Commit 1 for the repository foundation + Phase 1 baseline and Commit 2 for `TG-011` report/tracking sync keeps `git status` clean while letting the report cite Commit 1's real, observed hash honestly (never predicting Commit 2's own hash inside itself).

## 17. Knowledge Transfer Requirements
In `docs/coordination/tasks/TG-011/IMPLEMENTATION-REPORT.md` and `docs/INTERVIEW-HANDBOOK.md` (Vietnamese with English technical terms), explain:
1. Why `.gitattributes` + `.gitignore` + `.env.example` matter before writing a single line of Spring Boot or React code (CRLF drift, secret leak prevention, fail-closed defaults).
2. Why repo-local Git identity isolation and prohibiting `git push --force` / `reset --hard` protect auditability and privacy.
3. At least 4 concrete Vietnamese Git/repository-hygiene interview Q&As with English technical terms.

## 18. Definition of Done
`TG-011` transitions to delegated **`ACCEPTED`** (`11/58`, Phase 2 `1/7`) ONLY when:
1. `TG-010 v0.1.0` is closed as delegated `ACCEPTED` (`10/58`, Phase 1 `10/10`).
2. Local Git repository, `.gitignore`, `.gitattributes`, `.env.example`, `README.md`, `CONTRIBUTING.md`, updated `AGENTS.md`, `TG-011/IMPLEMENTATION-REPORT.md`, and synchronized tracking/knowledge docs are delivered with clean `git status`.
3. Antigravity independently verifies Git state, hashes, secret scan, and files, and records **`REVIEW_PASS`** in `docs/coordination/tasks/TG-011/REVIEW-REPORT.md`.

## 19. Authorization (`Full Autonomous Development — Final Acceptance Only`)
Authorized under Product Owner **Bùi Võ Duy Vũ**'s **`Full Autonomous Development — Final Acceptance Only`** authorization (`2026-11-30 08:41 AM`), which explicitly includes local Git commits from the scheduled Git milestone (`TG-011`) at `USD 0` incremental cost, while strictly preserving the exception gate prohibiting external remotes, pushes, merges to protected public repos, or publication.
