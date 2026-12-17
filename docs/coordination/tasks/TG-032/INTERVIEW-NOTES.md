# TG-032 interview notes

**Vì sao kiểm tra quyền hai lần?** Snapshot đầu xác thực phiên, scope, bộ lọc và cursor trước khi gọi embedding. Khi provider trả về, snapshot mới kiểm tra lại quyền rồi truy vấn và hydrate. Cách này bắt được trường hợp quyền bị thu hồi trong lúc I/O mà vẫn đóng giao dịch đầu trước khi gọi provider.

**Vì sao cursor semantic và fallback khác nhau?** Cosine sắp xếp distance tăng dần, còn FTS sắp xếp rank giảm dần. Cursor ký cả thứ tự, scope và bộ lọc. Semantic còn ký model và số chiều. API từ chối nối trang sau khi đổi chế độ để tránh dùng ranh giới của hệ xếp hạng khác.

**Đo độ tin cậy và mở rộng thế nào?** Kiểm thử live PostgreSQL dùng vector xác định để đo thứ tự, tie-break và loại dữ liệu cũ. Query hiện so cosine chính xác trên corpus đủ điều kiện. Đánh giá ANN theo corpus lớn thuộc TG-047.
