# TG-035 — Ghi chú chuẩn bị phỏng vấn (Explainable Score & Skill Gaps)

## 1. Mình đã triển khai gì ở TG-035?
- Triển khai endpoint **`GET /api/v1/recommendations/jobs/{jobId}/explanation`** (`Guard.Self` đã có sẵn trong `RoutePolicy.java:43`, không sửa `RoutePolicy.java`, `IdentitySecurity.java`, `V1`–`V8`, hay `frontend/`).
- Tái sử dụng trực tiếp **`MatchingEngine.evaluate(...)`** (`scoringVersion = "match-v1"`, trọng số giả thuyết `45 / 30 / 20 / 5`) bên trong một snapshot PostgreSQL `REPEATABLE_READ` chỉ đọc duy nhất (`JdbcMatchingRepository.findEligibleJobCandidateById` + `JobRecommendationService.explainJob`), bảo đảm tính nhất quán toán học giữa điểm tổng hợp ở `GET /recommendations/jobs` và 4 thành phần (`skill`, `semantic`, `experience`, `other`) + danh sách `gaps[]` ở `/explanation`.
- Phân biệt rõ 3 trạng thái lỗ hổng kỹ năng theo `TG3-BR-11` / `AC-15a` / `AC-15b`:
  - `SUPPORTED`: ứng viên đã xác nhận kỹ năng (`learningDirection = null`).
  - `CONFIRMED_MISSING`: ứng viên chủ động đánh dấu thiếu kỹ năng — chỉ lúc này mới trả `learningDirection` bám sát yêu cầu công việc (không bịa khóa học, không bịa chứng chỉ, không liên kết ngoài).
  - `UNKNOWN`: chưa có khẳng định của ứng viên hoặc khác `taxonomyVersion` (`demo-1` vs `mvp-1`) — **không bao giờ** chấm thành `0` và `learningDirection = null`.

## 2. Quyết định thiết kế quan trọng & Trade-offs
1. **Truy vấn trực tiếp theo `jobId` thay vì giới hạn trong `recommendationPoolSize`:** Nếu ứng viên tìm thấy công việc #250 từ `/search/jobs` hay `/saved-jobs`, `/explanation` vẫn hoạt động đầy đủ miễn công việc đang hiển thị công khai (`c.enabled AND j.state = 'PUBLISHED' AND j.cleared_content_revision = j.content_revision`).
2. **`LEFT JOIN search_document` (v2, đúng `source_revision`) + `MATERIALIZED` CTE cho `pgvector`:** Nếu một công việc công khai chưa có `search_document` v2 hoặc vector không tương thích (sai số chiều, underflow `1e-23`, overflow `1e20`, stale hash/revision) hoặc ứng viên đang để hồ sơ private (`discovery_opt_in = false`), thành phần `semantic` hạ cấp mượt sang `UNAVAILABLE` (`score: null`) thay vì lỗi SQL hoặc trả `404`.
3. **Khác biệt `503` theo hợp đồng (`API-CONTRACT.md:113-114`):** `GET /recommendations/jobs` trả `503 SEARCH_UNAVAILABLE`, còn `GET /recommendations/jobs/{jobId}/explanation` trả `503 TEMPORARILY_UNAVAILABLE` (`Retry-After: 5`) ở cả tầng filter lẫn service.
4. **Canonical UUID path validation:** Kiểm tra chặt 36 ký tự canonical UUID trong `DiscoveryController` để từ chối cả chuỗi rác (`not-a-uuid`) lẫn short UUID không chuẩn (`0-0-0-0-0`) với `400 INVALID_REQUEST` và không phản chiếu (non-reflection) giá trị đầu vào.

## 3. Câu hỏi phỏng vấn thường gặp
- **Hỏi:** Tại sao không tính điểm `0` cho kỹ năng chưa được ứng viên đề cập (`UNKNOWN`)?
  **Trả lời:** Thiếu dữ liệu không đồng nghĩa ứng viên không biết kỹ năng đó (`TG3-BR-11`, `AC-14b`). Việc ép `UNKNOWN = 0` tạo thiên lệch (bias) bất công với hồ sơ ngắn; thay vào đó hệ thống chỉ tính trên tập kỹ năng đã xác nhận (`SUPPORTED + CONFIRMED_MISSING`), chuẩn hóa lại trọng số thành phần khả dụng (`W_avail`), và hiển thị minh bạch số kỹ năng còn `UNKNOWN`.
- **Hỏi:** Làm sao bảo đảm `/explanation` và `/recommendations/jobs` không lệch điểm nhau?
  **Trả lời:** Cả hai endpoint dùng chung `MatchingEngine.evaluate`, cùng `scoringVersion = "match-v1"`, cùng bộ điều kiện lọc `pgvector` (`MATERIALIZED` CTE, `vector_dims`, `vector_norm > 0`, finite self-cosine `vec <=> vec`), và đã có integration test live trên PostgreSQL 18 kiểm chứng công thức `(45*s + 30*sem + 20*exp + 5*oth) / W_avail == fit.score` tới 6 chữ số thập phân.
- **Hỏi:** Điểm fit có gọi LLM runtime hay ảnh hưởng giai đoạn tuyển dụng không?
  **Trả lời:** Không — `0` lời gọi AI ngoài (`USD 0.00`), hoàn toàn tất định (deterministic), chỉ mang tính tham khảo cho ứng viên, không phải xác suất trúng tuyển và không bao giờ tự động thay đổi trạng thái đơn ứng tuyển.
