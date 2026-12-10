# TG-029 — Giải thích khi phỏng vấn

**Làm sao bảo vệ trần USD 20.00 khi hai worker chạy đồng thời?** Mỗi lượt khóa `project_budget`, rồi `budget_envelope` nếu có, rồi `cost_entry`. Worker tính headroom từ số dư mới nhất và ghi `HELD` trong cùng transaction. Kiểm thử PostgreSQL cho hai thread tranh cùng ngân sách xác minh chỉ một lượt giữ được tiền ở cả trần dự án lẫn trần envelope.

**Tại sao phải commit trước khi gọi HTTP?** Khi provider bắt đầu xử lý, PostgreSQL đã ghi `DISPATCHING` và giải phóng lock. Live loopback IT dùng kết nối khác đọc được trạng thái và lấy `FOR UPDATE NOWAIT` ngay trong handler. Nếu chưa biết provider có tính tiền hay không, `UNCERTAIN` tiếp tục giữ đủ `reserved_max` cho tới khi có dữ liệu đối soát.

**Vì sao vẫn ghi chi phí khi provider trả số lớn hơn dự trù?** Sổ cái cần phản ánh nghĩa vụ chi thật. Transaction ghi số tiền đã xác nhận rồi khóa `execution_gate_enabled` khi phát hiện overage hoặc chạm trần. `NON_AI_IMPORT` cũng được tính cùng trần. Yêu cầu lặp cùng operation key không tạo lần gọi mới.

**API và UI giảm rủi ro như thế nào?** Chỉ Admin được đọc. Keyset cursor dùng HMAC, ràng buộc với tài khoản và route. Projection chỉ lấy dữ liệu cần thiết, còn A4 dùng GET và hiển thị các số USD sáu chữ số thập phân. Kiểm thử bao gồm RBAC, dữ liệu đã che, phân trang, retry và loại phản hồi đến muộn.

**Nếu provider đã xác nhận phí nhưng `settle()` lỗi thì sao?** Ledger cố chuyển khoản giữ sang `UNCERTAIN` và khóa paid gate trong cùng transaction. Gateway trả kết quả bất định và cấm retry cho lượt đó. Nếu PostgreSQL vẫn chưa ghi được, hàng `DISPATCHING` còn giữ đủ `reserved_max` và cần được đối soát. Với HTTP `408` hoặc `499` quá kích thước, hệ thống cũng giữ khoản dự phòng vì phản hồi chưa chứng minh provider không tính phí.

**Mở rộng ở đâu trước?** Nút thắt đầu tiên là một khóa dự án, nên giữ giao dịch tài chính ngắn và đo thời gian chờ lock. Phân vùng theo dự án chỉ có ý nghĩa khi sản phẩm có nhiều ngân sách độc lập. Đối soát sau lỗi DB cần dựa vào trạng thái lưu bền và bằng chứng billing đã xác nhận.
