# TG-024 Implementation Report

- **Task:** `TG-024` — Document Parsing, Stage 1 CV Quality Gate & Owner-Scoped Duplicate Detection (`M4.1`, Phase 4 `2/7`)
- **Artifact Version:** `v0.3.0 · ACCEPTED` (`2026-12-02`)
- **Brief Version:** `v1.0.0` ([TASK-BRIEF.md](TASK-BRIEF.md))
- **Branch:** `feature/TG-024-document-parsing` (off `CR-001` `fcd081c`)
- **Recorded Incremental Spend:** `USD 0.00` (Apache 2.0 `pdfbox:3.0.8` & `poi-ooxml:5.5.1`; mock AI default unchanged; project lifetime spend `USD 0.00` / `USD 100.00`)

---

## 1. Round 1 Finding Dispositions (`v0.1.0` -> `v0.2.0`)

All 13 Round 1 findings (`6 HIGH`, `3 MEDIUM`, `4 LOW`) from independent adversarial reviewer `f2fe3c28` have been remediated and verified:

| Finding | Severity | Disposition | Concrete Implementation |
|---|---|---|---|
| `HIGH-1` | HIGH | **FIXED** | `SafeDocumentParser.hasActivePdfContent`/`isDangerousAction`: added `IdentityHashMap` cycle & depth `<= 32` fail-closed guards; dereferenced `COSArray` elements via `arr.getObject(i)` + `deref()` (blocks indirect `/Next [ 99 0 R ]` -> JS); added `RichMediaExecute`/`GoToR`/`GoToE`/`ResetForm`/`SetOCGState`; blocked active annotation subtypes (`/RichMedia`, `/FileAttachment`, `/Screen`, `/Movie`, `/Sound`, `/3D`) and `/FS`/`/EF`; added recursive cycle-guarded `/AcroForm` (`/Fields`/`/Kids`/`/CO`) & `/Outlines` inspection. |
| `HIGH-2` | HIGH | **FIXED** | Introduced shared `OoxmlSecurityInspector` used by BOTH `UploadContentValidator` (Level 0) and `SafeDocumentParser` (Level 1) with hardened StAX (`SUPPORT_DTD=false`, `IS_SUPPORTING_EXTERNAL_ENTITIES=false`, `ACCESS_EXTERNAL_DTD=""`), explicit UTF-32LE/BE & BOM-less UTF-16 blocking, `[Content_Types].xml` banned MIME-type rejection (`vbaProject`, `activeX`, `oleObject`, `macroEnabled`, etc.), `.rels`-first inspection order, and StAX-decoded `TargetMode` check (catches `TargetMode="&#69;xternal"`). |
| `HIGH-3` | HIGH | **FIXED** | `OoxmlSecurityInspector` enforces exact Central Directory vs `ZipInputStream` post-`closeEntry()` `compressedSize` parity (`cdCompressed == lfhCompressed`, both `>= 0`), exact LFH/CD entry keyset parity (`seenEntries.equals(centralCompressedSizes.keySet())`), and overflow-safe ratio math `(uncompressed - 1L) / compressed >= maxExpansionRatio`. |
| `HIGH-4` | HIGH | **FIXED** | Replaced `newCachedThreadPool` with bounded `ThreadPoolExecutor(maxConcurrentParses, maxConcurrentParses)` and moved `parseSlots.release()` into the worker's `finally` block (with `workerStarted`/`permitReleased` atomic guards so timed-out zombie tasks still hold their permit until exit); enforced a single `deadlineNanos` across `tryAcquire` + `future.get`; added `checkInterrupted()` to `PDFStreamParser`, `resourcesVisuals` (depth `<= 16`), and `appendTableText`. |
| `HIGH-5` | HIGH | **FIXED** | Restricted `Stage1CvQualityGate.REPEATED_ALNUM_RUN` to `([\p{L}\p{Nd}])\1{24,}` so decorative divider lines (`---`, `===`, `___`, `...`) on legitimate resumes pass `VALID`. |
| `HIGH-6` | HIGH | **FIXED** | Enabled `(?imu)` (`UNICODE_CASE`) + diacritic-free Vietnamese patterns in `PiiRedactor` (`Địa chỉ:`, `HỌ VÀ TÊN:`, `Chỗ ở:`) and matched `Stage1CvQualityGate.NON_RESUME_MARKER_FOLDED` against `TextNormalizer.foldDiacriticsLower` (catches ALL-CAPS Vietnamese VAT invoices `"HÓA ĐƠN GIÁ TRỊ GIA TĂNG"`). |
| `MEDIUM-1` | MEDIUM | **FIXED** | Bounded `EMAIL_PATTERN` lengths (`{1,64}@{1,253}.{2,24}`) eliminating `O(N^2)` ReDoS; added unseparated E.164 phone `+\d{8,15}`; used running `O(N)` `(lastUtf16, lastCp)` cursor in `collectPatternSpans`; looped `buildBoundedWindow` past any number of consecutive oversized tokens. |
| `MEDIUM-2` | MEDIUM | **FIXED** | Normalized all `Character.SPACE_SEPARATOR` (`U+2000..U+200A`, `U+202F`, `U+3000`, etc.) to `' '` in `TextNormalizer`; replaced single Vietnamese syllables in `Stage1CvQualityGate` with compound Vietnamese resume phrases matched in accented & unaccented forms; matched `<|im_start|>`/`<|system|>` anywhere; tightened tool/command injection phrasing so legitimate DevOps bullets (`call HTTP APIs`, `execute shell scripts`) pass `VALID`. |
| `MEDIUM-3` | MEDIUM | **FIXED** | Added `NOT EXISTS (... pj_newer.processing_version > pj_cur.processing_version)` to all 3 owner-scoped queries in `OwnerDuplicateDetector` so stale `VALID` versions never match after reprocessing. |
| `LOW-1`–`LOW-4` | LOW | **FIXED** | Synchronized `ZipSecureFile` setup + `setMaxFileCount`; `parseFile` uses `NOFOLLOW_LINKS`, bounded `readNBytes(MAX_FILE_BYTES + 1)`, and `EMPTY_OR_UNREADABLE_TEXT` for 0-byte files; classified PDFBox scratch/memory exhaustion as `UNSAFE_CONTENT`, scanned Form XObject streams with token cap, added `XWPFSDT` & exact cell element order; added `ParserAdversarialSecurityTest` + multi-version & revoked exclusion assertions in `Stage1ParsingAndDuplicateIT`. |

---

## 2. Round 2 Regression Disposition (`v0.2.0` -> `v0.3.0`)

Independent Round 2 verification confirmed all **13/13 Round 1 findings CLOSED** and reported 1 regression:

| Finding | Severity | Disposition | Concrete Implementation |
|---|---|---|---|
| `R2-MEDIUM-1` | MEDIUM | **FIXED** | Replaced the single `visited` set in `SafeDocumentParser.hasActivePdfContent` (`SafeDocumentParser.java#L557-L740`) with strict 3-color DFS separation: `activePath` tracks only currently active recursion stack frames (failing closed on true cycles or depth `> 32`), `safeVisited` memoizes nodes already proven safe (returning `false` immediately without quarantining deduplicated benign `/URI` actions or merged `/AcroForm` field/widget dictionaries), and `outlineVisited` guards outline traversal independently. Added adversarial regression test in `ParserAdversarialSecurityTest.blocksPdfIndirectNextArrayCyclesRichMediaFileAttachmentLaunchAndAcroFormFields` confirming a PDF with two link annotations sharing the same benign `/URI` action AND a merged `/AcroForm` field/widget dictionary parses `VALID` (`stage2Eligible=true`), while true cyclic `/Next` loops still quarantine as `ACTIVE_CONTENT_BLOCKED`. |

---

## 3. Verification Summary (`v0.3.0`)

- `mvn.cmd -o -B test`: **75/75 PASS** (`ParserAdversarialSecurityTest` 4/4 including `R2-MEDIUM-1` regression, `SafeDocumentParserAndQualityGateTest` 4/4, `TextNormalizerAndRedactorTest` 6/6, `UploadContentValidatorTest` 4/4, plus all 57 prior unit/MockMvc tests).
- `mvn.cmd -o -B test '-Dgroups=postgres-it' '-Dtest.excludedGroups='`: **29/29 PASS** on live PostgreSQL 18 (`Stage1ParsingAndDuplicateIT` covering exact binary, exact cross-format normalized text, near-duplicate revision, strict cross-owner zero disclosure, scan-only persistence, multi-version `v1 VALID -> v2 NEEDS_REVIEW` exclusion, and revoked prior resume exclusion; plus all 28 prior live ITs).
- `npm.cmd run typecheck && npm.cmd test`: **57/57 PASS** (`tsc --noEmit` clean).
- `verify_cr001.py` + Gitleaks CI-parity: verified `0` non-`.env` findings, `6/6` frozen Phase 1 SHA-256 baselines untouched, acyclic 7-module DAG intact.
