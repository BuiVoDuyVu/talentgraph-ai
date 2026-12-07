# TalentGraph AI — Báo cáo Tổng hợp Tình hình Dự án (Status Snapshot)

- **Thời điểm cập nhật:** `2026-12-01 02:08 +07:00` (`2026-11-30T19:08Z`)
- **Workspace local:** `F:\talentgraph-ai`
- **Product Owner:** Bùi Võ Duy Vũ
- **Mô hình phối hợp:**
  - **Antigravity:** Technical Lead, tác giả `TASK-BRIEF.md`, Independent Reviewer (`REVIEW-REPORT.md`), Release Manager cho thao tác local Git (khi sandbox Codex mount `.git` ở chế độ read-only).
  - **Codex:** Senior Software Engineer & Execution Agent (triển khai mã nguồn, tài liệu chính thức, test, báo cáo `IMPLEMENTATION-REPORT.md`).
- **Chế độ vận hành:** `Full Autonomous Development — Final Acceptance Only` (ủy quyền triển khai tự động trong phạm vi 58 task đến `TG-058`; Product Owner giữ quyền nghiệm thu cuối cùng tại `TG-058` và các cổng ngoại lệ: chi tiêu `> USD 0`, thay đổi kiến trúc/phạm vi lớn, cài đặt hệ thống/quyền đặc biệt, xóa không thể hoàn tác, push/merge/deploy ra ngoài).
- **Tiến độ tổng thể:** **`13/58` task `ACCEPTED`** (Phase 1: **`10/10` COMPLETE**, Phase 2: **`3/7`**, đang thực hiện **`TG-014`**).
- **Ngân sách & Chi phí:** **`USD 0.00` đã chi / Trần trọn đời `USD 10.00`** (còn lại `USD 10.00`; mọi cấu hình AI mặc định ở chế độ `mock`, `AI_PAID_DISPATCH_ENABLED=false`, không gọi paid API).
- **Dữ liệu:** 100% synthetic fixtures (cấm tuyệt đối CV thật và thông tin định danh cá nhân thật).

---

## 1. Bảng tiến độ 8 Phase / 58 Task

### Phase 1 — Product Planning & System Design (`10/10 ACCEPTED` — ĐÃ HOÀN TẤT, KHÔNG LÀM LẠI)

| ID | Task | Trạng thái | Phiên bản / Bằng chứng đóng băng (SHA-256) |
|---|---|---|---|
| `TG-001` | PRD & Scope | `ACCEPTED` | `v0.3.0` (`docs/product/PRD.md`, `MVP-SCOPE.md`, `PRODUCT-ROADMAP.md`, `BUDGET-POLICY.md`; bảo lưu lịch sử `v0.2.0`) |
| `TG-002` | SRS & User Stories | `ACCEPTED` | `v0.2.0` (23 FR, 10 NFR, 23 stories, 46 scenarios; FR-21..23 deferred) |
| `TG-003` | Business Rules & Use Cases | `ACCEPTED` | `v0.1.1` (15 contracts, 3 state tables, permission matrix, traceability) |
| `TG-004` | System Architecture | `ACCEPTED` | `v0.1.0` (`docs/architecture/SYSTEM-ARCHITECTURE.md` — Modular Monolith 7 feature modules) |
| `TG-005` | Database Design & ERD | `ACCEPTED` | `v0.2.0` — 21 entities, 26 FK edges, D1/D2 confirmed (`docs/architecture/DATABASE-DESIGN.md`, SHA-256 `915ac48220183d6f56d9ceaeb5185fe4ec877c1317f82a062e149c2a9c59f378`) |
| `TG-006` | API Contract | `ACCEPTED` | `v0.2.0` — 65 HTTP routes, A1 scoped non-disclosure, A2 deferred raw CV download (`docs/api/API-CONTRACT.md`, SHA-256 `d1cf57a304cc0b259bf9fb71128278df1c5dde63284ac1aa09ea5ca4db684ebc`) |
| `TG-007` | AI Pipeline Design | `ACCEPTED` | `v0.2.0` — 1536-dim embedding experiment gate, structured schema & evidence (`docs/architecture/AI-PIPELINE-DESIGN.md`, SHA-256 `89aa690fd0a6455b3bab710044c7a77fb8e7d9fd78e180f7efc791d34259612b`) |
| `TG-008` | Security & Privacy Design | `ACCEPTED` | `v0.2.0` — Ed25519 JWT, rotating HttpOnly refresh cookies, Argon2id, HMAC synthetic admission, `audit_event` INSERT-only + `audit_event_redacted` (`security_invoker=false`), `revocation_cursor` (`docs/security/SECURITY-PRIVACY-DESIGN.md`, SHA-256 `ddd262ce94d2232dd361478f33c255725d623b36993a6b9ac31aa1a92ed0d607`) |
| `TG-009` | ADRs | `ACCEPTED` | `v0.1.0` — `ADR-001`..`ADR-012` (`docs/architecture/ADRS.md`, SHA-256 `55cc85b87c59225d51482117858a6f14787975b98e1a03d4d308c0db12ceade6`) |
| `TG-010` | UI/UX with Figma | `ACCEPTED` | Premium Redesign `v0.2.0` Figma (`V2Qeu649wv6g7A5oOWXCvH`) được PO phê duyệt + `v0.1.0` spec 26 màn hình, 35 semantic tokens (`docs/design/UI-UX-SPEC.md`, SHA-256 `88ef20bfb50185947c9422ed005386b9dd686b2c579849da520ddacda1f54813`) |

### Phase 2 — Project Foundation (`3/7 ACCEPTED`, `1 IN_PROGRESS`)

| ID | Task | Trạng thái | Chi tiết thực tế |
|---|---|---|---|
| `TG-011` | Repository & `AGENTS.md` | `ACCEPTED` | Local Git init (0 remotes, identity `TalentGraph AI Local`), commits `8938af6` & `cca9121` trên `main`. |
| `TG-012` | Spring Boot Setup | `ACCEPTED` | Commit `ffbb5a2` trên `feature/TG-012-spring-boot-setup`. Java 21, Spring Boot 3.5.16 Modular Monolith 7 packages (`identity`, `profiles`, `recruitment`, `resumes`, `discovery`, `administration`, `aiusage`, cộng `shared`), `/api/v1/health`, `/api/v1/ready`, error contract, security headers, CORS, mock AI budget config. `18/18` tests `PASS` + 5 live JAR probes `PASS`. |
| `TG-013` | React Setup | `ACCEPTED` | Commits `efb0828` & `5ebc0b9` trên `feature/TG-013-react-setup`. React + TypeScript + Vite + Tailwind CSS, khớp `35/35` semantic tokens Figma `v0.2.0`, Midnight Navy sidebar, role routes (`/`, `/candidate`, `/recruiter`, `/admin`, `/jobs/:id`), typed API client, live health widget. Build + `28/28` Vitest + live browser QA (`1440x960` & `390x844`, `GET /api/v1/health` 200, `0` console/page errors) `PASS`. |
| **`TG-014`** | **PostgreSQL, `pgvector` & Flyway** | **`IN_PROGRESS`** | Nhánh `feature/TG-014-postgres-pgvector-flyway`, brief `v1.2.0` (Phương án 2: dùng PostgreSQL 18.0 local + `pgvector`). Chờ Codex hồi quota lúc `03:30 +07:00` để sinh mã + migration `V1`–`V6`, và cần cài `pgvector` vào PostgreSQL 18 để chạy cổng kiểm thử sống `PostgresSchemaAndFlywayIT`. |
| `TG-015` | Docker Compose | `PLANNED` | Dự kiến cài/cấu hình Docker Compose (hoãn từ `TG-014` theo Phương án 2). |
| `TG-016` | Authentication & RBAC | `PLANNED` | Ed25519 JWT, rotating refresh cookies, Argon2id, RBAC/ownership negative tests. |
| `TG-017` | CI Pipeline | `PLANNED` | GitHub Actions CI + Intermediate Technical Demo #1 (có evidence/screenshot). |

### Phase 3 đến Phase 8 (`PLANNED` — `TG-018` đến `TG-058`)

- **Phase 3 (`TG-018`–`TG-022` — Core Recruitment Platform):** Profiles, Company/Job Management, Applications, Recruitment Pipeline, Dashboards + Demo #2 (`TG-022`).
- **Phase 4 (`TG-023`–`TG-029` — Resume Processing & AI):** Private Upload/Storage, PDF/DOCX Parsing, Persistent Processing Jobs, AI Provider Interface (mock default), Structured Outputs & Validation, Skill Normalization, AI Usage Tracking + Demo #3 (`TG-029`).
- **Phase 5 (`TG-030`–`TG-036` — Search & Recommendation — MVP Gate):** Keyword FTS, Embeddings, Semantic (`pgvector`), Hybrid & RRF, Matching Engine, Explainable Score, Job Recommendation & Skill Gap + Demo #4 (`TG-036`).
- **Phase 6 (`TG-037`–`TG-043` — Data Engineering & Evaluation):** Synthetic Data Generator (10,000 profiles / 1,000 jobs), Skill Taxonomy, Labeled Eval Dataset, Precision/Recall/MRR/nDCG, Ranking/Model Experiments, Weight Calibration & Fairness, Evaluation Report.
- **Phase 7 (`TG-044`–`TG-051` — Performance, Reliability & Security):** RabbitMQ/Retry/DLQ, Transactional Outbox, Redis & Embedding Dedup, DB/Vector Index Optimization (`TG-047`), **Security Hardening (`TG-048` — đã bổ sung Gitleaks, Trivy, OWASP ZAP)**, Automated Test Suite, Load Testing/k6, Prometheus & Grafana.
- **Phase 8 (`TG-052`–`TG-058` — Production Deployment & Portfolio — Final Acceptance Gate):** Production Docker & Nginx (`TG-052`), **Budget-Constrained Demo Deployment (`TG-053` — đã bổ sung đánh giá phương án Cloud Supabase Free Plan)**, CI/CD & Backup/Rollback (`TG-054`), Technical Docs, README & Demo Video, CV Bullet Points, Interview Preparation & Final Acceptance (`TG-058`).

---

## 2. Kiến trúc & Mã nguồn hiện có trong Workspace

- **Kiến trúc bất biến:** Spring Boot Java 21 **Modular Monolith** (1 deployable backend với 7 feature packages độc lập quyền ghi, giao tiếp qua PostgreSQL transaction chung khi cần), React + TypeScript SPA giao tiếp duy nhất qua `/api/v1/**`, PostgreSQL cho transactional + FTS (`tsvector`) + `pgvector` (`vector(1536)`), private object storage qua cổng `StorageService`, AI provider qua cổng có hard budget guard `USD 10` và mock default.
- **Backend hiện có (`backend/src/`):**
  - 7 feature packages (`administration`, `aiusage`, `discovery`, `identity`, `profiles`, `recruitment`, `resumes`) + `shared` (`ApiErrorCode`, `ApiErrorResponse`, `ApiException`, `GlobalExceptionHandler`, `AppProperties`, `JacksonConfig`, `TimeConfig`, `ReadinessIndicator`, `ReadinessService`, `CorrelationIdFilter`, `CorsConfig`, `SecurityHeadersFilter`) + `AiBudgetProperties` + `HealthController`.
  - 5 test classes (`18` unit/MockMvc tests đã pass ở `TG-012`).
- **Frontend hiện có (`frontend/src/`):**
  - `styles/tokens.css` (35 semantic tokens Figma `v0.2.0`), `styles/app.css`, `layout/AppShell.tsx`, `layout/HealthStatusWidget.tsx`, `routes/WorkspaceRoutes.tsx`, `lib/api/` (`index.ts`, `types.ts`), và UI primitives (`AlertBanner`, `Button`, `Card`, `ProvenanceChip`, `StatusBadge`, `TechnicalDetailsDrawer`).
  - 5 test suites (`28` Vitest tests đã pass ở `TG-013`).

---

## 3. Trạng thái Git, Branches & Worktrees

- **Worktree:** 1 worktree duy nhất tại `F:/talentgraph-ai` (HEAD `5ebc0b9`).
- **Remotes:** `0` (chỉ local Git, không push/không dùng lệnh Git phá hủy).
- **Branches local:**
  - `main` → `cca9121` (`TG-011`)
  - `feature/TG-012-spring-boot-setup` → `ffbb5a2` (`TG-012`)
  - `feature/TG-013-react-setup` → `5ebc0b9` (`TG-013`)
  - `* feature/TG-014-postgres-pgvector-flyway` → `5ebc0b9` (nhánh đang checkout)
- **Thay đổi chưa commit hiện tại (`git status`):**
  - `M docs/TASK-BOARD.md` — sửa dòng 69 (`TG-014`) về token chuẩn `IN_PROGRESS` để khắc phục lỗi `Incomplete board` của scheduler.
  - `M docs/DECISION-LOG.md` — bổ sung 4 quyết định được PO phê duyệt ngày `2026-12-01`.
  - `M docs/coordination/tasks/TG-014/TASK-BRIEF.md` — bản `v1.2.0` (Phương án 2 local PostgreSQL 18 + `pgvector`, đồng bộ 100% 21 entities & 26 FK edges của `TG-005`).
  - `M scripts/automation/Install-Scheduler.ps1` — đổi tác vụ Windows sang `pythonw.exe` chạy ẩn cửa sổ.
  - `?? docs/coordination/tasks/TG-048/TASK-BRIEF.md` — bản phác thảo chuẩn bị Phase 7 (Gitleaks, Trivy, OWASP ZAP).
  - `?? docs/coordination/tasks/TG-053/TASK-BRIEF.md` — bản phác thảo chuẩn bị Cloud option với đánh giá đầy đủ 9 hạng mục Supabase Free Plan.
  - `?? docs/PROJECT-STATUS-SNAPSHOT.md` — chính file tổng hợp này.
- **Kiểm tra toàn vẹn tài liệu (chạy lúc `02:00 +07:00`):** `10/10` frozen SHA-256 baselines `PASS`, `58/58` dòng `TASK-BOARD.md` `PASS`, `361` liên kết/anchor Markdown `PASS`, `0` secret hay email ngoài chuẩn.

---

## 4. Chi tiết Task đang làm dở (`TG-014`) & Trạng thái Môi trường

- **Quyết định Phương án 2 (`2026-12-01 01:12 +07:00`):** Dùng **PostgreSQL 18.0** có sẵn trên Windows (`localhost:5432`, dịch vụ `postgresql-x64-18` đang `Running / Automatic`) kết hợp extension **`pgvector`** cho `TG-014`; tạm hoãn Docker Desktop đến `TG-015` (máy hiện chưa cài `docker`, WSL chưa có distro).
- **Đồng bộ schema đã chốt (`TASK-BRIEF.md v1.2.0`):** Trước khi chạm quota lúc `01:21`, Codex phát hiện chênh lệch tên bảng/cột giữa bản nháp `v1.1.0` và `TG-005` (`saved_job.profile_id`, `application.submission_intent_digest` cho phép `NULL` khi purge theo `D1`). Antigravity đã đối chiếu trực tiếp `DATABASE-DESIGN.md` (`TG-005 v0.2.0`) và chốt `v1.2.0` khớp nguyên văn **21 thực thể + 26 FK `TG-005`** + **`audit_event_redacted` (`security_invoker=false`)** + **`revocation_cursor` (`TG-008`)**.
- **Phạm vi Codex sẽ triển khai cho `TG-014`:**
  1. `backend/pom.xml`: thêm `spring-boot-starter-jdbc`, `spring-boot-starter-data-jpa`, `org.postgresql:postgresql` (đã có cache `42.7.14` trong `~/.m2`), `flyway-core`, `flyway-database-postgresql` (không đòi Docker/Testcontainers).
  2. Flyway SQL migrations `V1__extensions.sql` .. `V6__indexes.sql` (chưa tạo HNSW/IVFFlat ANN index — để dành `TG-047`).
  3. `DatabaseReadinessIndicator` (`SELECT 1` + kiểm tra `pg_extension` có `vector`, fail-closed không lộ credential/URL).
  4. `scripts/db/init-local-postgres.sql` (chỉ dùng mật khẩu placeholder `CHANGE_ME_LOCAL_*` tạo role `talentgraph_migrator`, `talentgraph_app` và DB `talentgraph_local`, `talentgraph_test`).
  5. `DatabaseReadinessIndicatorTest` (chạy không cần DB trong `mvn.cmd -o test`) + `PostgresSchemaAndFlywayIT` (`@Tag("postgres-it")`, chạy kiểm thử sống với PostgreSQL 18 + `pgvector`).
  6. `docs/coordination/tasks/TG-014/verify.py`, `IMPLEMENTATION-REPORT.md`, và cập nhật tài liệu quản lý/phỏng vấn.
- **Điều kiện cần để qua cổng sống `TG-014` (Blocker quyền hệ điều hành):**
  - `C:\Program Files\PostgreSQL\18\` hiện **chưa có** `lib\vector.dll` và `share\extension\vector.control` / `vector--*.sql`.
  - Shell của agent chạy **không có quyền Administrator (`IsAdmin = False`)**, thư mục `C:\Program Files\PostgreSQL\18\lib` chỉ cho phép `BUILTIN\Administrators` ghi, và Visual Studio 2022 trên máy chưa có bộ công cụ C++ (`vcvars64.bat`).
  - Do đó Product Owner cần cài/chép `pgvector` tương thích PostgreSQL 18.0 bằng quyền **Administrator** (từ bản build `pgvector/pgvector` bằng VS C++ Build Tools hoặc gói binary Windows PG 18 được tin cậy), sau đó chạy `scripts/db/init-local-postgres.sql` và điền cấu hình local vào `.env` (gitignored). `TG-014` **sẽ không bỏ qua quality gate** — chỉ đạt `REVIEW_PASS` sau khi `PostgresSchemaAndFlywayIT` chạy sống `exit 0`.

---

## 5. Trạng thái Phiên điều phối, Quota & Scheduler `TalentGraph-Workflow`

- **Phiên điều phối duy nhất (Single Coordinator):**
  - Phiên Antigravity Technical Lead gốc **`590099fb-b067-4a55-b312-fd4e3fa86586`** vẫn hoạt động và đang giữ timer đánh thức tự động duy nhất **`task-906`** đặt cho **`2026-12-01 03:30:00 +07:00`**.
  - Phiên kiểm tra/hỗ trợ `89ccdf07-ce83-4305-9d68-81da02225df5` không đặt thêm timer song song và không gọi trùng Codex.
- **Quota & Tiến trình Codex:**
  - **Codex CLI `0.172.0`** (`Logged in using ChatGPT`), `0` tiến trình `codex exec` đang chạy (`codexExecDetected = false`).
  - Lượt `task-898` lúc `01:21:41 +07:00` chạm giới hạn sử dụng ChatGPT (`try again at 3:25 AM`).
  - `CODEX-CHECKPOINT.json`: `quotaStatus = LIMITED`, `resetTime = 2026-12-01T03:25:00+07:00`, `nextRunTime = 2026-11-30T20:30:00+00:00` (`03:30:00 +07:00`), `retryCount = 1`, `inFlight = false`.
  - **Antigravity:** `quotaStatus = AVAILABLE`, `retryCount = 0`.
  - **Lưu ý kỹ thuật từ log `task-898`:** `codex-windows-sandbox-setup.exe` bị thiếu tại đường dẫn vendor (`os error 3`), khiến `exec_command` của Codex tự chuyển sang `mcp: node_repl/js` (không chặn hẳn nhưng cần theo dõi).
- **Scheduler Windows `TalentGraph-Workflow` sau khi restart máy (`01:14:16 +07:00`):**
  - **Trước khi sửa:** Windows Task Scheduler tự chạy đúng chu kỳ 2 phút sau reboot (`01:19:09`, `01:21:09`, `01:23:09`, `01:25:09`), nhưng thất bại `LastTaskResult = 1` vì `TASK-BOARD.md` dòng 69 chứa câu văn dài thay vì token đơn, gây `ValueError: Incomplete board` trước khi gọi `observe_host()`.
  - **Sau khi sửa (`TASK-BOARD.md#L69 = IN_PROGRESS` + `orchestrator.py resume`, giữ `launcher = external`):**
    - Lượt `01:59:09 +07:00`: **`LastTaskResult = 0`**, ghi `HOST_SAMPLE boot=2026-11-30T18:14:16.5000000Z internet=True`.
    - Các lượt `02:01:09` .. `02:07:09 +07:00`: liên tục **`LastTaskResult = 0`**, `NumberOfMissedRuns = 0`, `mode = RUNNING`, `lastOutcome = EXTERNAL_WRITER`, `taskId = TG-014`, `progress = 13/58`, `online = true`.
    - `python -I -B scripts/automation/test_scheduler.py`: **`PASS (exit 0)`**.
    - Bằng chứng đầy đủ được lưu tại `docs/coordination/automation/REBOOT-RECOVERY-EVIDENCE-2026-12-01.json` (gitignored).

---

## 6. Các quyết định mới đã phê duyệt ngày `2026-12-01`

Đã ghi vào `docs/DECISION-LOG.md` và hai brief chuẩn bị trước (`TG-048`, `TG-053`), giữ nguyên 58 task ID, kiến trúc Modular Monolith, thiết kế Figma `v0.2.0` và trần ngân sách `USD 10`:

### A. Phương án Cloud **Supabase Free Plan** tại `TG-053` (`docs/coordination/tasks/TG-053/TASK-BRIEF.md`)
- **Vai trò:** Chỉ là phương án Cloud tùy chọn ở `TG-053` cho **Managed PostgreSQL, `pgvector` và Private Object Storage** — **không thay thế DB local**, không tự ý upload dữ liệu lên Cloud, chỉ dùng dữ liệu synthetic.
- **Tóm tắt đánh giá 9 hạng mục:**
  1. **PostgreSQL & `pgvector`:** Supabase cài `vector` ở schema `extensions` (không phải `public`) → giữ DDL tương thích PG 15–18 và đặt `search_path = public, extensions`.
  2. **Flyway:** Cấm chạy qua Supavisor Transaction Mode (`6543`); bắt buộc dùng **Supavisor Session Mode (`5432`, IPv4 `USD 0`)** hoặc Direct (`5432`, IPv6) với user `<role>.<project-ref>`.
  3. **JDBC Pooling & TLS:** Bắt buộc TLS (`sslmode=verify-full` hoặc `require`); dùng Session Mode (`5432`) + HikariCP nhỏ (`max=5`) để vừa Nano `500 MB` RAM và giữ tương thích `pgjdbc` prepared statements.
  4. **Private CV Storage:** Dùng Supabase Private Bucket qua **S3-compatible API** (`https://<project-ref>.storage.supabase.co/storage/v1/s3`, `forcePathStyle=true`) với backend-only S3 Access Keys sau `StorageService`; giới hạn `1 GB` / `50 MB`/file; không cấp key xuống frontend, giữ `A2` không cho tải CV gốc.
  5. **DB Permissions, RLS & API Exposure:** **Tắt hoàn toàn PostgREST Data API, GraphQL và Realtime**; `REVOKE ALL` trên `public` khỏi `anon`/`authenticated`; bật RLS default-deny; giữ ranh giới `TG-008` (`talentgraph_app` chỉ `INSERT` trên `audit_event`, `SELECT` trên `audit_event_redacted` `security_invoker=false`) và xác minh đăng nhập custom role qua Supavisor ở `TG-053`.
  6. **Backup & Restore:** Free Plan **không có** auto-backup hay PITR → bắt buộc dùng `pg_dump -Fc` qua TLS `5432` + manifest storage + replay `revocation_cursor` và diễn tập `pg_restore` về local.
  7. **Giới hạn Free Plan:** `500 MB` DB, `1 GB` Storage, `5 GB` uncached + `5 GB` cached egress/tháng, Nano `500 MB` RAM, tối đa `2` active project, Direct IPv6-only, **tự pause sau 7 ngày không hoạt động** → dùng tập synthetic tinh gọn (`ADR-008`, `200`–`1,000` hồ sơ) để DB `< 150 MB`.
  8. **Chuyển đổi Local ↔ Cloud:** Dùng Spring profiles (`local`, `docker`, `cloud-demo`) và biến môi trường, không rẽ nhánh kiến trúc.
  9. **Khả năng triển khai miễn phí `USD 0`:** Supabase chỉ cung cấp DB + `pgvector` + Storage (không chạy JVM/SPA). Muốn full-stack `USD 0` phải ghép thêm static host miễn phí cho React (Cloudflare Pages / Vercel Hobby) và free container cho Spring Boot (`-Xmx300m`, chịu cold-start, outbound IPv4 → Supavisor `5432`). Local Docker Compose (`TG-052`) vẫn là bản giao hàng chính bảo đảm 100%.

### B. Bổ sung công cụ bảo mật Phase 7 tại `TG-048` / `TG-054` (`docs/coordination/tasks/TG-048/TASK-BRIEF.md`)
- Qua rà soát toàn bộ `docs/`, dự án chưa có Gitleaks/Trivy/OWASP ZAP (mới có script regex nội bộ).
- Đã bổ sung vào `TG-048` (và tích hợp CI tại `TG-054`, chi phí `USD 0`):
  - **Gitleaks:** quét secret trên toàn bộ Git history + working tree (`.gitleaks.toml` cho phép placeholder `CHANGE_ME_LOCAL_*` và `demo@example.invalid`).
  - **Trivy:** `trivy fs` + `trivy image` quét lỗ hổng CVE/IaC cho Maven, npm, Docker, Nginx.
  - **OWASP ZAP:** quét DAST baseline mang tính phòng thủ **chỉ trên môi trường synthetic `localhost`**.

---

## 7. Việc cần làm tiếp theo

1. **Tự động lúc `2026-12-01 03:30:00 +07:00` (phiên gốc `590099fb`, timer `task-906`):**
   - Gọi Codex triển khai trọn vẹn `TG-014` theo `v1.2.0` (`pom.xml`, Flyway `V1`–`V6`, `DatabaseReadinessIndicator`, unit test + `PostgresSchemaAndFlywayIT`, `init-local-postgres.sql`, `verify.py`, cập nhật báo cáo).
   - Antigravity chạy độc lập `verify.py` và `mvn.cmd -o test` (unit/MockMvc), sửa lỗi nếu có qua vòng review Codex.
2. **Hành động từ Product Owner (khi thuận tiện, cần quyền Windows Administrator):**
   - Cài đặt `pgvector` tương thích PostgreSQL 18.0 (`lib\vector.dll`, `share\extension\vector.control` & `vector--*.sql`), sau đó chạy `scripts/db/init-local-postgres.sql` và cấu hình `.env` local.
   - Báo xác nhận tại phiên điều phối gốc `590099fb` để chạy cổng sống `PostgresSchemaAndFlywayIT` (`TG-014` → `14/58`), rồi tiếp tục tự động đến `TG-058` dưới trần `USD 10.00`.
