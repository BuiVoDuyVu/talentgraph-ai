# TG-024 — Document Parsing, Stage 1 CV Quality Gate & Owner-Scoped Duplicate Detection

- **Task ID:** `TG-024` (Milestone `M4.1` — Document Ingestion, Phase 4 `2/7`)
- **Brief Version:** `v1.0.0` (`2026-12-02`)
- **Authority:** Standing Product Owner Roadmap Authority (`Full Autonomous Development — Final Acceptance Only`) + `CR-001` Master Project Update V2.0 (`fcd081c`) + Option 2 Temporary Implementation Delegation (Codex weekly cooldown until `2026-12-07T00:49:00+07:00`)
- **Baseline:** `CR-001` (`fcd081c`, built on `TG-023 v0.2.0 ACCEPTED`, `23/58`, Flyway `V1`–`V7`, `USD 0.00` spend)
- **Budget Ceiling:** `USD 0.00` incremental spend for this task (local free Apache 2.0 libraries only; mock AI default intact; project cap `USD 100.00`).

---

## 1. Objective

Implement safe, bounded local Java PDF and DOCX parsing (`FR-07`, `FR-24`, `FR-25`, `NFR-02`), exact code-point Unicode NFC normalization & PII/secret redaction (`TG-007`), **Stage 1 CV Quality Gate** deterministic local screening (`FR-26`, `ADR-014`, `ADR-015`), and **privacy-preserving owner-scoped exact & near-duplicate detection** (`FR-27`, `ADR-016`) strictly inside the `Resumes` module BEFORE any Stage 2 AI dispatch.

---

## 2. Requirements & Design Contracts

1. **Dependencies (`backend/pom.xml`):**
   - Add Apache PDFBox `3.0.8` (`org.apache.pdfbox:pdfbox`) and Apache POI OOXML `5.5.1` (`org.apache.poi:poi-ooxml`) — Apache 2.0 licensed, `USD 0`, cached offline.
2. **Safe Bounded Local Java Parser (`com.talentgraph.ai.resumes.parsing`):**
   - Configuration via `ParserProperties` (`app.parser.*`): `maxPages=100`, `maxPdfObjects=20000`, `maxCodePoints=100000`, `timeoutMs=30000`, `maxWorkingBufferBytes=67108864`, `maxConcurrentParses=2`, `maxZipEntries=256`, `maxZipEntryBytes=8388608`, `maxZipTotalBytes=33554432`, `maxExpansionRatio=100`, `minDocAlnumWithImages=50`, `minImagePageAlnum=20`, `maxRedactedWindowCodePoints=8000`, `nearDuplicateMaxHamming=6`, `ruleVersion="stage1-v2.0.0"`.
   - Enforce bounded concurrency (`Semaphore(maxConcurrentParses, true)`) and cooperative wall-time deadline (`timeoutMs`, cancellable future + interrupt checks).
   - **PDF (PDFBox 3.x):** Reject encrypted/password-protected PDFs (`INVALID_FILE` / `ENCRYPTED_DOCUMENT` / `safe_reason = UNSAFE_CONTENT`), reject active content (`/JavaScript`, `/JS`, `/Launch`, `/OpenAction`, `/AA`, `/EmbeddedFiles`, `/SubmitForm`, `/ImportData`, `/RichMedia`, `/XFA` -> `QUARANTINED` / `ACTIVE_CONTENT_BLOCKED` / `safe_reason = UNSAFE_CONTENT`), enforce `<= 100` pages and `<= 20,000` COS objects (`OVERSIZED`), extract pages in strict page order with `sortByPosition=true` (zero image rendering!), detect raster images across page `PDResources` and nested Form XObjects with cycle protection, enforce **P2 Scan-Only PDF Policy** (`hasRasterImages` AND (`totalAlnum < 50` OR any image-bearing page `< 20`) -> `INVALID_FILE` / `SCAN_ONLY_UNSUPPORTED`), and reject blank image-free PDFs (`INVALID_FILE` / `INVALID_EXTRACTION` / `EMPTY_OR_UNREADABLE_TEXT`).
   - **DOCX (Apache POI 5.x + pre-stream ZIP/XML security gate):** Reject `> 256` entries, `> 8 MiB` entry, `> 32 MiB` total, `> 100:1` per-entry or aggregate expansion ratio, non-empty output from zero compressed bytes, path traversal/case-duplicate/NUL names, macros/OLE/ActiveX (`vbaProject.bin`, `activeX/`, `word/embeddings/`), DTD/XXE (`<!DOCTYPE`, `<!ENTITY`), and external relationships (`TargetMode="External"` -> `QUARANTINED` / `ACTIVE_CONTENT_BLOCKED`). Configure POI `ZipSecureFile` limits as defense-in-depth. Extract body paragraphs and tables strictly in document order (skipping headers/footers in v1). Reject blank DOCX (`INVALID_FILE` / `INVALID_EXTRACTION` / `EMPTY_OR_UNREADABLE_TEXT`).
3. **Unicode Normalization & PII/Secret Masking (`TG-007`):**
   - `TextNormalizer`: CRLF/CR -> LF, `\t` -> ASCII space, strip ISO control chars (except LF) and invisible Unicode format/BiDi controls (`Character.FORMAT`, preserving Vietnamese diacritics and symbols like `🧪`), NFC compose, collapse runs of ASCII spaces per line, trim ASCII space ends, strip leading/trailing blank lines, join with LF, enforce `<= 100,000` code points, count Unicode `L*` + `Nd` code points.
   - `PiiRedactor`: union overlapping email, phone, URL, street/postal/ID, handle, secret, and optional fixture-manifest identity spans in **exact Unicode code-point coordinates**; replace each masked code point (never `\n`) with `█` (`U+2588`) preserving exact length and offsets (`"🧪 demo@example.invalid uses SQL"` -> mask `[2,22)`, `"SQL"` at `[28,31)` in both strings!). Build bounded professional window (`<= 8,000` code points, whitespace-aligned split, absolute `baseOffset`, retained `MaskSpan` list for `TG-027`).
4. **Stage 1 CV Quality Gate (`FR-26`, `ADR-014`, `ADR-015`):**
   - Deterministic local classifier producing closed-allowlist `reasonCodes` (matching `API-CONTRACT-V2-ADDENDUM.md`), usability-only `qualityScore` (`0..100`, NEVER candidate suitability), `confidenceLevel`, redacted `evidenceSummary` (zero raw CV text/PII/paths/stack traces), `humanReviewRequired`, and `stage2Eligible`.
   - Detect: empty/unreadable, very low text volume, repeated garbage text, spam/advertising patterns, keyword stuffing, clear non-resume documents (invoices/receipts/flyers without English OR Vietnamese resume signals), and prompt-injection payloads (`PROMPT_INJECTION_SIGNAL` -> `NEEDS_REVIEW`, blocked from Stage 2).
   - **Responsible AI Safeguard:** Scanned PDFs, Vietnamese/English bilingual resumes, junior/fresher resumes, short resumes, unusual layouts, and incomplete legitimate resumes are **NEVER** auto-classified as `SUSPECTED_SPAM` or auto-rejected.
5. **Privacy-Preserving Owner-Scoped Exact & Near-Duplicate Detection (`FR-27`, `ADR-016`):**
   - `SimHash64`: deterministic 64-bit SimHash over normalized Unicode token shingles + exact Hamming distance.
   - `OwnerDuplicateDetector`: queries PostgreSQL **strictly scoped by `profile_id = ?`** (`resume.profile_id = ? AND resume.revoked_at IS NULL AND resume.id <> ?`), detecting exact binary SHA-256 (`EXACT_BINARY_DUPLICATE` -> `DUPLICATE`), exact normalized-text SHA-256 (`EXACT_NORMALIZED_TEXT_DUPLICATE` -> `DUPLICATE`), and same-owner near-duplicate revisions (`hamming <= 6` -> `VALID` with `NEAR_DUPLICATE_REVISION` + `duplicate_of_resume_id`, never treated as fraud). Zero cross-profile queries or disclosure.
6. **Stage 1 Screening Evaluator Facade (`Stage1ScreeningEvaluator`):**
   - Combines `SafeDocumentParser` + `PiiRedactor` + `OwnerDuplicateDetector` + `Stage1CvQualityGate` into a clean testable service ready for `TG-025`'s persistent worker loop, while keeping `UploadContentValidator` aligned on DTD/XXE/external-relationship defense at upload admission too.

---

## 3. Out of Scope (Deferred to Scheduled Tasks)

- Persistent worker polling loop (`FOR UPDATE SKIP LOCKED`), lease fencing, retry scheduling, and HTTP screening/review endpoints (`TG-025`).
- Tiered AI provider integration (`TG-026`) and Stage 2 extraction validator (`TG-027`).
- Skill normalization (`TG-028`) and atomic USD 100 ledger endpoints (`TG-029`).
- OCR (explicitly excluded by P2 / MVP scope).

---

## 4. Verification & Acceptance Criteria

- Acyclic 7-module DAG preserved (`resumes` imports only `identity` and `shared.*`; zero circular dependencies).
- Comprehensive unit tests covering:
  - Curated synthetic PDF, curated synthetic DOCX, curated scan-only PDF (`P2 -> SCAN_ONLY_UNSUPPORTED`), and dynamically generated adversarial PDFs (encrypted, JavaScript/Launch/OpenAction active content, >100 pages, blank, watermarked scan-only, corrupted) and DOCX files (table + paragraph ordering, headers/footers excluded, ZIP bomb ratio/entry/size limits, path traversal, case-duplicate entries, `vbaProject.bin` macro, `<!DOCTYPE`/`<!ENTITY` XXE, `TargetMode="External"` `.rels`, blank, corrupted).
  - Exact `TextNormalizer` & `PiiRedactor` code-point offset invariants (including `"🧪 demo@example.invalid uses SQL"` -> `[2,22)` and `"SQL"` `[28,31)`, overlapping spans, Vietnamese NFC preservation, invisible BiDi/format stripping, 8,000-code-point window boundary).
  - `Stage1CvQualityGate` across English, Vietnamese, bilingual, junior/fresher, short legitimate, scanned, prompt-injection, repeated garbage, spam/advertising, keyword-stuffing, and invoice non-resume documents (proving zero legitimate resumes flagged as `SUSPECTED_SPAM`).
  - `SimHash64` exact/near/distant behavior and cooperative timeout/concurrency bounds.
- Live PostgreSQL 18 integration test (`Stage1ParsingAndDuplicateIT`, `@Tag("postgres-it")`) verifying owner-scoped exact binary duplicate, exact normalized-text duplicate, near-duplicate revision, strict cross-owner zero disclosure (Candidate B uploading identical bytes/text to Candidate A is NEVER marked duplicate and receives `duplicateOfResumeId = null`), and persisting full `Stage1ScreeningOutcome` into `cv_screening_result` under `talentgraph_app`!
- All existing Maven unit (`>= 61`), live PostgreSQL 18 IT (`>= 28`), Vitest (`57/57`), `TG-024/verify.py`, `verify_cr001.py`, and Gitleaks (`0` leaks) PASS + independent adversarial `research` review `REVIEW_PASS`.
