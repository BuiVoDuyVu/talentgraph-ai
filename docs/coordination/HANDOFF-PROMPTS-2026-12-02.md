# TalentGraph AI — Tổng Kết Tiến Độ, Bàn Giao Codex & Prompt Tiếp Theo (`2026-12-02`)

- **Repository:** `F:\talentgraph-ai`
- **Product Owner:** Bùi Võ Duy Vũ
- **Chế độ vận hành:** `Full Autonomous Development — Final Acceptance Only` (nghiệm thu cuối cùng tại `TG-058`)
- **Định hướng hiện hành:** `CR-001` Master Project Update V2.0 — *Enterprise-oriented AI Recruitment MVP Prototype with Scalable Architecture, Responsible AI and Security by Design*
- **Ngân sách:** Trần cứng **`USD 100.00`** (`ADR-013`, Flyway `V7`), cảnh báo `25%/50%/75%/90%`, hard-stop `100%`. Chi phí đã phát sinh thực tế: **`USD 0.00`** (`AI_PROVIDER_MODE=mock`, `AI_PAID_DISPATCH_ENABLED=false`).
- **Tiến độ đã nghiệm thu kỹ thuật:** **`25/58` ACCEPTED** (`Phase 1: 10/10`, `Phase 2: 7/7`, `Phase 3: 5/5`, `Phase 4: 3/7` — **Milestone `M4.1` COMPLETE**).
- **Nhánh Git hiện tại:** `feature/TG-026-ai-provider-integration` (branched từ `f461038` — `TG-025 v0.2.0 ACCEPTED`).
- **Trạng thái Codex quota (theo `orchestrator.py status`):** `LIMITED` (`resetTime = 2026-12-07T00:49:00+07:00`), Windows Task `TalentGraph-Workflow` ở trạng thái `Ready`.

---

## 1. Bảng Tổng Kết Đã Hoàn Thành & Phân Quyền Triển Khai

### A. Các task đã ACCEPTED (`25/58` + `CR-001`)

| Phase / Nhóm | Task IDs | Commit | Người triển khai chính | Trạng thái & Cần Codex kiểm tra lại? |
|---|---|---|---|---|
| **Phase 1 — Planning & Design** | `TG-001`–`TG-010` (`10/10`) | `8938af6` (baseline) | PO + Antigravity + Codex + Figma `v0.2.0` | **ACCEPTED** (6 file Phase 1 đóng băng SHA-256 — **KHÔNG được sửa**) |
| **Phase 2 — Project Foundation** | `TG-011`–`TG-017` (`7/7`) | `8938af6` → `8de105a` | **Codex** (Antigravity review + Live Demo #1) | **ACCEPTED** (Codex đã tự làm — chỉ giữ regression xanh) |
| **Phase 3 — Core Recruitment** | `TG-018` (`Profiles, D2, Privacy, Admin`) | `925c6eb` | **Antigravity làm thay Codex (Option 2)** | **ACCEPTED** (Round 2 `REVIEW_PASS`) — **Codex check lại backend** |
| **Phase 3 — Core Recruitment** | `TG-019` (`Company & Job Management`) | `8893949` | **Antigravity làm thay Codex (Option 2)** | **ACCEPTED** (Round 2 `REVIEW_PASS`) — **Codex check lại backend** |
| **Phase 3 — Core Recruitment** | `TG-020` (`Saved Jobs & Applications`) | `a72e33a` | **Antigravity làm thay Codex (Option 2)** | **ACCEPTED** (Round 3 `REVIEW_PASS`) — **Codex check lại backend** |
| **Phase 3 — Core Recruitment** | `TG-021` (`Pipeline, Shortlist & Projection`) | `d6cf34f` | **Antigravity làm thay Codex (Option 2)** | **ACCEPTED** (Round 2 `REVIEW_PASS`) — **Codex check lại backend** |
| **Phase 3 — Core Recruitment** | `TG-022` (`Dashboards + Live Demo #2`) | `13d9ecd` | **Antigravity** (Frontend/UI + Live Demo #2) | **ACCEPTED** (Round 3 `REVIEW_PASS`, Demo #2 host-verified) |
| **Phase 4 (M4.1) — Resume Upload** | `TG-023` (`Upload, Private Storage, Revocation Journal, Cleanup`) | `75e951e` | **Antigravity làm thay Codex (Option 2)** | **ACCEPTED** (Round 2 `REVIEW_PASS`) — **Codex check lại backend/storage** |
| **Master Project Update V2.0** | `CR-001` (`USD 100 Cap, Flyway V7, Stage 1 CV Screening Spec`) | `fcd081c` | **Antigravity làm thay Codex (Option 2)** | **ACCEPTED** (`REVIEW_PASS`, `V1`–`V6` bất biến, `V7` forward-only) — **Codex check lại `V7` & config** |
| **Phase 4 (M4.1) — Stage 1 Gate** | `TG-024` (`Safe PDF/DOCX Parsing, Stage 1 Quality Gate, Owner-Scoped Dedup`) | `726059d` | **Antigravity làm thay Codex (Option 2)** | **ACCEPTED** (Round 3 `REVIEW_PASS`) — **Codex check lại parser/security/dedup** |
| **Phase 4 (M4.1) — Durable Worker** | `TG-025` (`Persistent Jobs, Screening Worker, Human Review Queue, C3/R1-R2/A2 UI`) | `f461038` | **Antigravity làm thay Codex (Option 2)** | **ACCEPTED** (Round 2 `REVIEW_PASS`) — **Codex check lại concurrency/locks/API** |

### B. Task đang triển khai dở (`IN_PROGRESS` — chưa commit)

| Task | Nhánh | Trạng thái chi tiết hiện tại |
|---|---|---|
| **`TG-026`** — *AI Provider Integration (Tiered Levels 0–3, Mock Default & Fail-Closed OpenAI Adapter)* | `feature/TG-026-ai-provider-integration` | Đã viết đầy đủ shared ports (`AiExecutionTier`, `ExtractionProviderPort`, `EmbeddingProviderPort`, `AiModelRouterPort`) và `aiusage` (`AiProviderProperties`, `AiCostEstimator`, `BudgetGateSnapshotReader`, `JdbcBudgetGateSnapshotReader`, `AiDispatchGate`, `MockExtractionProvider`, `MockEmbeddingProvider`, `OpenAiHttpProvider`, `TieredAiProviderGateway`) + unit tests + live PostgreSQL 18 IT. Đã qua **Round 1 independent adversarial review (`73d0f2f9`)** phát hiện `5 HIGH, 4 MEDIUM, 1 LOW` và **đã khắc phục toàn bộ 10/10 findings** (bao gồm `BoundedBodySubscriber` tránh lỗi JDK-8258397 timeout, tính worst-case token bound trên chính xác wire JSON kèm random nonce, chặn paid tariff `0`, chặn key lỗi format, giữ `costUncertain=true` cho oversized 5xx, chặn `prod,test` mixed profiles, fix `MockExtractionProvider` filename/`Go`/`maxOutputTokens`). **Còn lại:** chạy lại full live PostgreSQL 18 IT (`postgres-it`), chạy **Round 2 review (`REVIEW_PASS`)**, tạo `TG-026/REVIEW-REPORT.md` & `TG-026/verify.py`, cập nhật trackers (`26/58`), chạy Gitleaks và commit `TG-026`. |

---

## 2. Lộ Trình Còn Lại (`TG-026` → `TG-058`) & Phân Công Codex vs Antigravity

| Phase | Tasks còn lại | Trọng tâm công việc | Chủ sở hữu chính |
|---|---|---|---|
| **Phase 4 (M4.2)** | `TG-026` (hoàn tất) → `TG-029` + **Live Demo #3** | `TG-026` Provider Layer · `TG-027` Strict JSON & Quote-to-Code-Point Validator + `C4` Evidence Inspector UI · `TG-028` Skill Taxonomy `demo-1` & Normalization · `TG-029` Atomic `USD 100.00` Budget Ledger (`HELD→DISPATCHING→SETTLED/UNCERTAIN/RELEASED`) + `A4` Admin UI + **Live Phase 4 Demo #3** | **Codex:** Backend/AI Usage/Resumes (`TG-026`–`TG-029`)<br>**Antigravity:** Frontend `C4`/`A4`, Independent Reviews, Live Demo #3 |
| **Phase 5 (M5.1–M5.2)** | `TG-030` → `TG-036` + **Live MVP Demo #4** | Keyword FTS (`TG-030`), Versioned Embeddings (`TG-031`), pgvector Semantic Search (`TG-032`), Hybrid RRF + `KEYWORD_FALLBACK` (`TG-033`), Matching Engine (`TG-034`), Explainable Fit `UNKNOWN` vs `CONFIRMED_MISSING` (`TG-035`), Recommendations & Skill Gap + **Live MVP Demo #4** (`TG-036`) | **Codex:** Discovery/Search/Matching Backend<br>**Antigravity:** Search/Matching/Recommendation Frontend, Reviews, Live Demo #4 |
| **Phase 6 (M6.1–M6.2)** | `TG-037` → `TG-043` | 10k profiles / 1k jobs synthetic generator + 15-category CV screening eval dataset (`TG-037`), Taxonomy (`TG-038`), Labeled Eval Set (`TG-039`), Stage 1 (`FPR <= 1%` target + CI) & Stage 2 Metrics (`TG-040`), Baselines/Hybrid + Without-vs-With Quality Gate Ablation (`TG-041`), Weight Calibration & Fairness (`TG-042`), Reproducible Evaluation Report (`TG-043`) | **Codex:** Generators, Harnesses, Metrics & Experiments<br>**Antigravity:** Independent Audit, Report Synthesis & Acceptance |
| **Phase 7 (M7.1–M7.2)** | `TG-044` → `TG-051` | RabbitMQ/Retry/DLQ (`TG-044`), Transactional Outbox (`TG-045`), Redis Scoped Cache/Dedup (`TG-046`), DB & pgvector `EXPLAIN ANALYZE` (`TG-047`), **Security Hardening (`TG-048`: OWASP ASVS 5.0 L2, Gitleaks, Trivy, local OWASP ZAP, prompt-injection/file suites)**, `>=80%` Test Suite (`TG-049`), k6 100-VU Load Benchmarks (`TG-050`), Prometheus & Grafana (`TG-051`) | **Codex:** Backend Reliability/Caching/Security/k6/Observability<br>**Antigravity:** Adversarial Security Audits, Frontend Hardening & Verification |
| **Phase 8 (M8.1–M8.2)** | `TG-052` → `TG-058` | Prod Docker/TLS Nginx (`TG-052`), Budget-Constrained Demo + Supabase Free optional eval (`TG-053`, zero unapproved public deploy), CI/CD Backup/Restore/Rollback (`TG-054`), Enterprise Docs (`TG-055`), README & Demo (`TG-056`), CV Bullets (`TG-057`), Interview Prep & Final Audit (`TG-058` → tắt `TalentGraph-Workflow`, bàn giao `READY_FOR_FINAL_ACCEPTANCE` cho PO) | **Codex:** Infra/CI/CD/Backup Verification<br>**Antigravity:** Docs, Portfolio, Interview Handbook (Tiếng Việt + thuật ngữ EN) & Final Audit |

---

## 3. Prompt Mới Dành Cho CODEX (Copy-Paste Trực Tiếp Khi Codex Có Quota)

```text
Bạn là Codex — Backend, AI Pipeline, Database, Evaluation & Infrastructure Implementation Lead của dự án TalentGraph AI tại F:\talentgraph-ai.

BỐI CẢNH & NGUYÊN TẮC BẮT BUỘC:
1. Product Owner: Bùi Võ Duy Vũ. Chế độ: Full Autonomous Development — Final Acceptance Only (chỉ dừng tại TG-058 để PO nghiệm thu cuối cùng, trừ trường hợp phát sinh chi phí > USD 0 chưa duyệt, đổi kiến trúc lớn, push/merge lên main, hoặc public deploy).
2. Định hướng: CR-001 Master Project Update V2.0 (Enterprise-oriented AI Recruitment MVP Prototype with Scalable Architecture, Responsible AI and Security by Design). Thứ tự ưu tiên: Correctness/Security/Privacy > Product Quality > AI Accuracy/Explainability/Fairness > Reliability/Maintainability > Scalability/Performance > Cost Optimization > Speed.
3. Ngân sách & Chi phí: Trần cứng USD 100.00 (ADR-013, Flyway V7), chi phí đã ghi nhận hiện tại USD 0.00. GIỮ AI_PROVIDER_MODE=mock và AI_PAID_DISPATCH_ENABLED=false mặc định. KHÔNG tự chuyển sang OpenAI API key billing, chỉ dùng ChatGPT Plus auth.
4. Bất biến tuyệt đối: KHÔNG sửa 6 file Phase 1 đã đóng băng SHA-256 (ADRS.md, DATABASE-DESIGN.md, API-CONTRACT.md, AI-PIPELINE-DESIGN.md, SECURITY-PRIVACY-DESIGN.md, UI-UX-SPEC.md), KHÔNG sửa Flyway V1–V7 đã apply, giữ nguyên 58 task IDs (TG-001..TG-058), giữ kiến trúc Modular Monolith 7 module DAG không vòng tròn (aiusage -> []).
5. Đọc trước khi thay đổi bất kỳ file nào:
   - F:\talentgraph-ai\AGENTS.md
   - F:\talentgraph-ai\docs\coordination\WORKFLOW-STATUS.md
   - F:\talentgraph-ai\docs\coordination\HANDOFF-PROMPTS-2026-12-02.md
   - F:\talentgraph-ai\docs\TASK-BOARD.md
   - F:\talentgraph-ai\docs\change-requests\CR-001-MASTER-UPDATE-V2.0.md

PHẦN 1 — KIỂM TRA LẠI (CROSS-CHECK & AUDIT) CÁC PHẦN ANTIGRAVITY ĐÃ LÀM THAY BẠN TRONG THỜI GIAN BẠN HẾT QUOTA:
Trong thời gian bạn nghỉ cooldown hàng tuần, theo ủy quyền Option 2 của PO, Antigravity đã triển khai thay bạn các task sau (đều đã qua independent adversarial review và live PostgreSQL 18 IT, nhưng BẮT BUỘC bạn kiểm tra kỹ lại với tư cách Backend Owner):
- TG-018 (925c6eb): Profiles, D2 provenance, privacy, opt-out & admin controls.
- TG-019 (8893949): Company & Job Management, moderation & public directory.
- TG-020 (a72e33a): Saved Jobs & idempotent Job Applications.
- TG-021 (d6cf34f): Recruitment Pipeline, manual shortlist & eligible projection.
- TG-023 (75e951e): Resume Upload, Private Object Storage, HMAC Revocation Journal & Cleanup Receipts.
- CR-001 (fcd081c): Flyway V7__budget_v2_and_cv_screening.sql, AiBudgetProperties (USD 100 cap + 25/50/75/90/100% alerts), V2.0 docs/diagrams.
- TG-024 (726059d): Safe Java PDF/DOCX Parser (PDFBox/POI security, zip-bomb/XXE/3-color active-content DFS), Stage 1 CV Quality Gate, Unicode normalization, PII/secret redaction & owner-scoped exact/SimHash64 duplicate detection.
- TG-025 (f461038): Persistent Processing Jobs (120s DB lease, unsigned-UUID reclaim, SHA-256 backoff, generation++ fence, per-profile publish advisory lock), Stage 1 Screening Worker, Human Review Queue (`FOR NO KEY UPDATE`), 5 V2.0 endpoints.
- TG-026 (nhánh hiện tại feature/TG-026-ai-provider-integration, CHƯA COMMIT): Tiered AI Provider Integration (Levels 0–3, MockExtractionProvider, MockEmbeddingProvider, AiDispatchGate, AiCostEstimator, OpenAiHttpProvider với BoundedBodySubscriber & per-request nonce) — đã sửa toàn bộ 10 findings từ Round 1 review.

Yêu cầu cho Phần 1:
1. Kiểm tra git status, git diff, chạy đầy đủ Maven unit tests (`mvn.cmd -o -B test`) và full live PostgreSQL 18 IT (`mvn.cmd -o -B test '-Dgroups=postgres-it' '-Dtest.excludedGroups='` với biến `POSTGRES_*` map sang `TG_TEST_*` từ `.env` — KHÔNG in secrets).
2. Review kỹ backend của TG-018..TG-025, CR-001 (Flyway V7) và TG-026 WIP về: SQL injection, concurrency/deadlock order (TG-005), fail-closed security/privacy, D1/D2 cleanup completeness, acyclic 7-module DAG, và compliance với TG-005/TG-006/TG-007/TG-008/ADR-013..016.
3. Ghi rõ kết quả cross-check (đồng ý hay phát hiện defect mới cần fix) vào `docs/coordination/tasks/TG-026/CODEX-AUDIT-NOTES.md` (hoặc sửa trực tiếp nếu phát hiện lỗi thực sự trên TG-026 / tạo fix commit rõ ràng kèm regression test).

PHẦN 2 — TIẾP NHẬN QUYỀN TRIỂN KHAI BACKEND/PIPELINE TỪ TG-026 ĐẾN TG-058:
1. Nếu TG-026 chưa commit/accepted: hoàn tất kiểm thử unit + live PostgreSQL 18 IT, cập nhật `TG-026/IMPLEMENTATION-REPORT.md`, và bàn giao cho Antigravity chạy Round 2 independent review (`REVIEW_PASS`), nghiệm thu kỹ thuật `26/58`, rồi commit nhánh `feature/TG-026-ai-provider-integration`.
2. Sau TG-026, bạn chủ trì triển khai backend/AI pipeline/evaluation/infra/security theo đúng tuần tự từng task (1 task = 1 nhánh `feature/TG-0XX-<slug>`, kiểm thử thật, bàn giao Antigravity làm Frontend UI + independent adversarial review + Live Demos):
   - Phase 4 (M4.2): TG-027 (Stage 2 strict JSON validator, quote-to-code-point offset resolver, `GET /resumes/{id}/extraction`, nối `Stage2ExtractionHook`) → TG-028 (Skill Taxonomy `demo-1` & normalization) → TG-029 (Atomic USD 100.00 AI Usage Ledger `project_budget -> budget_envelope -> cost_entry` & `/admin/ai-usage*`, `/admin/processing-jobs`, `/admin/cleanups`; phối hợp Antigravity làm C4/A4 UI & Live Demo #3).
   - Phase 5 (M5.1–M5.2): TG-030 (Keyword FTS) → TG-031 (Versioned Embeddings) → TG-032 (pgvector Semantic Search) → TG-033 (Hybrid RRF + `KEYWORD_FALLBACK`) → TG-034 (Matching Engine) → TG-035 (Explainable Fit `UNKNOWN` vs `CONFIRMED_MISSING`) → TG-036 (Recommendations & Skill Gap; phối hợp Antigravity làm Frontend & Live Demo #4).
   - Phase 6 (M6.1–M6.2): TG-037 → TG-043 (10k/1k synthetic generator + 15-category CV screening dataset, calibration vs held-out split, Stage 1 `FPR <= 1%` target & Stage 2 metrics, Without-vs-With Quality Gate ablation, fairness & evaluation report).
   - Phase 7 (M7.1–M7.2): TG-044 → TG-051 (RabbitMQ/DLQ, Transactional Outbox, Redis scoped cache/dedup, DB/vector `EXPLAIN ANALYZE`, TG-048 Security Hardening ASVS 5.0 L2 / Gitleaks / Trivy / local OWASP ZAP, `>=80%` coverage, k6 100-VU benchmarks, Prometheus/Grafana).
   - Phase 8 (M8.1–M8.2): TG-052 → TG-058 (Prod Docker/TLS Nginx, Budget-Constrained Demo + optional Supabase Free eval without unapproved public deploy, CI/CD backup/restore/rollback, phối hợp Antigravity hoàn tất docs/portfolio/interview prep & Final Audit tại TG-058).

Lệnh chạy kiểm thử chuẩn trên máy Windows local này:
- `$env:JAVA_HOME='C:\Users\Hi\.jdk\jdk-21.0.13+9'; $env:Path="$env:JAVA_HOME\bin;$env:Path"`
- Unit tests: `mvn.cmd -o -B test` (KHÔNG pipe `2>&1 | Select-Object` trong PS 5.1)
- Live PostgreSQL 18 IT: đọc silent `F:\talentgraph-ai\.env`, map `TG_TEST_DB_URL=jdbc:postgresql://localhost:5432/talentgraph_test`, `TG_TEST_APP_USER=$env:POSTGRES_USER`, `TG_TEST_APP_PASSWORD=$env:POSTGRES_PASSWORD`, `TG_TEST_MIGRATOR_USER=$env:POSTGRES_ADMIN_USER`, `TG_TEST_MIGRATOR_PASSWORD=$env:POSTGRES_ADMIN_PASSWORD`, rồi chạy `mvn.cmd -o -B test '-Dgroups=postgres-it' '-Dtest.excludedGroups='`.
- Python tests: luôn dùng `python -B` để không tạo `__pycache__`.
- Secret scan: chạy `gitleaks protect --staged` (0 leaks) trước mọi commit.

Bắt đầu ngay từ Phần 1 (kiểm tra trạng thái repo, kiểm tra chéo các phần Antigravity làm thay, và xác minh `TG-026`) và báo cáo ngắn gọn bằng tiếng Việt theo cấu trúc Completed / Working / Needs human decision / Next action.
```

---

## 4. Prompt Mới Dành Cho ANTIGRAVITY (Copy-Paste Để Mở Phiên Mới Gọn Sạch)

```text
Tiếp tục dự án TalentGraph AI tại F:\talentgraph-ai ở chế độ Full Autonomous Development — Final Acceptance Only (Product Owner: Bùi Võ Duy Vũ; chỉ dừng ở TG-058 để PO nghiệm thu cuối cùng).

TRẠNG THÁI CHECKPOINT HIỆN TẠI (2026-12-02):
- Đọc trước:
  1. F:\talentgraph-ai\docs\coordination\HANDOFF-PROMPTS-2026-12-02.md
  2. F:\talentgraph-ai\docs\coordination\WORKFLOW-STATUS.md
  3. F:\talentgraph-ai\docs\TASK-BOARD.md
  4. F:\talentgraph-ai\docs\coordination\tasks\TG-026\TASK-BRIEF.md
  5. F:\talentgraph-ai\docs\coordination\tasks\TG-026\IMPLEMENTATION-REPORT.md
- Tiến độ đã nghiệm thu: 25/58 ACCEPTED (Phase 1 10/10, Phase 2 7/7, Phase 3 5/5, Phase 4 3/7 — Milestone M4.1 COMPLETE, latest accepted commit f461038 = TG-025 v0.2.0; CR-001 V2.0 tại fcd081c). Chi phí đã phát sinh: USD 0.00 / trần USD 100.00 (ADR-013, Flyway V7, mock default, paid dispatch disabled).
- Nhánh hiện tại: feature/TG-026-ai-provider-integration (uncommitted). Toàn bộ 10 findings (5 HIGH, 4 MEDIUM, 1 LOW) của Round 1 adversarial review (73d0f2f9) đã được khắc phục trong code và unit tests.

NHIỆM VỤ NGAY LẬP TỨC:
1. Kiểm tra trạng thái Codex (`python -B scripts/automation/orchestrator.py status`):
   - Nếu Codex đã có quota / có báo cáo audit mới (`TG-026/CODEX-AUDIT-NOTES.md` hoặc commit của Codex): phối hợp ngay — trao lại quyền triển khai Backend/Pipeline/Eval/Infra cho Codex, Antigravity tập trung vai trò chính là Frontend/UI (Figma v0.2.0), Independent Adversarial Review, Live Browser Demos (#3, #4), Documentation & Technical Acceptance.
   - Nếu Codex vẫn đang cooldown (`LIMITED` tới 2026-12-07T00:49:00+07:00): tiếp tục quyền triển khai tạm thời Option 2 của PO (không để dự án đứng yên, không chuyển Codex sang API key trả phí), dùng subagent `research` độc lập cho mỗi vòng adversarial review.
2. Hoàn tất và nghiệm thu TG-026 (26/58):
   - Chạy full Maven unit tests (`mvn.cmd -o -B test`), full live PostgreSQL 18 IT (`postgres-it`, map `POSTGRES_*` -> `TG_TEST_*` từ `.env` không in secrets), Vitest (`npm test` + `tsc --noEmit`).
   - Cập nhật `TG-026/IMPLEMENTATION-REPORT.md` với toàn bộ 10 remediations, gửi isolated read-only `research` subagent review Round 2 cho tới khi đạt `REVIEW_PASS` (`0` open findings).
   - Tạo `TG-026/REVIEW-REPORT.md`, `TG-026/verify.py`, đồng bộ lại header `docs/TASK-BOARD.md` (sửa snapshot header đang ghi cũ 23/58 lên 26/58), `WORKFLOW-STATUS.md`, `ACCEPTANCE-LOG.md`, `BUDGET-TRACKER.md`, `PROJECT-CONTEXT.md`, chạy `verify.py` + `python -B scripts/automation/test_scheduler.py` + `gitleaks protect --staged` (`0` leaks), và commit TG-026.
3. Tự động tiến tiếp theo đúng roadmap TG-027 → TG-058:
   - Hoàn tất Phase 4 (M4.2): TG-027 (Structured Outputs Validator + Quote-to-Code-Point Resolver + `GET /resumes/{id}/extraction` + `Stage2ExtractionHook` + Figma `C4` Evidence Inspector UI) → TG-028 (Skill Taxonomy `demo-1` & Normalization) → TG-029 (Atomic USD 100.00 AI Usage Ledger + `A4` UI + Live Phase 4 Demo #3 qua disposable Docker Compose + `browser` subagent xác minh bằng `BROWSER_HOST_FACTS`).
   - Tiếp tục Phase 5 (TG-030..TG-036 + Live MVP Demo #4), Phase 6 (TG-037..TG-043), Phase 7 (TG-044..TG-051, bao gồm TG-048 Security Hardening ASVS 5.0 L2 / Gitleaks / Trivy / local OWASP ZAP), và Phase 8 (TG-052..TG-058, dừng tại TG-058, tắt `TalentGraph-Workflow`, bàn giao `READY_FOR_FINAL_ACCEPTANCE` cho PO).

RÀNG BUỘC CỨNG:
- Không sửa 6 file Phase 1 đóng băng SHA-256, không sửa Flyway V1–V7 đã apply, giữ 58 task IDs, giữ Figma v0.2.0.
- Chi phí phát sinh USD 0.00 trừ khi có phê duyệt chi tiêu cụ thể từ PO.
- Không push/merge lên main và không public deploy nếu chưa có duyệt của PO.
- Trả lời người dùng bằng tiếng Việt ngắn gọn, có link file `file:///` và tóm tắt Completed / Working / Needs human decision / Next action ở mỗi cột mốc.
```
