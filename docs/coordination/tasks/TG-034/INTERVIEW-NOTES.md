# TG-034 — Ghi chú phỏng vấn & Kiến trúc Matching Engine (`GET /api/v1/recommendations/jobs`)

## 1. Hệ thống đã triển khai những gì?
- Mở cột mốc **`M5.2 Matching`** với động cơ tính độ phù hợp có thể giải thích **`MatchingEngine.java`** (`scoringVersion = "match-v1"`) và API ứng viên **`GET /api/v1/recommendations/jobs`** (`Guard.Self` đã đăng ký sẵn trong `RoutePolicy.java`, `Cache-Control: no-store`).
- **4 thành phần dựa trên bằng chứng (`TG-007` L373, `ADR-010`, trọng số giả thuyết `45 / 30 / 20 / 5`):**
  1. **`skill` (45%):** So khớp chặt theo cặp `(canonicalSkillId, taxonomyVersion)` — không bao giờ trộn `demo-1` với `mvp-1`. Phân loại rõ `SUPPORTED`, `CONFIRMED_MISSING` và `UNKNOWN`. Mẫu số chỉ tính các kỹ năng đã có khẳng định (`SUPPORTED + CONFIRMED_MISSING`), **tuyệt đối không gán `0` cho `UNKNOWN`**. Nếu chưa có kỹ năng nào được khẳng định hoặc job không khai báo kỹ năng chuẩn -> `status = UNKNOWN`, `score = null`.
  2. **`semantic` (30%):** So sánh vector `pgvector` đã được materialize của chính hồ sơ ứng viên (`profile_vec`) với vector công việc (`je`) trong cùng active model space (bảo vệ bằng `WITH ... AS MATERIALIZED`, `CASE WHEN vector_dims(je.vec) = vector_dims(pv.vec)`, `vector_norm > 0` và self-cosine hữu hạn `(vec <=> vec)`). Nếu hồ sơ riêng tư chưa có vector hoặc vector không tương thích -> `status = UNAVAILABLE`, `score = null`, **0 lần gọi provider AI bên ngoài (`USD 0.00`)**.
  3. **`experience` (20%):** So sánh thứ bậc `ENTRY(0) / MID(1) / SENIOR(2)` (`1.0 / 0.5 / 0.0`); nếu ứng viên chưa khai báo -> `UNKNOWN`, `score = null`.
  4. **`other` (5%):** So khớp địa điểm đã lọc PII (`ProjectionText.searchable`) (`1.0` trùng/chứa, `0.5` có `remote`, `0.0` khác); nếu thiếu thông tin -> `UNKNOWN`, `score = null`.
- **Quy tắc tổng hợp `fit` không phạt ẩn (`Zero Unknown-to-Zero Substitution`):**
  - Chỉ tính trung bình có trọng số trên các thành phần `AVAILABLE` (`sum(w_i * score_i) / sum(w_i)` với `BigDecimal` 6 chữ số thập phân `HALF_UP`). Nếu cả 4 thành phần đều không có dữ liệu (`W_avail = 0`), `fit` trả về `UNKNOWN` (`score = null`).
  - Mọi lý do (`reason`) đều ghi rõ đây là trọng số giả thuyết chưa hiệu chuẩn (`TG-042`), không phải xác suất tuyển dụng, và endpoint chỉ đọc trong `REPEATABLE_READ` (không tự động thay đổi đơn ứng tuyển hay giai đoạn tuyển dụng).
- **Phân trang HMAC Keyset (`RecommendationCursor.java`):** Sắp xếp xác định theo `(AVAILABLE trước UNKNOWN, fit.score DESC, availableWeight DESC, unsigned jobId ASC)`, khóa cursor ràng buộc `CANDIDATE:<accountId>`, `profileId`, `profileRevision`, `activeModelSpace` và `recommendationPoolSize` — khi ứng viên chỉnh sửa hồ sơ, cursor cũ tự động bị từ chối với `400 INVALID_CURSOR`.

## 2. Trade-offs & Phương án thay thế
- **Chuẩn hóa lại trên trọng số sẵn có (`sum_avail(w_i * s_i) / W_avail`) vs gán `0` cho thành phần `UNKNOWN`:** Gán `0` sẽ bất công với hồ sơ riêng tư chưa opt-in embedding (`semantic = UNAVAILABLE`) hoặc ứng viên mới chưa điền đủ mục, vi phạm `AC-14b` và `TG3-BR-11`. Chuẩn hóa lại kèm tiêu chí phá hòa `availableWeight DESC` vừa không phạt thiếu dữ liệu vừa ưu tiên nhẹ kết quả có độ phủ bằng chứng cao hơn khi hòa điểm.
- **Đọc vector đã materialize vs gọi Embedding API lúc gợi ý:** Giữ chi phí `USD 0.00`, tránh độ trễ mạng trong vòng lặp khuyến nghị và tuân thủ nghiêm nguyên tắc không gọi AI trả phí khi chưa có phê duyệt.

## 3. Câu hỏi phỏng vấn mẫu
1. *Vì sao ứng viên có kỹ năng `SQL (demo-1)` lại không tự động khớp với job yêu cầu `SQL (mvp-1)`?*
   - Theo `TG-007` L373 và `TG-028`, danh tính kỹ năng là cặp `(canonicalSkillId, taxonomyVersion)`. Khác phiên bản taxonomy phải giữ trạng thái `UNKNOWN` để tránh ánh xạ ngầm sai ngữ nghĩa.
2. *Tại sao `RecommendationCursor` lại ràng buộc cả `profileRevision` vào HMAC hash?*
   - Vì thứ hạng gợi ý phụ thuộc trực tiếp vào danh sách `profile_fact`, `experienceBand` và `location` hiện tại của ứng viên. Nếu ứng viên vừa thêm/xóa kỹ năng giữa trang 1 và trang 2, việc từ chối cursor cũ với `400 INVALID_CURSOR` giúp client tải lại bảng xếp hạng nhất quán thay vì bỏ sót hoặc lặp job.
