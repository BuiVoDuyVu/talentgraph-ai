# Task Brief — TG-038: Versioned Skill Taxonomy (`eval-1`) & Normalization Evidence

- **Task ID:** `TG-038` (`M6.1 Dataset Engineering` `2/3`, **Phase 6 `2/7`**, overall `38/58` upon acceptance)
- **Version:** `v1.0.0` (`2026-12-17`)
- **Branch / Parent:** `feature/TG-038-skill-taxonomy` from `TG-037 v0.2.1 ACCEPTED` commit `154aafa657a8281edb04918c3dc749203563fbbe`
- **Authority & Operating Mode:** Standing Product Owner roadmap authorization (`Full Autonomous Development — Final Acceptance Only`), PO standing **Option 2** temporary delegation while Codex is on weekly quota cooldown (no paid API key switch), and [SEC-STD-001](../../../security/ENTERPRISE-INFOSEC-CODING-STANDARD.md).
- **Budget Guardrail:** Incremental spend `USD 0.00`; cumulative spend `USD 0.00 / USD 20.00` (`AI_PROVIDER_MODE=mock`, `AI_PAID_DISPATCH_ENABLED=false`, empty `OPENAI_API_KEY`).

---

## 1. Objective & Specification Traceability

Deliver Phase 6's **versioned skill taxonomy fixtures, synonym coverage expansion (`eval-1`), and reproducible normalization evidence harness** (`PRODUCT-ROADMAP.md:89`, `AI-PIPELINE-DESIGN.md:403`) without mutating production runtime assets (`demo-1.json`, `mvp-1.json`, `backend/`, `frontend/`):

1. Publish an immutable, schema-validated **`eval-1` (`80` canonical skills)** evaluation taxonomy fixture (`eval/taxonomy/assets/eval-1.json`) that strictly preserves all 6 `demo-1` and all 45 `mvp-1` canonical UUIDs and display names verbatim while expanding synonym coverage and documenting intentional real-world multi-target ambiguous aliases (`"spring"`, `"orm"`, `"e2e"`).
2. Implement an exact pure-stdlib Python normalizer (`eval/taxonomy/normalizer.py`) mirroring `CompiledSkillTaxonomy.java` (`TG-007` L349: Unicode NFC -> lowercase -> NFC -> single ASCII space -> trim, preserving `+`, `#`, `.`, `/`, `-`, bounded `<= 200` code points, rejecting control/format/surrogate/`\u2588`), version compatibility guard (`are_compatible`), and non-destructive version diffing (`compare_versions`).
3. Curate a deterministic normalization evidence benchmark suite (`eval/taxonomy/fixtures/normalization_cases.json` + `eval/taxonomy/benchmark.py` + `eval/taxonomy/cli.py`) comparing `demo-1` (6), `mvp-1` (45), and `eval-1` (80) across exact canonical terms, case/whitespace/Unicode NFC variants, technical punctuation, synonym aliases, intentional ambiguous collisions, unmapped terms, and adversarial/unsafe inputs—reporting exact measured accuracy, mapped coverage, ambiguity precision, and `0.00%` false-mapping rate.

---

## 2. Scope & Invariants

### Allowed Modifications (`eval/taxonomy/`, `docs/coordination/tasks/TG-038/`)
1. **`eval/taxonomy/__init__.py`**: Package boundary and `TAXONOMY_BENCHMARK_VERSION = "tg-taxonomy-eval-v1"`.
2. **`eval/taxonomy/assets/eval-1.json`**: Immutable `80`-entry JSON taxonomy (`taxonomyVersion = "eval-1"`) adhering strictly to the closed schema enforced by `eval.synthetic.taxonomy.load_taxonomy` and `SkillTaxonomyAssetLoader.java`.
3. **`eval/taxonomy/normalizer.py`**: Frozen `CompiledTaxonomy`, `normalize_term`, `lookup` (`MAPPED`/`AMBIGUOUS`/`UNMAPPED`), `are_compatible`, and `compare_versions`.
4. **`eval/taxonomy/fixtures/normalization_cases.json`**: Curated immutable test-case fixture (`120` labeled normalization cases across `7` categories, bounded `<= 4 MiB`, strict JSON validation).
5. **`eval/taxonomy/benchmark.py` & `eval/taxonomy/cli.py`**: Offline deterministic benchmark comparing `demo-1`, `mvp-1`, and `eval-1` with optional atomic JSON report output constrained strictly to gitignored `eval/out/` (or external non-symlink directories).
6. **`eval/taxonomy/tests/test_taxonomy.py`**: Comprehensive `unittest` suite verifying `demo-1 ⊂ mvp-1 ⊂ eval-1` identity preservation, exact ambiguity set `{"spring", "orm", "e2e"}`, `TG-007` Unicode/punctuation parity, version incompatibility, `120/120` `eval-1` case accuracy (`0` false mappings), deterministic CLI runs, and path/symlink/input security rejections.
7. **`docs/coordination/tasks/TG-038/verify.py`**: Chains `TG-037/verify.py` (which chains `TG-036/verify.py` + `verify_cr002.py`), verifies `backend/`, `frontend/`, `fixtures/synthetic/`, `V1`–`V8`, 6 frozen Phase 1 docs, and 4 archives are 100% untouched, runs AST stdlib-only allowlist checks across all `eval/**/*.py`, runs `test_taxonomy.py`, and verifies two live CLI runs produce byte-identical output with `80` `eval-1` skills and `0` false mappings.

### Strictly Out of Scope / Immutable Baselines (`0` Changes)
- **`backend/` (100% untouched, including `demo-1.json`, `mvp-1.json`, `application.yml`, `V1`–`V8`, `RoutePolicy.java`, `IdentitySecurity.java`)**, **`frontend/` (100% untouched)**, **`fixtures/synthetic/` (100% untouched)**, 6 frozen Phase 1 docs, and 4 Phase 1 archives.
- Zero external Python dependencies, zero network/AI API calls (`USD 0.00`), no remote push, no merge to `main`.

---

## 3. Acceptance Criteria

1. `eval-1.json` passes strict bounded loading (`<= 4 MiB`, `80` unique lowercase UUIDs, `0` duplicate keys/unknown fields/control chars), preserves all `6/6` `demo-1` and `45/45` `mvp-1` canonical IDs & display names verbatim, and isolates intentional ambiguity strictly to `{"spring", "orm", "e2e"}`.
2. Reproducible benchmark across `120` curated cases demonstrates measurable coverage improvement from `demo-1` -> `mvp-1` -> `eval-1` (`100%` accuracy and `0.00%` false-mapping rate on `eval-1`) with byte-identical output across independent CLI runs.
3. All automated gates pass (`test_taxonomy.py`, `TG-038/verify.py`, `verify_cr002.py`, dynamic CI latest verifier, `test_scheduler.py`, `506/506` Maven unit, `75/75` Vitest + `format:check`/`lint`/`typecheck`/`build`, Compose config, Trivy `0` HIGH/CRITICAL, Gitleaks `0` leaks, `0` CI warnings, NFR-08 PASS).
4. Isolated read-only `research` subagent issues **`REVIEW_PASS`** (`0` open findings, **`8/8` `SEC-STD-001` PASS**).
