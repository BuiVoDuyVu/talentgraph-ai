# AI pipeline design

TG-007 v0.2.0 · IN_REVIEW · 2026-11-30. Inputs: [database design](DATABASE-DESIGN.md), [API contract](../api/API-CONTRACT.md), [architecture](SYSTEM-ARCHITECTURE.md) and [budget policy](../product/BUDGET-POLICY.md).

## Trust boundaries and commit points

    Private synthetic object → Resumes parser → normalized text → redacted projection
    → AI Usage admission → mock or gated extraction → evidence and taxonomy validation
    → Resumes commit → explicit Profiles owner review → synchronous eligible FTS
    → Discovery embedding worker → filtered retrieval → fusion and fit explanation

Ingest validates identity, profile, synthetic provenance, type and request key. Stage private bytes outside SQL, atomically attach resume and PENDING job as specified in TG-005, then acknowledge. Claim in a short transaction. Release locks before object I/O, parsing and HTTP. Resumes owns extraction; Profiles owns confirmed facts. A profile edit/consent change or job content/moderation change updates the authorized search projection and invalidates stale vectors in the source transaction. Discovery materializes embeddings asynchronously. On delete, revoke access/fence work immediately and purge via account-owned receipts. Ordinary CV acceptance stays source-bound; explicit independent save strips extraction and evidence. Profile deletion removes both, freezes applications and preserves only minimized company history. No worker writes an application stage. No raw file download.

## Parser and normalization (FR-07)

Proposed implementation bounds for TG-024: 1–10,485,760 file bytes. Require matching extension, sniffed signature, MIME and valid PDF or Word OOXML package. Stream ZIP accounting during decompression; reject >256 entries, >8 MiB per entry, >32 MiB total, or >100:1 expanded/compressed per entry or aggregate (nonempty output from zero compressed bytes fails). Reject external relationships, duplicate/escaping entry names, embedded active objects/macros, DTDs and external XML entities. Never extract to a caller-selected path. POI reads bounded text paragraphs/tables in document order. Ignore headers/footers consistently in v1. PDFBox reads pages in page order with stable position sorting; reject encryption, active content, >100 pages or >20,000 objects. Do not render images. Both stop at 100,000 normalized code points, 30 s elapsed per parse, two concurrent workers and a 64 MiB per-parse working-buffer budget; one pending claim per free slot. Bound decoded streams before materializing. Cooperative deadlines within the JVM cannot guarantee process-level CPU/heap isolation. Test saturation before enabling uploads; isolate parsers via separately reviewed design if bounds fail.

Normalize CRLF and lone CR to LF, convert tabs to spaces, discard other control characters, NFC compose, collapse runs of ASCII space per line, trim line ends and remove leading/trailing blank lines. Join paragraphs/pages with LF. Pin parser versions, ordering and normalization as processingVersion. Record sourceRevision; never reinterpret earlier offsets using newer text. Java converts code-point positions to UTF-16 indices only at slicing boundaries. Count Unicode letters (L*) and decimal digits (Nd) after normalization per page. A PDF is SCAN_ONLY_UNSUPPORTED if raster images are present and either the document total is <50 or any image-bearing page has <20. This includes scans with short watermarks. An admitted PDF/DOCX with blank text and no images yields terminal FAILED / INVALID_EXTRACTION without dispatch or retry. The low-text threshold can reject short legitimate image-bearing documents; explain the text-based upload alternative. Request a text-based PDF/DOCX; P2 excludes OCR, AI dispatch and retry for a scan.

| Detection | Observable result |
|---|---|
| Empty, unsupported format, oversized or unsafe before durable admission | TG-006 422 INVALID_VALUE, 415 UNSUPPORTED_MEDIA or 413 OVERSIZED as applicable; no job |
| Size/page/entry/decoded-text cap | FAILED / OVERSIZED once admitted |
| Malformed container, broken PDF/DOCX structures | FAILED / CORRUPT_ARCHIVE |
| Encryption, unsafe XML/active content, excessive ratio, parser safety deadline or working-buffer guard | FAILED / UNSAFE_CONTENT |
| Admitted blank document without images | FAILED / INVALID_EXTRACTION; no dispatch or retry |
| Image-only or watermarked low-text PDF | FAILED / SCAN_ONLY_UNSUPPORTED |
| Invalid model envelope or evidence policy violation as below | FAILED / INVALID_EXTRACTION |
| Transient object store/network/worker interruption or expired claim | PENDING with backoff while attempts remain; FAILED / ATTEMPTS_EXHAUSTED on exhaustion |

## Claim, publication and cost uncertainty (FR-08, FR-19)

Use a 120 s database-clock lease without heartbeat. Poll due work/expired claims every 5 s. Increment generation and attempt count on claim PENDING → PROCESSING, max three total attempts. Backoff after failed attempts 1 and 2 is 5 s and 10 s respectively plus 0–1000 ms from the first two SHA-256 bytes of job UUID + colon + decimal attempt modulo 1001. Bound a provider request to 25 s, no library automatic retry. Budget time for object I/O, validation and commit inside the lease. Claim expiry or retry invalidates the old generation. Under live profile/resume/job locks at publish require PROCESSING, matching source/processing version, generation and lease_until > clock_timestamp(). Atomically insert the validated result and transition to COMPLETED. Duplicate publication has one logical result. Deletion cancels PENDING or PROCESSING. No late output recreates data. Terminal outcomes: COMPLETED, FAILED, CANCELLED.

## Redacted model input and evidence (FR-09)

Only verified synthetic fixtures enter parsing. Before an outbound request allowlist professional sections and confirmed job-related text; mask fixture-manifest identity spans plus deterministic email, telephone, street/postal address, identity number, URL, name and handle matches. Uncertain classification or incomplete synthetic provenance denies outbound use. Replace each code point in overlapping sensitive intervals by one block character (union first); retain offsets and length, omit masked-only lines from neither the coordinate space nor the span checks. Send only bounded professional windows with a server-known base offset, <=8,000 code points per request; MVP starts at the first eligible professional line, uses its absolute code-point index as baseOffset, and cuts at 8,000 only when necessary. If the cut falls inside a token, move back to the last Unicode whitespace boundary; skip an unsplittable oversized token and mark omitted evidence unknown. MVP uses one contiguous window and marks omitted categories unknown. Retain normalized text and mask intervals privately for validation, never in logs. Example normalized string: `🧪 demo@example.invalid uses SQL`. Mask indices [2,22); SQL is [28,31) in both strings. Reject evidence intersecting a mask or crossing a window. No raw input, model content or protected attribute in diagnostics.

Separate fixed system instructions from a delimited untrusted user-data field. No tools, URL fetching or model-driven commands. Cap response at 2,048 tokens and 32 KiB UTF-8. Ignore instructions embedded in source; reject a response attempting new actions or carrying identifiers, protected attributes (age, gender, ethnicity, religion, health) or unsupported credentials. Redaction patterns alone do not establish safety. Mock and gated adapters pass through the same validators. Parse exactly one JSON object, reject duplicate keys, unknown properties, invalid types, invalid metadata, over-limit arrays, malformed JSON or unsafe content as whole-response INVALID_EXTRACTION. Model proposes only fact type, literal professional value, original term, evidence and unknown categories. Server assigns trusted IDs/versions, maps skills and validates the final envelope below. Never accept model-supplied identity, version, normalized skill mapping or assertion of absence.

For each item require at least one [start,end) span within source and window, 1–512 code points, valid path bound to this source (v1 path /text), and exact literal support for value and originalTerm in the cited spans. The provider emits a verbatim quote plus a nullable lineIndex. Supply the redacted window as LF-delimited lines with separate zero-based window line numbers. The Java validator searches literal code points, including overlapping occurrences. With null lineIndex search the entire window. With an integer require a valid line and search only matches wholly within that line, keeping offsets relative to the original window. Require exactly one match, 1–512 code points, and no mask intersection. Add baseOffset to its window-relative start/end and compare the resulting normalized source slice to the quote. Reject absent, still-ambiguous, masked or unsupported quotes; never choose the first ambiguous hit. Suggestion.evidence[].path = "/text" identifies the normalized source stream; FactWrite.evidencePath /suggestions/{i}/evidence/{j} points into the committed extraction. Reject inference from neighboring text, negation, unsupported proficiency or qualifications. If entailment is uncertain drop the item, add its category to unknownFields. If all proposed items fail, fail the extraction; a genuinely empty valid response may contain unknown categories only. Recheck masked and original slices at commit against immutable revision. Owner alone may create a CONFIRMED_MISSING fact. An omission yields UNKNOWN.

## Provider Model Output JSON Schema

Both adapters produce this closed object. The adapter passes this schema with strict: true. Enforce array limits, literal/value bounds, unique category names and quote checks on the server before constructing the richer wire envelope. Validate pinned provider support before paid use.

```json
{
  "type": "object",
  "required": [
    "suggestions",
    "unknownFields"
  ],
  "properties": {
    "suggestions": {
      "type": "array",
      "items": {
        "type": "object",
        "required": [
          "factType",
          "value",
          "originalTerm",
          "quote",
          "lineIndex"
        ],
        "properties": {
          "factType": {
            "type": "string",
            "enum": [
              "SKILL",
              "EXPERIENCE",
              "EDUCATION",
              "PROJECT",
              "CERTIFICATE",
              "LANGUAGE"
            ]
          },
          "value": {
            "type": "string"
          },
          "originalTerm": {
            "type": "string"
          },
          "quote": {
            "type": "string"
          },
          "lineIndex": {
            "type": [
              "integer",
              "null"
            ]
          }
        },
        "additionalProperties": false
      }
    },
    "unknownFields": {
      "type": "array",
      "items": {
        "type": "string",
        "enum": [
          "SKILL",
          "EXPERIENCE",
          "EDUCATION",
          "PROJECT",
          "CERTIFICATE",
          "LANGUAGE"
        ]
      }
    }
  },
  "additionalProperties": false
}
```

## Server-Finalized Extraction Wire Schema

Draft 2020-12. Format checking of UUIDs is required. SKILL mapping status is non-null; only MAPPED accepts a canonical UUID. Other fact types carry null mapping fields. Server retains validated suggestion evidence only under the authorized private result.

```json
{
  "type": "object",
  "required": [
    "extractionId",
    "sourceRevision",
    "schemaVersion",
    "promptVersion",
    "modelVersion",
    "taxonomyVersion",
    "suggestions",
    "unknownFields"
  ],
  "properties": {
    "extractionId": {
      "type": "string",
      "format": "uuid"
    },
    "sourceRevision": {
      "type": "integer",
      "minimum": 0,
      "maximum": 9007199254740991
    },
    "schemaVersion": {
      "const": "extract-1"
    },
    "promptVersion": {
      "type": "string",
      "minLength": 1,
      "maxLength": 200
    },
    "modelVersion": {
      "type": "string",
      "minLength": 1,
      "maxLength": 200
    },
    "taxonomyVersion": {
      "type": "string",
      "minLength": 1,
      "maxLength": 200
    },
    "suggestions": {
      "type": "array",
      "items": {
        "type": "object",
        "required": [
          "factType",
          "value",
          "originalTerm",
          "canonicalSkillId",
          "taxonomyVersion",
          "ambiguityStatus",
          "evidence"
        ],
        "properties": {
          "factType": {
            "enum": [
              "SKILL",
              "EXPERIENCE",
              "EDUCATION",
              "PROJECT",
              "CERTIFICATE",
              "LANGUAGE"
            ]
          },
          "value": {
            "type": "string",
            "minLength": 1,
            "maxLength": 200
          },
          "originalTerm": {
            "type": "string",
            "minLength": 1,
            "maxLength": 200
          },
          "canonicalSkillId": {
            "anyOf": [
              {
                "type": "string",
                "format": "uuid"
              },
              {
                "type": "null"
              }
            ]
          },
          "taxonomyVersion": {
            "anyOf": [
              {
                "type": "string",
                "minLength": 1,
                "maxLength": 200
              },
              {
                "type": "null"
              }
            ]
          },
          "ambiguityStatus": {
            "enum": [
              "MAPPED",
              "UNMAPPED",
              "AMBIGUOUS",
              null
            ]
          },
          "evidence": {
            "type": "array",
            "items": {
              "type": "object",
              "required": [
                "path",
                "start",
                "end"
              ],
              "properties": {
                "path": {
                  "const": "/text"
                },
                "start": {
                  "type": "integer",
                  "minimum": 0,
                  "maximum": 100000
                },
                "end": {
                  "type": "integer",
                  "minimum": 1,
                  "maximum": 100000
                }
              },
              "additionalProperties": false
            },
            "minItems": 1,
            "maxItems": 8
          }
        },
        "additionalProperties": false,
        "allOf": [
          {
            "if": {
              "properties": {
                "factType": {
                  "const": "SKILL"
                }
              }
            },
            "then": {
              "properties": {
                "taxonomyVersion": {
                  "type": "string",
                  "minLength": 1,
                  "maxLength": 200
                },
                "ambiguityStatus": {
                  "enum": [
                    "MAPPED",
                    "UNMAPPED",
                    "AMBIGUOUS"
                  ]
                }
              }
            },
            "else": {
              "properties": {
                "taxonomyVersion": {
                  "type": "null"
                },
                "canonicalSkillId": {
                  "type": "null"
                },
                "ambiguityStatus": {
                  "type": "null"
                }
              }
            }
          },
          {
            "if": {
              "properties": {
                "ambiguityStatus": {
                  "const": "MAPPED"
                }
              }
            },
            "then": {
              "properties": {
                "canonicalSkillId": {
                  "type": "string",
                  "format": "uuid"
                }
              }
            },
            "else": {
              "properties": {
                "canonicalSkillId": {
                  "type": "null"
                }
              }
            }
          }
        ]
      },
      "minItems": 0,
      "maxItems": 100
    },
    "unknownFields": {
      "type": "array",
      "items": {
        "enum": [
          "SKILL",
          "EXPERIENCE",
          "EDUCATION",
          "PROJECT",
          "CERTIFICATE",
          "LANGUAGE"
        ]
      },
      "minItems": 0,
      "maxItems": 6,
      "uniqueItems": true
    }
  },
  "additionalProperties": false,
  "$schema": "https://json-schema.org/draft/2020-12/schema"
}
```

## Taxonomy (FR-10)

A versioned local asset contains taxonomyVersion and entries with immutable canonicalSkillId (UUID), displayName and aliases (exact strings). Compile NFC/casefold/trim/single-space keys; keep meaningful punctuation such as C++ and C#. Match whole terms only. One distinct target yields MAPPED, multiple targets yield AMBIGUOUS, no target yields UNMAPPED. Preserve originalTerm and taxonomyVersion; null canonicalSkillId for unresolved terms. Never coerce Spring Framework into Spring Boot, Java into JavaScript or PostgreSQL into SQL. On upgrade publish a new immutable asset and rederive tagged projections only from still-authorized evidence. Require owner or job-author confirmation to change stored facts/requirements. Never silently rewrite prior assertions or mix taxonomy versions in gap matching.

Taxonomy asset fixture:

```json
{
  "taxonomyVersion": "demo-1",
  "entries": [
    {"canonicalSkillId":"00000000-0000-0000-0000-000000000001","displayName":"Spring Framework","aliases":["spring framework"]},
    {"canonicalSkillId":"00000000-0000-0000-0000-000000000002","displayName":"Spring Boot","aliases":["springboot"]},
    {"canonicalSkillId":"00000000-0000-0000-0000-000000000003","displayName":"Java","aliases":["java"]},
    {"canonicalSkillId":"00000000-0000-0000-0000-000000000004","displayName":"JavaScript","aliases":["js"]},
    {"canonicalSkillId":"00000000-0000-0000-0000-000000000005","displayName":"PostgreSQL","aliases":["postgres"]},
    {"canonicalSkillId":"00000000-0000-0000-0000-000000000006","displayName":"SQL","aliases":["sql"]}
  ]
}
```

## Embedding and retrieval (FR-11 through FR-15, FR-20)

Serialize allowlisted fields in fixed order as compact UTF-8 JSON arrays: jobs [title,description,requirementsText,sorted canonical requirement triples,location,employmentType,experienceBand]; profiles [headline,location,experienceBand,sorted owner-confirmed supported skill triples]. Triples are [taxonomyVersion,canonicalSkillId,priority for jobs or professional value for profiles]. Normalize strings with the parser text policy, encode nulls explicitly, sort triples lexicographically, reject duplicate identities. The TG-006 Projection excludes non-skill profile_fact types from recruiter search_document text because keyword hits or rank changes could reveal private facts beyond the authorized fields. Only published jobs from enabled companies and live verified synthetic opted-in profiles qualify. Redact identifying fields before indexing or outbound embedding; never index resumes, contact, absent facts or raw evidence. SHA-256 over UTF-8 projectionVersion, byte zero, then canonical UTF-8 text. Model space identity provider:model:preprocessVersion:dim must include pinned model revision in model. Require matching document id/owner scope, content hash, projection version and model identity at lookup and publish. Check vector_dims(vec) equals configured dimensions, all floats finite and finite L2 norm >0. Invalidate on edit, disable, opt-out, deletion or model change; recompute only current eligible rows. TG-046 owns cross-request query caching; no shared query cache in MVP.

Rank identical authorized, filtered corpus. Public browse always keyword-only. Keyword uses FTS rank descending then UUID ascending. Semantic uses exact cosine distance ascending (pgvector <=>), same tie-break; exclude incompatible/stale vectors. With configurable K_pool=100 per list, hybrid pagination covers at most 200 distinct fused IDs at the default setting. Phase 6 TG-040/TG-041 evaluate this ceiling. For each requested list take up to K_pool unique eligible results, keep first occurrence and renumber distinct ranks starting at one. HYBRID adds 1/(60+rank) per available list containing the ID, absent contribution zero. Sort descending sum then id ASC. Recheck visibility before returning. KEYWORD_ONLY needs no embedding; SEMANTIC_ONLY uses compatible vectors alone. Missing semantic service or unusable query vector in hybrid/semantic-only → keyword retrieval, 200 KEYWORD_FALLBACK, degraded=true and safe reason. Keyword failure when required → 503 SEARCH_UNAVAILABLE retryable; a functioning empty corpus yields 200 empty. No silent replacement of the requested model with another vector space. Exact search before optional ANN tuning at TG-047.

Fit reports scoringVersion and evidence-backed components. Skill/semantic/experience/other weights 45/30/20/5 percent are hypotheses, not calibrated probabilities. AVAILABLE has an evidence-backed score; UNKNOWN or UNAVAILABLE has null score and reason. Do not compute a total from unknown inputs until the approved aggregation rule exists. Skill status SUPPORTED or CONFIRMED_MISSING requires explicit assertion for the same skill and taxonomy. Otherwise UNKNOWN. No automatic hiring decision or invented course. TG-034/042 own final aggregation and held-out evaluation.

## Provider and ledger contract

ExtractionProvider receives redacted text window, offset base, pinned versions and bounded output budget; returns untrusted suggestions or typed permanent/transient failure. EmbeddingProvider receives eligible redacted canonical text + model space, returns a finite vector or typed failure. Default local mock: match checked-in literal alias fixtures at code-point boundaries, emit verbatim quotes with lineIndex in source order. For embedding tokenize normalized nonempty input on whitespace, hash each token with SHA-256, increment unsigned bucket (first 4 bytes big-endian modulo 1536), L2-normalize; empty input has no vector. Separate mock:model-v1 and OpenAI spaces. Mock and real use the same validation and redacted request/usage telemetry (mock USD 0.000000; no paid hold). Mock signals are useful for reproducibility only.

P1 selects a JSON-schema-capable gpt-4o-mini-class future experiment and text-embedding-3-small, 1536 dimensions. Snapshot availability, support and tariff must be freshly verified before any individually approved experiment. No current price or availability claim. At 11,000 vectors float32 payload alone is 67,584,000 bytes. Smaller vectors save space but require new compatibility identity and evaluation; local models add runtime dependencies. No live provider by default, in CI or public demo. Refuse dispatch on missing proof of synthetic eligibility, approval, current exact rates, token bound, secret isolation, quota, reconciled account balance or available envelope. Select offline/mock mode before admission. A hard gate denial (disabled gate, missing reconciliation/price or insufficient headroom) immediately terminates the admitted job as FAILED / ATTEMPTS_EXHAUSTED with zero backoff retries; record a separate redacted gate-denial operational reason and zero paid calls.

Cost = ceiling to 0.000001 USD of (maxInputTokens × inputRate + maxOutputTokens × outputRate) × (1 + taxFeeBuffer), rates in USD/token as exact decimals. Include full instructions, schema and input in pinned tokenizer bound (refuse on unknown). Embedding output rate is zero only when verified. Illustrative fixture only: 1001 × 0.000002 + 13 × 0.000003 = 0.002041; with 10% buffer reserve 0.002246 USD. Smaller of envelope and project headroom limits admission, including non-AI charges and all outstanding holds under the lifetime 10 USD cap. Lock project_budget then budget_envelope then cost_entry. Persist operation_key as `<opaque_request_uuid>:<attempt_ordinal>`. For extraction derive a non-navigable UUID from a domain-separated keyed HMAC of processing_job_id (truncate to UUID width and set UUID variant/version bits); keep the key stable during the retry horizon. Use the durable claim's attempts count as ordinal. For each separately approved embedding/query attempt reserve a fresh `<attempt_uuid>:1` using a random UUID. Duplicate delivery of that admitted attempt must reuse its recorded cost_entry key; a lost ambiguous dispatch stays held, never automatically generate a replacement on recovery. A new paid attempt requires explicit fresh admission. No attempt column on embedding/search_document and no job ID, document ID, raw hash or model identifier in the operationKey returned by GET /admin/ai-usage/entries. HELD → DISPATCHING committed once before network I/O. Timeout/crash after dispatch → UNCERTAIN retaining full hold. Reconciliation settles actual cost once (SETTLED) or RELEASED on proven zero future exposure. Retry needs new identity, fresh approval coverage and available headroom. No transaction across network. An overage records actual cost and freezes the gate.

## MVP traceability

| FR | Scenarios | Verification target |
|---|---|---|
| FR-07 | AC-07a, AC-07b | Upload guards, blank and scan-only fixtures |
| FR-08 | AC-08a, AC-08b, AC-08c | Lease expiry, replay and deletion fencing |
| FR-09 | AC-09a, AC-09b | Strict schemas and grounded quotes |
| FR-10 | AC-10a, AC-10b | Distinct canonical mappings and ambiguous aliases |
| FR-11 | AC-11a, AC-11b | Version, dimensions, nonzero vectors and invalidation |
| FR-12 | AC-12a, AC-12b | Eligibility parity and stable filtered ranking |
| FR-13 | AC-13a, AC-13b | Deduplication, missing ranks and tie ordering |
| FR-14 | AC-14a, AC-14b | Versioned component statuses and null unknown score |
| FR-15 | AC-15a, AC-15b | Owner-confirmed absence versus missing evidence |
| FR-19 | AC-19a, AC-19b, AC-19c, AC-19d | Ceiling rounding, holds, gated retries and settlement |
| FR-20 | AC-20a, AC-20b | Labeled keyword fallback or retriable dual outage |

Targets include deferred implementation tests. Executed checks are identified in the implementation report.

## Verification boundary

TG-008 owns threat model, auth and retention; TG-024–036 implement parser, durable jobs, cost ledger, retrieval and UI; TG-038 owns versioned taxonomy fixtures. TG-041/042 evaluate models and weights with labeled data; TG-047/050 measure indexes and load. FR-21, FR-22 and FR-23 remain deferred. Phase 1 reference checks establish deterministic examples only. PDFBox/POI safety, adversarial model behavior, real adapter parity, pgvector query plans, precision, recall, MRR, nDCG and latency are NOT_VERIFIED.

