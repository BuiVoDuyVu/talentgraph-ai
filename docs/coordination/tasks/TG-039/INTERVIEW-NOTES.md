# TG-039 — Ghi chú chuẩn bị phỏng vấn (Labeled Evaluation Dataset & Leakage-Free Splits)

## 1. Mình đã triển khai gì ở TG-039 (Hoàn tất Milestone `M6.1 Dataset Engineering` 3/3)?
- Xây dựng bộ tạo tập dữ liệu đánh giá có nhãn độc lập (`eval/dataset/`) gồm **48 truy vấn tự nhiên** (`24` tìm việc `JOB_SEARCH` + `24` tìm ứng viên `PROFILE_SEARCH` phủ đủ 8 chuyên ngành kỹ thuật, dùng từ đồng nghĩa tự nhiên từ `eval-1` để không lặp nguyên văn tiêu đề) chia tách tuyệt đối **`16` `calibration` / `32` `held_out`**.
- Thiết kế thang chấm mức độ liên quan độc lập `0 / 1 / 2 / 3` (`qrels.jsonl`) dựa hoàn toàn vào ground-truth có cấu trúc trong `eval_sidecar.jsonl` (chuyên ngành + tập kỹ năng giao nhau + cấp bậc kinh nghiệm + địa điểm) **không phụ thuộc bất kỳ điểm số FTS/cosine/RRF nào**, tránh vòng lặp tự xác nhận khi đo chất lượng ở `TG-040`–`TG-042`.
- Trích xuất và kiểm toán tập nhãn 15 nhóm CV sàng lọc Stage 1 (`cv_eval_labels.jsonl`, `FR-33`) kèm trình kiểm toán chống rò rỉ dữ liệu tự động (`audit_labeled_dataset_files()`).

## 2. Quyết định thiết kế & Bảo mật ATTT (`SEC-STD-001`)
1. **Cách ly tuyệt đối giữa `calibration` và `held_out` (`0` overlap):** Không chỉ tách riêng `queryId`, toàn bộ tài liệu được đánh giá trong `qrels.jsonl` cũng được phân vùng nghiêm ngặt (`calibration` query chỉ đánh giá trên `calibration` doc; `held_out` query chỉ đánh giá trên `held_out` doc -> `0` chồng lấn tài liệu giữa hai tập!).
2. **Tôn trọng quyền riêng tư `discoveryOptIn`:** Hồ sơ ứng viên chưa opt-in (`discoveryOptIn == False`) bị loại tuyệt đối khỏi tập qrel dương tính của nhà tuyển dụng (`zeroOptedOutPositiveProfiles = true`).
3. **Chống giả mạo dữ liệu nguồn & bảo vệ đường dẫn:** Khi đọc từ `--corpus-dir` có sẵn, `builder.py` kiểm tra toàn vẹn kích thước và SHA-256 từng file JSONL đối chiếu với `manifest.json` trước khi sử dụng; mọi thao tác đọc/ghi đi qua `_validate_safe_path()` chặn `\\?\`/`\\.\`/`//`/NUL, symlink/Windows junction và khóa ghi trong repo về duy nhất `eval/out/`.

## 3. Câu hỏi phỏng vấn thường gặp
- **Hỏi:** Vì sao không dùng điểm BM25 hay cosine similarity để gán nhãn qrels?
  **Trả lời:** Nếu dùng công thức tìm kiếm để tạo nhãn ground-truth rồi lại đánh giá chính công thức đó, ta sẽ bị circular bias (thiên kiến tự khẳng định). Nhãn qrel ở TG-039 chỉ dựa trên metadata ẩn (archetype, tập kỹ năng chuẩn hóa, experienceBand, location), còn truy vấn dùng cách diễn đạt đồng nghĩa tự nhiên để đo trung thực sự khác biệt giữa Keyword, Semantic và Hybrid RRF.
- **Hỏi:** Ngoài việc tách tập truy vấn, tại sao phải tách luôn cả tập tài liệu giữa `calibration` và `held_out`?
  **Trả lời:** Nếu cùng một tập công việc/hồ sơ xuất hiện ở cả hai tập, việc hiệu chỉnh trọng số trên `calibration` có thể học thuộc đặc trưng riêng của tập tài liệu đó. Tách rời hoàn toàn cả `queryId` lẫn `documentId` (và cả cặp gần trùng CV `near_duplicate_variant`) đảm bảo kết quả đo trên `held_out` phản ánh đúng khả năng tổng quát hóa.
