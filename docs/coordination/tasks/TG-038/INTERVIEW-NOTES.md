# TG-038 — Ghi chú chuẩn bị phỏng vấn (Versioned Skill Taxonomy `eval-1` & Normalization Evidence)

## 1. Mình đã triển khai gì ở TG-038 (Phase 6 `M6.1` 2/3)?
- Phát hành bộ từ điển kỹ năng đánh giá bất biến **`eval-1.json` (`80` kỹ năng chuẩn hóa)** (`eval/taxonomy/assets/eval-1.json`) mở rộng có phiên bản từ `demo-1` (`6` kỹ năng) và `mvp-1` (`45` kỹ năng), **bảo toàn nguyên vẹn 100% mọi UUID và tên chuẩn của `demo-1` và `mvp-1`** (`nonDestructiveSuperset: true`) mà không chỉnh sửa tài sản runtime `backend/src/main/resources/taxonomy/{demo-1,mvp-1}.json`.
- Xây dựng bộ chuẩn hóa Python thuần stdlib (`eval/taxonomy/normalizer.py`) phản chiếu chính xác quy tắc `TG-007` dòng 349 (`CompiledSkillTaxonomy.java`: `NFC -> lower -> NFC -> single space -> trim`, giữ nguyên ký tự kỹ thuật `+`, `#`, `.`, `/`, `-` để `C++`, `C#`, `Node.js`, `Next.js`, `CI/CD`, `.NET` không bị mất nghĩa; từ chối đầu vào `> 200` code points, ký tự điều khiển `Cc`/`Cf`/`Cs` và ký tự che `\u2588`).
- Thiết kế bộ kiểm chứng bằng chứng chuẩn hóa xác định (`normalization_cases.json` gồm **`120` ca kiểm thử có nhãn** trên 7 nhóm: chuẩn xác, chữ hoa/khoảng trắng, dấu câu/Unicode, đồng nghĩa, va chạm mơ hồ cố ý, ngoài từ điển và đầu vào độc hại) cùng CLI `eval/taxonomy/cli.py` so sánh trực tiếp `demo-1` → `mvp-1` → `eval-1`.

## 2. Quyết định thiết kế & Bảo mật ATTT (`SEC-STD-001`)
1. **Không đoán mò kỹ năng mơ hồ (`AC-10b`):** `eval-1` chủ động mô hình hóa đúng 3 nhóm đồng âm thực tế (`"spring"` -> `{Spring Framework, Spring Boot}`, `"orm"` -> `{Spring Data JPA, Hibernate}`, `"e2e"` -> `{Playwright, Cypress}`). Mọi từ mơ hồ bắt buộc trả `AMBIGUOUS` với `canonicalSkillId = null`, đạt **tỷ lệ ánh xạ sai `0.00%`** trên cả 3 phiên bản.
2. **Cách ly phiên bản nghiêm ngặt (`are_compatible`):** Không bao giờ tự động trộn lẫn `demo-1`, `mvp-1` và `eval-1` khi đối chiếu kỹ năng hay tính điểm; hàm `compare_versions` chứng minh tính tương thích nâng cấp không phá hủy giữa hai phiên bản kế tiếp.
3. **An toàn nạp dữ liệu & ghi báo cáo (`SEC-STD-001` §2):** Tái sử dụng bộ nạp `load_taxonomy` có giới hạn `<= 4 MiB` chống trùng khóa JSON/UUID không hợp lệ; đầu ra `--output-json` ghi nguyên tử qua thư mục staging tạm + `os.replace()`, chặn symlink/Windows junction và khóa đường dẫn trong repo vào duy nhất `eval/out/`.

## 3. Câu hỏi phỏng vấn thường gặp
- **Hỏi:** Tại sao không sửa thẳng `mvp-1.json` mà lại tạo phiên bản mới `eval-1.json`?
  **Trả lời:** Theo nguyên tắc bất biến của `TG-007` và `TG-028`, dữ liệu `profile_fact` và `job.requirements` đã lưu theo `mvp-1` không được phép thay đổi ngữ nghĩa ngầm. Tạo phiên bản bất biến mới (`eval-1`) giữ nguyên toàn bộ UUID cũ nhưng tách biệt hoàn toàn không gian phiên bản (`taxonomyVersion`), cho phép đo lường độ phủ đồng nghĩa mới mà không gây sai lệch dữ liệu lịch sử.
- **Hỏi:** Điều gì chứng minh việc mở rộng từ `demo-1` lên `eval-1` thực sự hiệu quả mà không làm tăng ánh xạ nhầm?
  **Trả lời:** Bộ đo 120 ca kiểm chứng cho thấy độ phủ ánh xạ (`mappedCoverage`) tăng đơn điệu từ `demo-1` → `mvp-1` → `eval-1` (`100%`), độ chính xác (`exactAccuracy`) đạt `100%` (120/120), đồng thời `falseMappingCount = 0` (`0.00%`) và độ chính xác/độ phủ phát hiện mơ hồ đạt `1.00`.
