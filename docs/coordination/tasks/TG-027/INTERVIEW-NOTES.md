# TG-027 — Giải thích khi phỏng vấn

**Vì sao server tự xác định vị trí bằng chứng?** Mô hình trả đoạn trích. Server kiểm tra đoạn đó xuất hiện đúng một lần trong cửa sổ được phép đọc, đối chiếu văn bản nguồn và tính khoảng nửa mở bằng Unicode code point. Cách này xử lý được emoji và tránh gán nhầm vị trí khi đoạn trích lặp lại.

**Điều gì xảy ra nếu ứng viên xóa CV trong lúc xử lý?** Provider chạy ngoài transaction để rút ngắn thời gian giữ khóa. Khi ghi kết quả, worker kiểm tra lại trạng thái thu hồi, phiên bản nguồn, generation và lease. Kết quả cũ bị bỏ nếu một điều kiện đã thay đổi.

**Ứng viên xác nhận thông tin bằng cách nào?** Accept from CV lưu liên kết đến bằng chứng. Save independently tạo dữ kiện do chủ hồ sơ tự xác nhận. Khi thu hồi CV, hệ thống có thể gỡ phần phụ thuộc nguồn và giữ phần ứng viên đã lưu độc lập.

**Giới hạn khi mở rộng là gì?** Bản này dùng fixture tổng hợp, mock provider và sáu kỹ năng chuẩn. Các giới hạn đầu vào và số gợi ý kiểm soát chi phí xử lý từng job. Khả năng nhận diện dữ liệu nhạy cảm trên CV thực tế và thông lượng khi có nhiều worker cần được đánh giá riêng.

**Vì sao kiểm tra generation cả trước khi gọi provider và lúc ghi kết quả?** Lần kiểm tra đầu chặn worker đã mất lease trước khi phát sinh lượt gọi. Lần kiểm tra sau xử lý trường hợp lease đổi trong lúc chờ provider. Mỗi lượt gọi có khóa HMAC từ ID công việc và số lần thử để đối chiếu log mà không đưa ID gốc vào log.

**Vì sao dùng REPEATABLE READ cho API đọc kết quả?** Hai truy vấn kiểm tra hồ sơ và đọc kết quả dùng cùng một snapshot. Hệ thống trả 409 khi hồ sơ chưa hoạt động và 404 khi CV không thuộc quyền đọc trong snapshot đó.
