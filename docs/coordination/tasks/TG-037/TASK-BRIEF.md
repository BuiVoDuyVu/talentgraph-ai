# Task Brief — TG-037: Reproducible Synthetic Data Generator (`10,000` Profiles / `1,000` Jobs + `FR-33` 15-Category CV Corpus)

- **Task ID:** `TG-037` (`M6.1 Dataset Engineering` `1/3`, **Phase 6 `1/7`**, overall `37/58` upon acceptance)
- **Version:** `v1.0.0` (`2026-12-17`)
- **Branch / Parent:** `feature/TG-037-synthetic-data-generator` from `TG-036 v0.2.1 ACCEPTED` commit `a689cc15eead751bc1eb74ccfaeb2828a9fcecb2`
- **Authority & Operating Mode:** Standing Product Owner roadmap authorization (`Full Autonomous Development — Final Acceptance Only`), PO standing **Option 2** temporary delegation while Codex is on weekly quota cooldown (no paid API key switch), and [SEC-STD-001](../../../security/ENTERPRISE-INFOSEC-CODING-STANDARD.md).
- **Budget Guardrail:** Incremental spend `USD 0.00`; cumulative spend `USD 0.00 / USD 20.00` (`AI_PROVIDER_MODE=mock`, `AI_PAID_DISPATCH_ENABLED=false`, empty `OPENAI_API_KEY`).

---

## 1. Objective & Specification Traceability

Open **Phase 6 (Data Engineering & Evaluation)** by delivering a deterministic, offline, stdlib-only synthetic dataset generator capable of reproducing the target evaluation scale of **`10,000` synthetic candidate profiles and `1,000` synthetic jobs** plus a **15-category synthetic CV screening corpus** (`FR-33`), with cryptographic SHA-256 provenance manifests, strict `calibration` vs `held_out` split separation (`0` overlap), zero real PII/secrets, and strict fairness-cohort sidecar isolation.

- **Specification Traceability:**
  - [PRODUCT-ROADMAP.md](../../../product/PRODUCT-ROADMAP.md) L88 (`M6.1 Dataset Engineering` · `TG-037`: *"Reproducible 10,000 profiles and 1,000 jobs target"*).
  - [PRD.md](../../../product/PRD.md) L131 (`Synthetic profiles / jobs: 10,000 / 1,000 (advanced evaluation)`).
  - [SRS-V2-ADDENDUM.md](../../../requirements/SRS-V2-ADDENDUM.md) L25 (`FR-33`: 15-category synthetic labeled CV screening corpus with `calibration` and `held_out` splits, Vietnamese/English, junior/fresher, short/incomplete legitimate, scanned, spam, stuffing, prompt injection, and near-duplicates).
  - [DATABASE-DESIGN.md](../../../architecture/DATABASE-DESIGN.md) & Flyway `V2`–`V8` constraints (`experienceBand`, `employmentType`, unique `(canonicalSkillId, taxonomyVersion)`, `.invalid` synthetic identities).

---

## 2. Scope & Invariants

### Allowed Modifications (`eval/synthetic/`, `.gitignore`, `docs/coordination/tasks/TG-037/`)
1. **`eval/__init__.py` & `eval/synthetic/__init__.py`**: Package boundary and `GENERATOR_VERSION = "tg-synth-gen-v1"`.
2. **`eval/synthetic/taxonomy.py`**: Bounded (`<= 4 MiB`) immutable loader for `backend/src/main/resources/taxonomy/mvp-1.json` (verifying canonical UUIDs, unique skill IDs, non-empty names, and recording `taxonomySha256`).
3. **`eval/synthetic/hygiene.py`**: Fail-closed synthetic hygiene & privacy validator enforcing `.invalid` domains on all email-like logins, rejecting real-looking personal emails/phones/credential tokens, and asserting that zero fairness-cohort labels leak into retrieval payloads (`profiles.jsonl`, `jobs.jsonl`).
4. **`eval/synthetic/generator.py`**: Deterministic streaming JSONL generator (`uuid5` IDs, seeded PRNG, `calibration`/`held_out` deterministic split partitioning with `0` overlap, 8 engineering archetypes mapped strictly to `mvp-1` skills, `SUPPORTED`/`CONFIRMED_MISSING` + unasserted `UNKNOWN` modeling, all **15 `FR-33` CV screening categories**, isolated `eval_sidecar.jsonl` for `TG-042` counterfactual fairness cohorts, atomic manifest generation with per-file SHA-256 and `bundleSha256`, and strict output-path/bounds security guards refusing symlinks or writes into tracked repository directories).
5. **`eval/synthetic/cli.py`**: Offline CLI (`python -B -m eval.synthetic.cli`) supporting `--preset {smoke,small,full}` (`full` = `10,000` profiles / `1,000` jobs / `20` CV samples per category = `300` CV samples), custom counts, seed, taxonomy path, and output directory (never committing multi-MB generated `.jsonl` files to Git; add `/eval/out/` to `.gitignore`).
6. **`eval/synthetic/tests/test_generator.py`**: Comprehensive `unittest` suite covering byte-for-byte reproducibility across independent runs, seed sensitivity, `V2`/`V3` + `mvp-1` schema fidelity, 15/15 `FR-33` CV categories, zero split overlap, hygiene/PII/fairness isolation negative tests, path-traversal/symlink/bounds security rejections, and fast scale verification.
7. **`docs/coordination/tasks/TG-037/verify.py`**: Chains `TG-036/verify.py` + `verify_cr002.py`, confirms `backend/` and `frontend/` are 100% untouched, forbids unsafe Python sinks (`eval`, `exec`, `pickle`, `shell=True`, network clients) under `eval/synthetic/`, executes `eval/synthetic/tests/test_generator.py`, and executes a live two-run reproducibility check verifying identical `bundleSha256`.

### Strictly Out of Scope / Immutable Baselines (`0` Changes)
- **`backend/` (100% untouched)**, **`frontend/` (100% untouched)**, Flyway **`V1`–`V8`**, `RoutePolicy.java`, `IdentitySecurity.java`, `application.yml`, `fixtures/synthetic/`, 6 frozen Phase 1 documents, and 4 Phase 1 archive files.
- Zero external Python dependencies, zero network/AI API calls (`USD 0.00`), zero large generated `.jsonl` blobs committed to Git, no remote push, no merge to `main`.

---

## 3. Acceptance Criteria

1. Generating `--preset full` (`10,000` profiles, `1,000` jobs, `100` companies, `300` 15-category CV screening samples) succeeds offline in two independent temporary runs and yields **100% byte-identical `bundleSha256`** and per-file SHA-256 checksums.
2. Every generated profile, job, skill fact, and CV sample satisfies `V2`/`V3` enums, `mvp-1` canonical UUIDs, `.invalid` synthetic hygiene, `0` PII/secret hits, `0` leaked fairness cohort tokens in retrieval payloads, and `0` overlap between `calibration` and `held_out` splits across all 15 `FR-33` categories.
3. All automated gates pass (`eval/synthetic/tests/test_generator.py`, `TG-037/verify.py`, `verify_cr002.py`, dynamic CI latest verifier, `test_scheduler.py`, `506/506` Maven unit, `75/75` Vitest + `format:check`/`lint`/`typecheck`/`build`, Compose config, Trivy `0` HIGH/CRITICAL, Gitleaks `0` leaks, `0` CI warnings, NFR-08 PASS).
4. Isolated read-only `research` subagent issues **`REVIEW_PASS`** (`0` open findings, **`8/8` `SEC-STD-001` PASS**).
