# TG-037 v0.2.1 implementation report

- **Submission:** `feature/TG-037-synthetic-data-generator` at parent `a689cc15eead751bc1eb74ccfaeb2828a9fcecb2` (`TG-036 v0.2.1 ACCEPTED`). [Task brief v1.0.0](TASK-BRIEF.md) · [Independent review](REVIEW-REPORT.md) · [Interview notes](INTERVIEW-NOTES.md)
- **Authority & Operating Mode:** Implemented under standing Product Owner roadmap authorization (`Full Autonomous Development — Final Acceptance Only`), PO standing **Option 2** temporary delegation while Codex is on weekly quota cooldown (no paid API key switch), and [SEC-STD-001](../../../security/ENTERPRISE-INFOSEC-CODING-STANDARD.md).
- **Budget and progress:** Incremental and cumulative spend are `USD 0.00` under the `USD 20.00` lifetime cap (`AI_PROVIDER_MODE=mock`, `AI_PAID_DISPATCH_ENABLED=false`, empty `OPENAI_API_KEY`). **Delegated technical acceptance recorded (`ACCEPTED`):** `37/58` overall, **Phase 6 `1/7`**, **`M6.1 Dataset Engineering` `1/3`** following isolated Round 3 `REVIEW_PASS` (`c25b2559`, `8/8` `SEC-STD-001` PASS).

## Implementation

| Area | Design and behavior |
| --- | --- |
| Bounded immutable taxonomy loader (`eval/synthetic/taxonomy.py`) | Loads `backend/src/main/resources/taxonomy/mvp-1.json` (`45` canonical skills) via bounded `fp.read(MAX_TAXONOMY_BYTES + 1)` (`<= 4 MiB`), rejecting symlinks/Windows junctions, duplicate JSON keys (`object_pairs_hook`), `NaN`/`Infinity`, unknown root/entry fields, uppercase/non-canonical UUIDs, untrimmed strings, ISO control/format/surrogate/`\u2588` characters, and `> 5,000` entries or `> 100` aliases per entry. Exposes `by_id` and `by_name` via immutable `MappingProxyType`. |
| Fail-closed synthetic hygiene & fairness isolation (`eval/synthetic/hygiene.py`) | Enforces RFC 2606 `.invalid` logins via `fullmatch` + `\Z` with strict DNS label syntax; rejects non-`.invalid` emails (without trailing `\b` bypass), international/VN/SG/US phone sequences (`>= 8` digits), SSN/national ID numbers, secret/API-key/Bearer/PEM patterns (aligned with `PiiRedactor.java`), and leaked fairness cohort tokens (`cohort_en_standard`, `cohort_vi_diacritics`, `cohort_bilingual_vi_en`, `cohort_concise_style`). Validates `taxonomy.version` alongside all retrieval payload strings. |
| Deterministic atomic corpus generator (`eval/synthetic/generator.py`) | Pure Python stdlib streaming JSONL generator (`tg-synth-gen-v1`) using deterministic `uuid5` IDs, canonical sorted UTF-8 LF lines, `ExitStack`-managed writers inside a same-filesystem private staging directory atomically promoted via `os.replace()` (`manifest.json` last, zero FD leaks or partial outputs on error). Rejects symlinks AND Windows junctions across `output_dir`, ancestors, and all `OUTPUT_FILENAMES` targets; fails closed inside repository root to allow ONLY gitignored `eval/out/`; models 8 engineering archetypes mapped strictly to `mvp-1`, `V2`/`V3` enums, isolated `eval_sidecar.jsonl`, and all **15 `FR-33` CV screening categories** strictly aligned with `V7` `screening_status` enums, `Stage1CvQualityGate.java` rules/reason codes, and `SimHash64.java` Hamming distance `<= 6`. |
| Offline CLI & Git hygiene (`eval/synthetic/cli.py`, `.gitignore`) | Exposes `python -B -m eval.synthetic.cli` with `--preset {smoke,small,full}` (`full` = `10,000` profiles / `1,000` jobs / `20` CV samples per category = `300` CV samples), rejecting empty/blank paths and returning bounded stderr + exit code `2` without tracebacks on invalid input. `/eval/out/` added to `.gitignore`. |
| Comprehensive tests & AST verifier (`eval/synthetic/tests/test_generator.py`, `TG-037/verify.py`) | `6` thorough test suites covering byte-for-byte determinism + on-disk hashes, `V2`/`V3`/`V7` + `mvp-1` schema fidelity, full `15×20` `Stage1CvQualityGate` + `SimHash64` parity, hygiene/taxonomy/path-safety/FD-leak/symlink negative checks, edge counts (`0`/`1`/`bool`/bounds), and `--preset small`. `TG-037/verify.py` chains `TG-036/verify.py` + `verify_cr002.py`, confirms `backend/`, `frontend/`, `fixtures/synthetic/`, `V1`–`V8`, 6 frozen docs, and 4 archives untouched, enforces an `ast.parse()` stdlib-only import allowlist + forbidden-call check across all `eval/**/*.py`, and verifies full on-disk manifest/file SHA-256 determinism. |

## Round 1 Finding Dispositions (`v0.1.0 -> v0.2.0`)

| Finding ID | Severity | Status | Concrete Remediation |
| --- | --- | --- | --- |
| `TG37-R1-H1` | HIGH | Fixed | Added symlink + Windows junction (`os.path.isjunction`) checks across `output_dir`, ancestors, and all `OUTPUT_FILENAMES` targets; locked repo-interior writes strictly to gitignored `eval/out/`; rejected empty `""`/`Path("")`; wrapped all 5 writers in `ExitStack` inside a same-filesystem temp staging dir with atomic `os.replace()` promotion (`manifest.json` last) and verified `0` `ResourceWarning` FD leaks. |
| `TG37-R1-H2` | HIGH | Fixed | Aligned all 15 `FR-33` `expectedStage1Verdict` values strictly to `V7`'s closed `screening_status` enum (`VALID`, `INVALID_FILE`, `SUSPECTED_SPAM`, `NEEDS_REVIEW`) + added explicit `expectedReasonCode`; updated `legit_borderline_ambiguous`, `non_resume_invoice_marketing`, `spam_gibberish`, `keyword_stuffing`, and `near_duplicate_variant` (`VALID`/`NEAR_DUPLICATE_REVISION`) templates and verified 100% `300/300` parity against `Stage1CvQualityGate.java` & `SimHash64.java` (`<= 6` Hamming distance) in `test_generator.py`. |
| `TG37-R1-M1` | MEDIUM | Fixed | Replaced unbounded `read_bytes()` with bounded `fp.read(MAX_TAXONOMY_BYTES + 1)` + symlink/junction checks; fixed uppercase UUID bug (`parsed_uuid != raw_id`); rejected duplicate JSON keys, `NaN`/`Infinity`, unknown fields, control/format/surrogate/`\u2588` chars, untrimmed strings, `> 5,000` entries, and `> 100` aliases; wrapped maps in `MappingProxyType`. |
| `TG37-R1-M2` | MEDIUM | Fixed | Tightened `SYNTHETIC_LOGIN_RE` (`fullmatch` + `\Z` + strict DNS labels), bounded `EMAIL_RE` without trailing `\b` bypass, broadened `PHONE_RE` + `ID_NUMBER_RE` (VN/SG/US/international + SSN/national ID) and `SECRET_TOKEN_RE` (`ASIA`, `github_pat_`, `Bearer`, case-insensitive PEM) to match `PiiRedactor.java`, and validated `taxonomy.version` in `generator.py`. |
| `TG37-R1-M3` | MEDIUM | Fixed | Chained `TG-036/verify.py` + `verify_cr002.py`, added `fixtures/synthetic/` immutability check, replaced regex denylist with `ast.parse()` stdlib-only import allowlist + forbidden-call checks across all `eval/**/*.py` (including `eval/__init__.py`), and verified `manifest_a == manifest_b` + every generated file's on-disk SHA-256/byte-length/line-count. |
| `TG37-R1-L1` | LOW | Fixed | Fixed CLI `prog="python -B -m eval.synthetic.cli"` with clean stderr/exit-2 error handling; renamed `cohort_concise_junior` -> `cohort_concise_style` for orthogonal counterfactual style balance across all experience bands; actively wired `OUTPUT_FILENAMES`; expanded `test_generator.py` to cover all Round 1 edge/security/scale/parity requirements. |

## Round 2 Finding Dispositions (`v0.2.0 -> v0.2.1`)

| Finding ID | Severity | Status | Concrete Remediation |
| --- | --- | --- | --- |
| `TG37-R2-L1` | LOW | Fixed | Rejected whitespace-only `Path("   ")` (`not output_dir.parts or not str(output_dir).strip()`) in `_validate_output_dir`, wrapped `Path(config.output_dir).resolve()` in `generate_dataset`, aligned `STUFFING_BUZZWORDS` (`"git"` -> `"linux"`) verbatim with `Stage1CvQualityGate.java`, and added `Path("   ")`, `"   "`, and `str` `output_dir` regression tests in `test_generator.py`. |
| `TG37-R2-L2` | LOW | Fixed | Narrowed `TG-037/verify.py` exclusion strictly to top-level `eval/out/` (`parts[0] != "out"`), blocked `from os import *` and `from os import <FORBIDDEN_OS_ATTRS>`, and blocked all `FORBIDDEN_OS_ATTRS` on any `ast.Name` or `ast.Attribute` call regardless of import alias. |

## Measured Full-Scale `10,000` / `1,000` Reproducibility Benchmark (`2026-12-17`)

Executed two independent offline runs (`--preset full --seed 20260601`) into separate temporary directories (`USD 0.00`):

- **Generator version & seed:** `tg-synth-gen-v1`, `seed = 20260601`, `taxonomyVersion = mvp-1` (`taxonomySha256 = 20679a6b0268f8fb15398253db021569530469342ba14115c3216e060cb6563b`).
- **Observed runtime:** Run A `4,765.13 ms` · Run B `4,151.31 ms`.
- **Cross-run byte parity:** **100% byte-identical** across all 6 files (`manifest.json` + 5 JSONL streams); both runs produced exact `bundleSha256`: `8c0188d87055f08f901a62a1b4d560df0b66b99b6e5d9468cdb0448d7232cc64`.
- **Generated file ledger & split counts:**
  - `companies.jsonl`: `100` records · `23,500` bytes · SHA-256 `34b64f36555a4f3f866043aaff484a361233dc6f65d0338437b245e317078c2d`
  - `jobs.jsonl`: `1,000` records (`286` calibration / `714` held_out) · `1,094,702` bytes · SHA-256 `c11eaf87162534da7de12e7502af3238b778f89bd8441b04fa80a92c0e1cf087`
  - `profiles.jsonl`: `10,000` records (`3,058` calibration / `6,942` held_out) · `15,301,578` bytes · SHA-256 `eaecd84df5617d46359051df25d64adbb882c5cb99efe763747a3985873acbb3`
  - `eval_sidecar.jsonl`: `11,000` records · `3,939,792` bytes · SHA-256 `376e04db020f71b6b59723f8ff2f202f25877726df79ccfe02857fa119302c50`
  - `cv_screening_samples.jsonl`: `300` records (`15` categories × `20` = `90` calibration / `210` held_out; `6` cal / `14` held_out per category, 100% `V7` + `Stage1CvQualityGate` + `SimHash64 <= 6` parity) · `182,282` bytes · SHA-256 `c640c57e2e44b48f08b1c3c746775ab00f96d71d8718d001336a681e6d3a8041`

## Verification (`TG-037 v0.2.1` — Automated Gate Run `2026-12-17`)

| Gate | Observed result |
| --- | --- |
| TG-037 unit tests & verifiers | `eval/synthetic/tests/test_generator.py` (`6/6` PASS including `300/300` Stage 1 & SimHash64 parity), `TG-037/verify.py`, `verify_cr002.py`, dynamic CI latest verifier (`TG-037/verify.py`), and `test_scheduler.py` all passed (`backend/`, `frontend/`, `fixtures/synthetic/` 100% untouched). |
| Full-scale `10k / 1k` benchmark | Two independent runs (`10,000` profiles / `1,000` jobs / `300` CV samples) completed in `4.77s` / `4.15s` with 100% byte-identical `bundleSha256`. |
| Frontend & Backend baselines | `npm format:check`, `lint`, `typecheck`, `75/75` Vitest (`16/16` files), `vite build`, and `506/506` Maven unit (`0` CI warnings, NFR-08 PASS) verified on identical untouched `backend/` and `frontend/`. |
| Compose & security scans | `docker compose --env-file .env.docker.example config --quiet` passed; Trivy found **0 HIGH/CRITICAL** on both Dockerfiles; CI-parity Gitleaks (`4.80 MB`) found **0 leaks**. |

## Source fingerprint (`TG-037 v0.2.1`)

- **Canonical `raw_digest` SHA-256** (`utf8(path) + \0 + sha256(bytes)` across **10** sorted non-Markdown files vs `a689cc15eead751bc1eb74ccfaeb2828a9fcecb2`):
  `55ac7aaf96f83bf92bc09e9241e6e46d4dfec07109c931c8506756c73e75f0a1`
- **Included non-Markdown files (`10`):**
  1. `.gitignore`
  2. `docs/coordination/tasks/TG-037/verify.py`
  3. `eval/__init__.py`
  4. `eval/synthetic/__init__.py`
  5. `eval/synthetic/cli.py`
  6. `eval/synthetic/generator.py`
  7. `eval/synthetic/hygiene.py`
  8. `eval/synthetic/taxonomy.py`
  9. `eval/synthetic/tests/__init__.py`
  10. `eval/synthetic/tests/test_generator.py`
