# TG-031 interview notes

**Vì sao chia giao dịch thành ba pha?** Pha A đọc snapshot ngắn để kiểm tra eligibility và tái sử dụng vector. Provider chạy sau khi giao dịch đọc kết thúc. Pha C khóa theo TG-005 rồi so revision, content hash và model hiện tại để không ghi dữ liệu đã lỗi thời sau khi chủ hồ sơ opt-out hoặc sửa kỹ năng.

**Vì sao phải dọn vector trước khi insert?** Khóa chính gồm document, model và hash. Số chiều nằm ngoài khóa chính. Dọn hàng sai số chiều dưới khóa document giúp `ON CONFLICT DO NOTHING` chỉ tái sử dụng vector tương thích.

**Đo độ tin cậy và mở rộng ở đâu?** Unit test kiểm tra các biên số học và dừng tự retry khi chi phí bất định. PostgreSQL IT dùng vector mock 1536 chiều và sửa dữ liệu trong cửa sổ giữa hai giao dịch. Scheduler giới hạn từng batch, còn semantic retrieval và lựa chọn ANN index thuộc các task tiếp theo.
