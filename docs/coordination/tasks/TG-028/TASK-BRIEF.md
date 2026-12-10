# TG-028 — Versioned Skill Normalization, Immutable Taxonomy Assets & Ambiguity Handling

- **Task ID:** `TG-028` (Milestone `M4.2` — AI Extraction & Usage Governance, Phase 4 `6/7`)
- **Brief Version:** `v1.0.0` (`2026-12-10`)
- **Author:** Antigravity (Technical Lead, Solution Architect & Independent Reviewer)
- **Execution Lead:** Codex (Senior Software Engineer — Backend, Frontend Polish, Testing, Official Records & Git) with Antigravity Independent `SEC-STD-001` Adversarial Review
- **Authority:** Standing Product Owner Roadmap Authority (`Full Autonomous Development — Final Acceptance Only`) + `CR-002` (`V2.1.0`, `e8c54f9`) + [SEC-STD-001](../../../security/ENTERPRISE-INFOSEC-CODING-STANDARD.md) + `AGENTS.md`
- **Predecessor:** `CR-002 v0.2.0 ACCEPTED` at `e8c54f905eae3c27eaf191ac92a0847f737c28d2` (`27/58` accepted roadmap tasks; `V1`–`V8` applied; `USD 20.00` ceiling active)
- **Branch:** `feature/TG-028-skill-normalization` (branched from `e8c54f9`)
- **Budget Ceiling:** `USD 0.00` incremental external spend (`AI_PROVIDER_MODE=mock`, `AI_PAID_DISPATCH_ENABLED=false`, `AI_LIFETIME_CAP_USD=20.000000`, zero live external API calls).

---

## 1. Objective

Implement production-grade **Versioned Skill Normalization** (`FR-10`, `AC-10a`, `AC-10b`, `NFR-05`, `TG-003`, `TG-004`, `TG-005`, `TG-006`, `TG-007`, `ADR-009`, `SEC-STD-001`) inside the `Resumes` module, replacing `TG-027`'s hardcoded 6-entry `DemoSkillTaxonomy` map with an immutable, schema-validated local taxonomy asset registry:

1. Load **immutable, checked-in versioned JSON taxonomy assets** from classpath (`backend/src/main/resources/taxonomy/demo-1.json` and `backend/src/main/resources/taxonomy/mvp-1.json`) with fail-closed startup validation.
2. Compile deterministic whole-term normalization indexes (Unicode NFC → casefold → NFC → single ASCII space → trim) preserving meaningful technical punctuation (`C++`, `C#`, `Node.js`, `Next.js`, `CI/CD`, `.NET`).
3. Classify every extracted `SKILL` strictly as **`MAPPED`** (1 distinct target UUID), **`AMBIGUOUS`** (≥ 2 distinct target UUIDs, `canonicalSkillId = null`), or **`UNMAPPED`** (0 target UUIDs, `canonicalSkillId = null`), retaining verbatim `originalTerm` and active `taxonomyVersion` while emitting canonical `displayName` as `Suggestion.value` for `MAPPED` skills.
4. Preserve **taxonomy upgrade non-mutation invariants**: never silently rewrite existing `profile_fact` or `job_requirement` assertions across taxonomy versions and never mix incompatible taxonomy versions.
5. Polish `C4` Evidence Inspector (`EvidenceInspectorPanel.tsx`) to clearly distinguish `AMBIGUOUS` vs `UNMAPPED` disablement messaging and prove canonical `value` + verbatim `Original term:` display.

---

## 2. Backend Requirements & Design Contracts (`Resumes` Module)

### 2.1 Immutable Versioned Local Taxonomy Assets (`TG-007` lines 347–365)
Create checked-in immutable JSON assets under `backend/src/main/resources/taxonomy/`:
- **Strict closed-object asset schema:**
  ```json
  {
    "taxonomyVersion": "<version-id>",
    "entries": [
      {
        "canonicalSkillId": "<uuid>",
        "displayName": "<canonical label>",
        "aliases": ["<exact string>", "..."]
      }
    ]
  }
  ```
- **Asset 1 — `backend/src/main/resources/taxonomy/demo-1.json`:**
  - Must preserve the **exact** 6-entry `TG-007` fixture verbatim (`taxonomyVersion = "demo-1"`):
    - `00000000-0000-0000-0000-000000000001` — `Spring Framework` (`["spring framework"]`)
    - `00000000-0000-0000-0000-000000000002` — `Spring Boot` (`["springboot"]`)
    - `00000000-0000-0000-0000-000000000003` — `Java` (`["java"]`)
    - `00000000-0000-0000-0000-000000000004` — `JavaScript` (`["js"]`)
    - `00000000-0000-0000-0000-000000000005` — `PostgreSQL` (`["postgres"]`)
    - `00000000-0000-0000-0000-000000000006` — `SQL` (`["sql"]`)
- **Asset 2 — `backend/src/main/resources/taxonomy/mvp-1.json` (Active Default):**
  - `taxonomyVersion = "mvp-1"`.
  - **MUST preserve all 6 `demo-1` UUIDs verbatim** (`...001`..`...006`) with distinct identities — **NEVER** coerce `Spring Framework` into `Spring Boot`, `Java` into `JavaScript`, or `PostgreSQL` into `SQL`.
  - Add curated, immutable MVP software engineering skill entries (each with a deterministic fixed UUID, canonical `displayName`, and exact aliases) covering the full `MockExtractionProvider` technical vocabulary so curated synthetic PDF/DOCX CVs normalize cleanly:
    - Languages & runtimes: `Java`, `JavaScript` (`js`, `ecmascript`), `TypeScript` (`ts`), `Python` (`py`), `Go` (`golang`), `Rust`, `C++` (`cpp`), `C#` (`csharp`), `SQL`, `HTML` (`html5`), `CSS` (`css3`), `Node.js` (`nodejs`).
    - Backend & web frameworks: `Spring Framework`, `Spring Boot` (`springboot`, `spring-boot`), `React` (`reactjs`, `react.js`), `Next.js` (`nextjs`), `Vue` (`vue.js`, `vuejs`), `Angular`, `Django`, `FastAPI`, `Tailwind CSS` (`tailwindcss`), `Vite`.
    - Data, messaging & APIs: `PostgreSQL` (`postgres`, `psql`), `MySQL`, `Redis`, `RabbitMQ`, `Kafka`, `GraphQL`, `REST API` (`rest apis`, `restful api`), `Flyway`.
    - DevOps, build, quality & accessibility: `Docker`, `Kubernetes` (`k8s`), `Nginx`, `Linux`, `Git`, `CI/CD` (`cicd`), `Maven`, `Gradle`, `JUnit`, `AWS` (`amazon web services`), `Terraform`, `Prometheus`, `Grafana`, `WCAG`.
  - **Intentional real-world ambiguous alias (`AC-10b`):** Include `"spring"` as an alias on **both** `Spring Framework` (`...001`) and `Spring Boot` (`...002`). Under the multi-target ambiguity rule, bare `"Spring"` MUST resolve to **`AMBIGUOUS`** (`canonicalSkillId = null`) instead of silently guessing either framework, while `"Spring Framework"` maps to `...001` and `"Spring Boot"` / `"springboot"` / `"spring-boot"` map to `...002`.

### 2.2 Fail-Closed Asset Loader, Compiler & Registry (`SEC-STD-001`)
- Keep `SkillTaxonomyLookup.java` in `backend/src/main/java/com/talentgraph/ai/resumes/extraction/` (preserving `TG-027/verify.py` structural check) and extend `Mapping` cleanly to carry optional `displayName`:
  - `record Mapping(UUID canonicalSkillId, String displayName, String taxonomyVersion, String ambiguityStatus)` (where `canonicalSkillId` and `displayName` are non-null **iff** `"MAPPED".equals(ambiguityStatus)`).
- Implement an immutable classpath taxonomy loader & registry (e.g., `VersionedSkillTaxonomyRegistry` + `CompiledSkillTaxonomy` + `SkillTaxonomyProperties`):
  - **Configuration:** Add `app.taxonomy.active-version: ${SKILL_TAXONOMY_VERSION:mvp-1}` in `application.yml` (`SkillTaxonomyProperties` validated on startup via `@ConfigurationProperties` — fail closed if blank, untrimmed, violates `^[a-z0-9][a-z0-9._-]{0,63}$`, or does not match a loaded immutable asset).
  - **Allowlisted classpath loading only (`SEC-STD-001` §2):** Load ONLY from an explicit immutable classpath inventory (`demo-1`, `mvp-1`); NEVER construct file paths from caller input or external filesystem paths (zero path-traversal surface).
  - **Strict JSON parsing (`SEC-STD-001` §2):** Parse assets with `JsonMapper` enabling `StreamReadFeature.STRICT_DUPLICATE_DETECTION` and `DeserializationFeature.FAIL_ON_TRAILING_TOKENS`. Reject unknown properties at root or entry level, missing required fields, malformed UUIDs, duplicate `canonicalSkillId` entries within an asset, filename/`taxonomyVersion` mismatch, empty `entries`, `entries.size() > 5_000`, `aliases.size() > 100` per entry, blank/untrimmed strings, strings `> 200` code points, ISO control chars, Unicode `FORMAT` (`Cf`) chars, surrogates, or `\u2588` mask characters.
  - **Key compilation rule (`TG-007` line 349):**
    1. Reject unsafe/blank/oversized terms (`null`, blank, `> 200` cp, control/`FORMAT`/surrogate/`\u2588`) → return `UNMAPPED` on runtime lookup (and fail closed on asset load).
    2. Normalize: `Normalizer.Form.NFC` → `toLowerCase(Locale.ROOT)` → `Normalizer.Form.NFC` (guarantees idempotence for characters like `\u0130`) → replace `(?U)\s+` with single ASCII space `" "` → `strip()`.
    3. Preserve meaningful punctuation (`+`, `#`, `.`, `/`, `-`) so `C++`, `C#`, `Node.js`, `Next.js`, `CI/CD` remain intact and never collapse into `C` or unrelated tokens.
    4. Index **both** each entry's `displayName` AND all of its `aliases` into a `Map<String, Set<UUID>>` (collecting distinct `canonicalSkillId`s per normalized key).
       - Same entry declaring `displayName = "SQL"` and `aliases = ["sql"]` produces a 1-element set `{...006}` → **`MAPPED`**.
       - Two distinct entries sharing normalized key `"spring"` produce a 2-element set `{...001, ...002}` → **`AMBIGUOUS`** (`canonicalSkillId = null`, `displayName = null`).
       - Missing key → **`UNMAPPED`** (`canonicalSkillId = null`, `displayName = null`).
    5. Freeze all internal lookup maps with `Map.copyOf(...)`. Zero runtime mutation methods or admin taxonomy-edit endpoints (`FR-23` remains strictly deferred).
  - **Version compatibility helper (`TG-007` line 349, `NFR-05`):** Provide deterministic `SkillTaxonomyLookup.areCompatible(String versionA, String versionB)` (and registry lookup `findVersion(String version)`) enforcing that gap/fit comparisons only match identical non-blank `taxonomyVersion` strings — never silently mixing `demo-1` and `mvp-1`.

### 2.3 Integration with `ProviderOutputValidator` (`TG-007` lines 39–41 & 349)
- Preserve every `TG-027` security guard in `ProviderOutputValidator`:
  - Untrusted provider output STILL must satisfy `supports(quote, providerValue)` AND `supports(quote, originalTerm)` AND unique `EvidenceOffsetResolver.resolve(...)` AND `sameSkill(providerValue, originalTerm, mapping)` (preventing cross-skill coercion when a quote mentions two skills).
- **Server-finalized `Suggestion` construction for `factType == "SKILL"`:**
  - When `ambiguityStatus == "MAPPED"`:
    - `value` = **`mapping.displayName()`** (canonical display name from the server's trusted taxonomy asset, e.g., `"Spring Boot"`, `"PostgreSQL"`, `"JavaScript"`, `"Go"`, `"HTML"`).
    - `originalTerm` = verbatim `originalTerm` from the CV quote (e.g., `"springboot"`, `"postgres"`, `"js"`, `"Golang"`, `"HTML5"`).
    - `canonicalSkillId` = `mapping.canonicalSkillId()` (non-null UUID).
    - `taxonomyVersion` = `mapping.taxonomyVersion()` (`"mvp-1"`).
    - `ambiguityStatus` = `"MAPPED"`.
  - When `ambiguityStatus` is `"AMBIGUOUS"` or `"UNMAPPED"`:
    - `value` = verbatim `originalTerm` (no fabricated canonical label!).
    - `originalTerm` = verbatim `originalTerm`.
    - `canonicalSkillId` = `null`.
    - `taxonomyVersion` = `mapping.taxonomyVersion()` (`"mvp-1"`).
    - `ambiguityStatus` = `"AMBIGUOUS"` or `"UNMAPPED"`.
  - For non-`SKILL` fact types (`EXPERIENCE`, `EDUCATION`, `PROJECT`, `CERTIFICATE`, `LANGUAGE`):
    - `canonicalSkillId = null`, `taxonomyVersion = null`, `ambiguityStatus = null`; `value` and `originalTerm` unchanged.
- **No silent mutation of stored records:** `TG-028` MUST NOT run background rewrites over existing `profile_fact`, `job_requirement`, or previously committed `extraction` rows when `app.taxonomy.active-version` changes.
- **Preserve acyclic 7-module DAG:** `resumes` depends only on `identity` and `shared`; `aiusage` depends ONLY on `shared` (do NOT make `MockExtractionProvider` import `resumes`!).

---

## 3. Frontend Polish (`C4` Evidence Inspector — Minimal Surgical Enhancement)

- In `frontend/src/features/resumes/EvidenceInspectorPanel.tsx`:
  - Distinguish the disabled-save explanation text for `AMBIGUOUS` vs `UNMAPPED` skills (both remain disabled for `ACCEPT_FROM_CV` and `KEEP_INDEPENDENTLY` per frozen `TG-006 FactWrite` contract):
    - `AMBIGUOUS`: explain clearly that the term matches multiple canonical skills in the active taxonomy version and remains unresolved (no fabricated mapping).
    - `UNMAPPED`: explain clearly that the term is not in the active taxonomy version and original wording is retained without a fabricated mapping.
  - Keep existing canonical `suggestion.value` + `Original term: {suggestion.originalTerm}` rendering (already triggers whenever `suggestion.originalTerm !== suggestion.value`), WCAG 2.2 AA solid `navy-deep` contrast, keyboard focus restoration, and zero raw CV download route.
- Add Vitest coverage in `frontend/src/features/resumes/EvidenceInspector.test.tsx` verifying:
  - A `MAPPED` alias (`value: "Spring Boot"`, `originalTerm: "springboot"`, `taxonomyVersion: "mvp-1"`) renders both canonical value AND `Original term: springboot`, and submits canonical `value`, `canonicalSkillId`, and `taxonomyVersion: "mvp-1"` on `ACCEPT_FROM_CV`.
  - An `AMBIGUOUS` skill (`value: "Spring"`, `originalTerm: "Spring"`, `canonicalSkillId: null`, `ambiguityStatus: "AMBIGUOUS"`) renders the `AMBIGUOUS` badge, shows the ambiguity explanation, and keeps both save buttons disabled.

---

## 4. Governance, Immutability & Out of Scope

- **Zero Flyway migrations required:** `V1`–`V8` remain untouched and byte-identical to `e8c54f9` (`extraction`, `profile_fact`, and `job_requirement` already carry `taxonomy_version` / `canonical_skill_id`).
- **Immutability:** Zero edits to the 6 frozen Phase 1 SHA-256 docs, 4 Phase 1 archive artifacts in `archive/phase1-baseline/`, or applied Flyway `V1`–`V8`.
- **Verifier (`docs/coordination/tasks/TG-028/verify.py`):**
  - Complete Python type hints and `< 30`-line helper functions per `AGENTS.md`.
  - Chain `python -I -B docs/change-requests/verify_cr002.py` (which chains `TG-027/verify.py` without recursion!).
  - Verify `V1`–`V8` byte-for-byte against `e8c54f9`.
  - Validate `backend/src/main/resources/taxonomy/demo-1.json` and `mvp-1.json`: valid closed JSON schema, unique UUIDs, exact 6 `TG-007` `demo-1` UUIDs preserved in both assets, distinct canonical targets for the 6 core skills (`Spring Framework != Spring Boot`, `Java != JavaScript`, `PostgreSQL != SQL`), intentional `"spring"` multi-target ambiguity in `mvp-1.json`, and `application.yml` active taxonomy version configured cleanly (`mvp-1`).
- **Out of Scope:**
  - Atomic `USD 20.00` transactional AI Usage Ledger (`HELD`/`DISPATCHING`/`UNCERTAIN`/`SETTLED`/`RELEASED`), `GET /admin/ai-usage*`, `A4` Admin UI & Live Phase 4 Demo #3 (`TG-029`).
  - Large-scale benchmark/evaluation taxonomy expansion (`TG-038`).
  - Admin runtime taxonomy CRUD APIs (`FR-23` — deferred).

---

## 5. Required Verification & Acceptance Criteria

1. **Backend Unit Tests:**
   - **Normalization & `AC-10a`:** NFC/NFD equivalence (`e\u0301` vs `\u00e9`), case-folding & idempotence (`\u0130`), whitespace collapsing/trimming, punctuation preservation (`C++`, `C#`, `Node.js`, `Next.js`, `CI/CD`, `C++ != C# != C`), whole-term matching only (no substring coercion: `Spring Framework != Spring Boot`, `Java != JavaScript`, `PostgreSQL != SQL`, `Java_Legacy` unmapped), and alias mapping (`springboot` / `spring-boot` → `Spring Boot`, `postgres` / `psql` → `PostgreSQL`, `js` → `JavaScript`, `k8s` → `Kubernetes`, `Golang` → `Go`, `ts` → `TypeScript`) retaining verbatim `originalTerm`.
   - **Ambiguity & Unmapped (`AC-10b`):** `"Spring"` in `mvp-1` resolves to `AMBIGUOUS` with `canonicalSkillId == null` and `displayName == null`; unknown term resolves to `UNMAPPED` with `canonicalSkillId == null`; unsafe/control/mask/oversized inputs return `UNMAPPED` without throwing.
   - **Fail-Closed Asset Loader (`SEC-STD-001`):** Rejects duplicate JSON keys, unknown fields, trailing tokens, duplicate `canonicalSkillId`, invalid UUID, blank/untrimmed/control-char aliases, version-filename mismatch, and invalid `app.taxonomy.active-version`.
   - **Validator Integration:** `ProviderOutputValidator` emits canonical `displayName` as `Suggestion.value` + verbatim `originalTerm` for `MAPPED` skills, keeps verbatim `originalTerm` as `value` with `canonicalSkillId = null` for `AMBIGUOUS`/`UNMAPPED` skills, nulls mapping fields for non-`SKILL` facts, and still rejects cross-skill coercion (`value="Java"`, `originalTerm="PostgreSQL"`).
   - **Version Compatibility:** `areCompatible("mvp-1", "mvp-1") == true`, `areCompatible("demo-1", "mvp-1") == false`, blanks/nulls `false`.
2. **Live PostgreSQL 18 Integration Tests (`@Tag("postgres-it")`):**
   - End-to-end synthetic PDF/DOCX extraction commits `extraction.taxonomy_version = "mvp-1"`, normalizes skills (`MAPPED` with canonical `value`, verbatim `originalTerm`, valid `/text` code-point spans), and supports `POST /api/v1/profile/facts` (`ACCEPT_FROM_CV` and `KEEP_INDEPENDENTLY`).
   - **Upgrade non-mutation proof:** Pre-existing `profile_fact` and `job_requirement` rows tagged with `taxonomy_version = "demo-1"` remain untouched after a new extraction runs under `"mvp-1"`, and resume deletion still cleans up only source-linked facts while preserving `OWNER_AUTHORED` assertions.
3. **Frontend Gates:** `npm.cmd run format:check`, `npm.cmd run lint`, `npm.cmd run typecheck`, `npm.cmd test` (including new `AMBIGUOUS` & alias `Original term:` tests), and `npm.cmd run build` PASS.
4. **Full Governance & Security Gates (`USD 0.00`):**
   - `mvn.cmd -o -B test` (all unit tests PASS, `0` CI-regex warnings, NFR-08 PASS).
   - `mvn.cmd -o -B test '-Dgroups=postgres-it' '-Dtest.excludedGroups='` (all live PostgreSQL 18 ITs PASS on `V1`–`V8`, `0` CI-regex warnings, NFR-08 PASS).
   - `python -I -B docs/coordination/tasks/TG-028/verify.py`, `python -I -B docs/change-requests/verify_cr002.py`, dynamic CI latest-task command (confirming it auto-selects `TG-028/verify.py`!), `python -B scripts/automation/test_scheduler.py`, `docker compose --env-file .env.docker.example config --quiet`, Trivy Dockerfile check (`0` HIGH/CRITICAL), and CI-parity Gitleaks (`0` leaks).
   - Hand off **`TG-028 v0.1.0 READY_FOR_REVIEW`** via `docs/coordination/tasks/TG-028/IMPLEMENTATION-REPORT.md` (with exact non-Markdown SHA-256 review fingerprint) and `docs/coordination/WORKFLOW-STATUS.md` for Antigravity independent `SEC-STD-001` adversarial review before local commit.
