# TG-037 — Ghi chú chuẩn bị phỏng vấn (Reproducible Synthetic Data Generator)

## 1. Mình đã triển khai gì ở TG-037 (Phase 6 `M6.1` 1/3)?
- Xây dựng bộ sinh dữ liệu tổng hợp hoàn toàn offline, chỉ dùng thư viện chuẩn Python (`eval/synthetic/`) đáp ứng quy mô đánh giá mục tiêu **`10,000` hồ sơ ứng viên (`profiles.jsonl`) / `1,000` tin tuyển dụng (`jobs.jsonl`) / `100` công ty (`companies.jsonl`)** và **15 nhóm CV tổng hợp theo `FR-33` (`cv_screening_samples.jsonl`)**.
- Gắn chặt bộ sinh dữ liệu với taxonomy chuẩn hóa **`mvp-1.json`** (45 kỹ năng, tải có giới hạn `<= 4 MiB` và lưu `taxonomySha256` trong `manifest.json`), bảo đảm mọi bản ghi đều hợp lệ theo ràng buộc schema `V2`–`V8` (`experienceBand`, `employmentType`, `(canonicalSkillId, taxonomyVersion)` duy nhất, hỗ trợ cả `SUPPORTED`, `CONFIRMED_MISSING` và kỹ năng bỏ trống cho `UNKNOWN`).
- Đảm bảo **tái lập chính xác từng byte (byte-for-byte deterministic)** qua `uuid.uuid5`, seed tường minh, JSON chuẩn hóa (`sort_keys=True`, UTF-8 LF), ghi dòng trực tiếp (streaming JSONL) kèm `bundleSha256` và SHA-256 cho từng file.

## 2. Quyết định thiết kế & Bảo mật ATTT (`SEC-STD-001`)
1. **Tách biệt tuyệt đối nhãn đánh giá công bằng (`eval_sidecar.jsonl`):** Toàn bộ nhãn phân nhóm (`fairnessCohort` như `cohort_vi_diacritics`, `cohort_bilingual_vi_en`, `cohort_concise_junior`) chỉ nằm trong `eval_sidecar.jsonl` phục vụ kiểm toán phản thực ở `TG-042`, tuyệt đối không bao giờ lọt vào `profiles.jsonl` hay `jobs.jsonl` (được kiểm tra chủ động trong `hygiene.py`).
2. **Không rò rỉ giữa tập `calibration` và `held_out` (`0` overlap):** Phân chia `calibration`/`held_out` xác định bằng SHA-256 theo từng thực thể và phân tầng theo từng nhóm trong 15 loại CV `FR-33`; riêng nhóm `near_duplicate_variant` luôn được gán cùng split với bản gốc để tránh data leakage khi đánh giá Stage 1 ở `TG-039`–`TG-043`.
3. **Vệ sinh dữ liệu tổng hợp & Chống ghi đè đường dẫn:** `hygiene.py` chặn toàn bộ email không thuộc đuôi `.invalid` (RFC 2606), số điện thoại và chuỗi dạng secret/API key; `generator.py` từ chối symlink, thư mục gốc hệ thống và các thư mục nguồn của repo (`backend/`, `frontend/`, `docs/`, `.git/`...), đồng thời đặt giới hạn cứng số lượng sinh (`<= 100,000` hồ sơ, `<= 20,000` job).

## 3. Câu hỏi phỏng vấn thường gặp
- **Hỏi:** Tại sao lại sinh `10,000` hồ sơ ở dạng streaming JSONL kèm `manifest.json` thay vì commit thẳng file dữ liệu vào Git?
  **Trả lời:** Commit các file dữ liệu lớn làm phình lịch sử Git và khó kiểm soát phiên bản. Thay vào đó, ta commit mã nguồn sinh xác định + seed + `manifest.json` checksum, cho phép mọi môi trường tái tạo chính xác cùng bộ dữ liệu `10,000 / 1,000` chỉ trong ~1–2 giây ở `USD 0.00` và kiểm chứng bằng `bundleSha256`.
- **Hỏi:** Vì sao `near_duplicate_variant` phải nằm cùng split với bản CV gốc?
  **Trả lời:** Nếu bản gốc nằm ở tập `calibration` còn bản gần trùng nằm ở `held_out`, mô hình/ngưỡng SimHash sẽ bị đánh giá lạc quan giả tạo (data leakage). Giữ cặp gốc–trùng trong cùng một split giúp đo chính xác khả năng phát hiện trùng lặp độc lập trên tập `held_out`.
