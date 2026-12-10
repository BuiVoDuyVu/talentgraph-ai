# TG-028 — Giải thích khi phỏng vấn

**Vì sao dùng taxonomy có phiên bản?** Phiên bản gắn một kết quả với bộ từ vựng và quy tắc đã tạo ra nó. Khi bật mvp-1, extraction mới dùng bảng ánh xạ mới. Profile fact, job requirement và extraction đã lưu với demo-1 vẫn mang phiên bản gốc. So sánh độ phù hợp cần dùng phiên bản tương thích.

**Làm sao phân biệt `Java` với `JavaScript` hoặc `C++` với `C#`?** Registry đối chiếu toàn bộ thuật ngữ sau khi chuẩn hóa Unicode NFC, chữ thường và khoảng trắng. Dấu kỹ thuật được giữ lại. Mỗi khóa dẫn tới tập UUID riêng biệt. Một UUID cho phép ánh xạ, nhiều UUID cho trạng thái `AMBIGUOUS`, và tập rỗng cho `UNMAPPED`.

**Vì sao giao diện hiển thị cả `REST API` lẫn `REST APIs`?** Server kiểm chứng cụm gốc và vị trí bằng chứng trước khi đổi `value` thành tên chuẩn. `originalTerm` giữ nguyên cách viết trong CV. Khi ứng viên xác nhận, API lưu nhãn chuẩn, UUID, phiên bản và liên kết tới bằng chứng đã kiểm chứng.

**Xử lý lỗi và mở rộng thế nào?** Asset không hợp lệ làm ứng dụng từ chối khởi động. Term không an toàn khi tra cứu được đánh dấu `UNMAPPED`. Registry tạo chỉ mục một lần khi khởi động, sau đó tra cứu trong bộ nhớ. Thêm phiên bản mới qua asset và review, giữ dữ liệu đã lưu để có thể giải thích lại kết quả.
