# TG-024 Independent Adversarial Review Report

- **Task:** `TG-024` — Document Parsing, Stage 1 CV Quality Gate & Owner-Scoped Duplicate Detection (`M4.1`, Phase 4 `2/7`)
- **Reviewed Artifact Version:** `v0.3.0` (`2026-12-02`)
- **Branch:** `feature/TG-024-document-parsing` (off `CR-001` `fcd081c`)
- **Reviewer:** Isolated read-only adversarial `research` subagent (`f2fe3c28-e447-47ff-bccd-3026d34d7250`)
- **Final Verdict:** **`REVIEW_PASS`** (`0` open CRITICAL, `0` HIGH, `0` MEDIUM, `0` LOW)

---

## 1. Audit Summary Across Rounds

- **Round 1 (`v0.1.0` -> `CHANGES_REQUESTED`):** Identified 13 findings (`6 HIGH`, `3 MEDIUM`, `4 LOW`) across PDF active-content graph traversal, OOXML StAX/ZIP-bomb defense parity, bounded parser concurrency/timeout slot lifecycle, horizontal-divider false positives, Vietnamese `UNICODE_CASE` PII/invoice matching, `PiiRedactor` ReDoS/oversized-token handling, compound Vietnamese resume signals & DevOps false-positive guards, and latest-`processing_version` owner duplicate filtering.
- **Round 2 (`v0.2.0` -> `CHANGES_REQUESTED`):** Verified **13/13 Round 1 findings CLOSED** and identified 1 regression (`R2-MEDIUM-1`: single shared `visited` set in `SafeDocumentParser.hasActivePdfContent` falsely quarantining legitimate PDFs containing deduplicated benign `/URI` actions or merged `/AcroForm` field/widget dictionaries).
- **Round 3 (`v0.3.0` -> `REVIEW_PASS`):** Verified **`R2-MEDIUM-1` CLOSED** via strict 3-color DFS separation (`activePath`, `safeVisited`, `outlineVisited`) in `SafeDocumentParser.java#L557-L748` plus regression coverage in `ParserAdversarialSecurityTest.blocksPdfIndirectNextArrayCyclesRichMediaFileAttachmentLaunchAndAcroFormFields`, with zero remaining findings or regressions.

---

## 2. Finding Closure Ledger (`14/14 CLOSED`)

| ID | Round | Severity | Summary | Status |
|---|---|---|---|---|
| `HIGH-1` | R1 | HIGH | PDF indirect `/Next` array deref, cycle/depth bounds, active annotation subtypes (`/RichMedia`, `/FileAttachment`, `/Screen`, `/Movie`, `/Sound`, `/3D`), `/FS`/`/EF`, `/AcroForm` (`/Fields`/`/CO`/`/XFA`), and `/Outlines` inspection | **CLOSED (R2)** |
| `HIGH-2` | R1 | HIGH | Shared `OoxmlSecurityInspector` across `UploadContentValidator` (Level 0) and `SafeDocumentParser` (Level 1): hardened StAX, UTF-32/UTF-16 guard, `[Content_Types].xml` banned MIME rejection, `.rels`-first order, decoded `TargetMode` check | **CLOSED (R2)** |
| `HIGH-3` | R1 | HIGH | Exact Central Directory vs `ZipInputStream` post-`closeEntry()` `compressedSize` & keyset parity + overflow-safe `(uncompressed - 1L) / compressed >= maxRatio` | **CLOSED (R2)** |
| `HIGH-4` | R1 | HIGH | Bounded `ThreadPoolExecutor(maxConcurrentParses, maxConcurrentParses)` with worker-side `finally` permit release, single `deadlineNanos`, and cooperative `checkInterrupted()` | **CLOSED (R2)** |
| `HIGH-5` | R1 | HIGH | Alphanumeric-only `REPEATED_ALNUM_RUN` preserving decorative divider lines (`---`, `===`, `___`) on legitimate resumes | **CLOSED (R2)** |
| `HIGH-6` | R1 | HIGH | `(?imu)` Vietnamese PII redaction (`Địa chỉ:`, `HỌ VÀ TÊN:`, `Chỗ ở:`) and diacritic-folded ALL-CAPS Vietnamese VAT invoice detection | **CLOSED (R2)** |
| `MEDIUM-1` | R1 | MEDIUM | Bounded `EMAIL_PATTERN` (zero ReDoS), E.164 `+\d{8,15}`, `O(N)` cursor in `collectPatternSpans`, multi-oversized-token `while` loop in `buildBoundedWindow` | **CLOSED (R2)** |
| `MEDIUM-2` | R1 | MEDIUM | All `Character.SPACE_SEPARATOR` -> `' '`, compound accented/unaccented Vietnamese resume phrases, unanchored `<|im_start|>`/`<|system|>`, tightened imperative tool-injection pattern protecting DevOps bullets | **CLOSED (R2)** |
| `MEDIUM-3` | R1 | MEDIUM | Latest `processing_job.processing_version` filter on all 3 queries in `OwnerDuplicateDetector` | **CLOSED (R2)** |
| `LOW-1`–`LOW-4` | R1 | LOW | Synchronized `ZipSecureFile` (`maxFileCount`), `NOFOLLOW_LINKS` + bounded `readNBytes` + 0-byte `EMPTY_OR_UNREADABLE_TEXT`, scratch-memory `UNSAFE_CONTENT`, Form XObject & `XWPFSDT` ordering, `ParserAdversarialSecurityTest` & multi-version/revoked IT assertions | **CLOSED (R2)** |
| `R2-MEDIUM-1` | R2 | MEDIUM | 3-color DFS separation (`activePath`, `safeVisited`, `outlineVisited`) eliminating false quarantines on shared benign `/URI` actions and merged `/AcroForm` widgets while keeping cyclic `/Next` fail-closed | **CLOSED (R3)** |

---

## 3. Verified Quality Gates

- `mvn.cmd -o -B test`: **75/75 PASS** (`0` failures, `0` errors).
- `mvn.cmd -o -B test '-Dgroups=postgres-it' '-Dtest.excludedGroups='`: **29/29 PASS** on live PostgreSQL 18 (`BUILD SUCCESS`).
- Frontend `npm.cmd run typecheck && npm.cmd test`: **57/57 PASS** (`tsc --noEmit` clean).
- `TG-024/verify.py`, `verify_cr001.py`, `test_scheduler.py`, and `gitleaks protect --staged`: verified clean (`0` leaks, `6/6` frozen Phase 1 SHA-256 baselines preserved, acyclic 7-module DAG intact, mock AI & `USD 100.000000` CI guard intact).
