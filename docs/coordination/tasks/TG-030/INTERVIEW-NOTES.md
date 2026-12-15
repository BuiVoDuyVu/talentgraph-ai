# TG-030 — Giải thích khi phỏng vấn

**Vì sao đồng bộ projection trong transaction ghi?** Hồ sơ, job và hàng `search_document` cùng commit. Truy vấn còn đối chiếu eligibility và `source_revision` đang sống, nên opt-out, xóa CV hoặc đóng job có hiệu lực từ lượt đọc mới sau commit.

**Làm sao tránh lộ dữ liệu qua thứ hạng?** Canonical JSON và `fts_vector` chỉ dùng trường nghề nghiệp được phép. Non-skill fact, `CONFIRMED_MISSING`, CV thô và evidence không tham gia tính điểm. Nếu sửa fact ngoài phạm vi tìm kiếm, `source_revision` tăng nhưng nội dung và hash giữ nguyên.

**Vì sao sắp xếp `(rank DESC, id ASC)`?** PostgreSQL làm tròn rank đến sáu chữ số rồi dùng UUID làm khóa phụ. Cursor HMAC gắn thứ tự và bộ lọc với phạm vi truy cập. Trang có nhiều kết quả cùng rank vẫn đi tiếp theo đúng ranh giới.

**Xử lý lỗi và mở rộng thế nào?** Search trả `KEYWORD_FALLBACK` khi chế độ yêu cầu semantic và keyword vẫn hoạt động. Nếu truy vấn lỗi, API trả `503 SEARCH_UNAVAILABLE`. GIN hỗ trợ tìm từ khóa, còn đo chất lượng corpus lớn và kết hợp semantic thuộc các task tiếp theo.

**Vì sao cần một FTS projection dùng chung?** Browse và tìm kiếm xác thực dùng lại `fts_vector` và location đã làm sạch. Predicate trực tiếp cho phép PostgreSQL dùng partial GIN index khi phù hợp. Chuẩn hóa định danh taxonomy ngay lúc ghi cũng tránh hai giá trị khác nhau cùng rơi vào một bộ ba khi tạo projection.
