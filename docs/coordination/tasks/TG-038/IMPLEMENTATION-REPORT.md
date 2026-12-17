# TG-038 v0.2.0 implementation report

- **Submission:** `feature/TG-038-skill-taxonomy` at parent `154aafa657a8281edb04918c3dc749203563fbbe` (`TG-037 v0.2.1 ACCEPTED`). [Task brief v1.0.0](TASK-BRIEF.md) · [Independent review](REVIEW-REPORT.md) · [Interview notes](INTERVIEW-NOTES.md)
- **Authority & Operating Mode:** Implemented under standing Product Owner roadmap authorization (`Full Autonomous Development — Final Acceptance Only`), PO standing **Option 2** temporary delegation while Codex is on weekly quota cooldown (no paid API key switch), and [SEC-STD-001](../../../security/ENTERPRISE-INFOSEC-CODING-STANDARD.md).
- **Budget and progress:** Incremental and cumulative spend are `USD 0.00` under the `USD 20.00` lifetime cap (`AI_PROVIDER_MODE=mock`, `AI_PAID_DISPATCH_ENABLED=false`, empty `OPENAI_API_KEY`). **Delegated technical acceptance recorded (`ACCEPTED`):** `38/58` overall, **Phase 6 `2/7`**, **`M6.1 Dataset Engineering` `2/3`** following isolated Round 2 `REVIEW_PASS` (`cd79b275`, `8/8` `SEC-STD-001` PASS).

## Implementation

| Area | Design and behavior |
| --- | --- |
| Versioned evaluation taxonomy (`eval/taxonomy/assets/eval-1.json`) | Immutable `80`-entry skill taxonomy (`taxonomyVersion = "eval-1"`, `252` unique normalized keys, SHA-256 `c58aba9567527288a5e7b314f917deb1af22bbab8edb8a550042f48267788cf2`) strictly preserving all `6/6` `demo-1` and `45/45` `mvp-1` canonical UUIDs, display names, and single-target bindings (`nonDestructiveSuperset = true`, `+35` skills, `+180` synonym keys) with zero false-equivalence synonyms and three documented multi-target ambiguous aliases (`"spring"`, `"orm"`, `"e2e"`). Production runtime assets (`demo-1.json`, `mvp-1.json`, `application.yml`) remain untouched. |
| Exact `TG-007` normalizer & compatibility (`eval/taxonomy/normalizer.py`) | Pure-stdlib Python mirror of `CompiledSkillTaxonomy.java` & `SkillTaxonomyLookup.areCompatible()` (`NFC -> lower -> NFC -> single ASCII space -> trim`, preserving `+`, `#`, `.`, `/`, `-`, rejecting `> 200` code points, `Cc`/`Cf`/`Cs`/`\u2588`), reusing `TG-037`'s bounded `<= 4 MiB` strict loader. Enforces `is_safe_trimmed_string` (`<= 64` cp, zero control/format/surrogate/mask chars) inside `are_compatible()`, and detects ambiguity narrowing (`narrowedAmbiguousTerms`) in `compare_versions()`. |
| Normalization evidence harness & CLI (`eval/taxonomy/benchmark.py`, `cli.py`, `fixtures/normalization_cases.json`) | Curated `120`-case immutable benchmark fixture (`tg-norm-cases-v1`, SHA-256 `10e4a54fa56b95953e1d3a9df6a1f7cfde42f88d795714fc37885165dc239d41`) across 7 categories including Unicode NBSP (`\u00a0`) normalization and explicit non-coercion `UNMAPPED` checks (`Modular Monolith`, `OpenSearch`, `Protobuf`, `OIDC`, `Bash`, `AngularJS`). Strictly validates fixture metadata (`is_safe_trimmed_string` + canonical lowercase UUIDs), rejects duplicate input taxonomy versions, serializes ASCII-safe JSON on stdout (`ensure_ascii=True`), and guards atomic `--output-json` against Windows extended/device/UNC prefixes (`\\?\`, `\\.\`, `//`), NUL chars, uncollapsed/collapsed `..` symlinks/junctions, and repository paths outside `eval/out/`. |
| Tests & AST verifier (`eval/taxonomy/tests/test_taxonomy.py`, `TG-038/verify.py`) | `5` comprehensive test suites covering lineage/immutability/ambiguity-narrowing detection, `TG-007` Unicode/punctuation/non-coercion & Java `areCompatible` parity, `120`-case progression + duplicate-version rejection, strict cases-loader & extended-prefix/symlink/repo-containment rejections, and ASCII-safe CLI determinism. `TG-038/verify.py` chains `TG-037/verify.py` (`TG-036` + `CR-002`), verifies `backend/`, `frontend/`, `fixtures/synthetic/`, `V1`–`V8`, 6 frozen docs, and 4 archives untouched, enforces alias-independent AST allowlist across `eval/**/*.py`, and verifies live 2-run CLI byte-determinism. |

## Round 1 Finding Dispositions (`v0.1.0 -> v0.2.0`)

| Finding ID | Severity | Status | Concrete Remediation |
| --- | --- | --- | --- |
| `TG38-R1-H1` | HIGH | Fixed | Added `_validate_safe_path()` rejecting NUL bytes, extended/device/UNC prefixes (`\\?\`, `\\.\`, `//`), and symlinks/junctions across BOTH uncollapsed and lexically collapsed (`os.path.normpath`) ancestors plus resolved targets, with `_is_within_dir()` `normcase` repo containment locked strictly to `eval/out/<file>`. Added regression tests for `\\?\<repo>\backend\...`, `//?/...`, `\\.\pipe\...`, NUL, `eval/out` dir vs file, and `nonexistent/../symlink`. |
| `TG38-R1-H2` | HIGH | Fixed | Removed all contradictory and overly-broad synonyms from `eval-1.json` (`"modular monolith"`, `"oidc"`, `"protobuf"`, `"protocol buffers"`, `"opensearch"`, `"bash"`, `"angularjs"`, `"amqp broker"`, `"containerization"`, `"jupiter"`, `"hcl"`, `"owasp"`, `"https"`) and replaced with exact synonyms; added explicit `UNMAPPED` non-coercion cases for `Modular Monolith`, `OpenSearch`, `Protobuf`, `OIDC`, `Bash`, and `AngularJS` in `normalization_cases.json` and `test_taxonomy.py`. |
| `TG38-R1-M1` | MEDIUM | Fixed | Added `is_safe_trimmed_string()` enforcing `1..64` cp, trimmed, zero `Cc`/`Cf`/`Cs`/`\u2588` in `are_compatible()`, matching Java `SkillTaxonomyLookup.areCompatible()`; added all negative parity assertions in `test_taxonomy.py`. |
| `TG38-R1-M2` | MEDIUM | Fixed | Tightened `load_normalization_cases()` to enforce `is_safe_trimmed_string()` on `fixtureVersion`, `id`, and `category`, bounded `raw_input <= 4,096` cp, and canonical lowercase UUID validation on `MAPPED` `expectedSkillId`; added 7 negative fixture loader tests in `test_taxonomy.py`. |
| `TG38-R1-L1` | LOW | Fixed | Switched `cli.py` stdout to `ensure_ascii=True` (zero Windows `cp1252` `UnicodeEncodeError`); rejected duplicate `taxonomyVersion` inputs in `run_versioned_benchmark()`; replaced unused `mismatches` list allocation with integer `mismatch_count`; added `narrowedAmbiguousTerms` check in `compare_versions()`; added Unicode NBSP (`\u00a0`) cases (`C053`–`C055`) to `punctuation_unicode`. |

## Measured Normalization Evidence (`demo-1` → `mvp-1` → `eval-1`, `120` Curated Cases)

| Taxonomy | Skills | Unique Keys | Mapped Coverage (`95` cases) | Exact Accuracy (`120` cases) | False Mappings | Ambiguity P / R | Ambiguous Keys |
| --- | ---: | ---: | ---: | ---: | ---: | --- | --- |
| `demo-1` | `6` | `9` | `10 / 95` (`10.53%`) | `29 / 120` (`24.17%`) | **`0`** (`0.00%`) | `1.00 / 0.00` | `[]` |
| `mvp-1` | `45` | `72` | `41 / 95` (`43.16%`) | `62 / 120` (`51.67%`) | **`0`** (`0.00%`) | `1.00 / 0.3333` | `["spring"]` |
| `eval-1` | **`80`** | **`252`** | **`95 / 95` (`100.00%`)** | **`120 / 120` (`100.00%`)** | **`0`** (`0.00%`) | **`1.00 / 1.00`** | `["e2e", "orm", "spring"]` |

## Verification (`TG-038 v0.2.0` — Automated Gate Run `2026-12-17`)

| Gate | Observed result |
| --- | --- |
| TG-038 unit tests & verifiers | `eval/taxonomy/tests/test_taxonomy.py` (`5/5` PASS), `TG-038/verify.py` (chaining `TG-037` `6/6` -> `TG-036` -> `CR-002`, AST allowlist, live 2-run deterministic CLI benchmark), `verify_cr002.py`, dynamic CI latest verifier (`TG-038/verify.py`), and `test_scheduler.py` all passed. |
| Security & baseline integrity | CI-parity Gitleaks (`4.88 MB`) found **0 leaks**. `backend/` (`506/506` Maven unit, `116/116` PG 18 IT, `V1`–`V8`, `demo-1.json`, `mvp-1.json`), `frontend/` (`75/75` Vitest), `fixtures/synthetic/`, 6 frozen Phase 1 docs, and 4 archives verified 100% untouched. |

## Source fingerprint (`TG-038 v0.2.0`)

- **Canonical `raw_digest` SHA-256** (`utf8(path) + \0 + sha256(bytes)` across **9** sorted non-Markdown files vs `154aafa657a8281edb04918c3dc749203563fbbe`):
  `9e57bda4edc393d8a4354ba302f612c2f783b83b71e16923d3a10a5c326b8885`
- **Included non-Markdown files (`9`):**
  1. `docs/coordination/tasks/TG-038/verify.py`
  2. `eval/taxonomy/__init__.py`
  3. `eval/taxonomy/assets/eval-1.json`
  4. `eval/taxonomy/benchmark.py`
  5. `eval/taxonomy/cli.py`
  6. `eval/taxonomy/fixtures/normalization_cases.json`
  7. `eval/taxonomy/normalizer.py`
  8. `eval/taxonomy/tests/__init__.py`
  9. `eval/taxonomy/tests/test_taxonomy.py`
