# TG-044 — RabbitMQ, retry và DLQ

## Giải thích trong một phút

Khi ứng viên tải CV hoặc Admin duyệt cho chạy Stage 2, hệ thống ghi job và kết quả screening ban đầu trong cùng transaction PostgreSQL. Sau khi commit, ứng dụng gửi một thông điệp ngắn qua RabbitMQ để đánh thức worker. Nếu broker ngừng hoạt động, scheduler vẫn đọc được job đến hạn từ PostgreSQL. Cả hai đường xử lý đều phải giành quyền thực thi trên cùng một dòng dữ liệu.

Lợi ích là luồng upload có thể kết thúc mà không chờ parser và Stage 2. Đổi lại, publisher vẫn có thể chờ broker confirm trong giới hạn cấu hình. Khoảng trống giữa DB commit và publish còn tồn tại. TG-045 sẽ xử lý yêu cầu lưu sự kiện nguyên tử bằng transactional outbox.

## Các thành phần chính

- `ResumeService` và `ScreeningService` tạo event trong transaction. Request lặp lại với cùng idempotency key không tạo thêm job. Admin duyệt tạo phiên bản mới.
- `ResumeJobPublisher` dùng `AFTER_COMMIT`, persistent message, mandatory routing và publisher confirm. Publish lỗi được ghi bằng mã cố định để không làm hỏng kết quả lưu CV đã commit.
- `ProcessingJobWorker` dùng chung truy vấn claim cho scheduler và consumer. Worker kiểm tra version, trạng thái, hạn retry, số lần thử và thu hồi quyền trước khi tăng generation, attempts và cấp lease.
- `ResumeJobConsumer` đọc byte UTF-8 theo schema cố định. `ResumeDeliveryRouter` quyết định ACK, retry hoặc DLQ. Mỗi lần gửi lại đều dựng header mới. Correlation ID được đặt trong MDC và xóa khi xử lý xong.
- `verify.py` kiểm tra baseline và cấu hình. Cờ `--rabbitmq-it` dành riêng cho môi trường Docker tạm.

## Câu hỏi phỏng vấn

**Hai consumer nhận cùng job thì sao?**

`FOR UPDATE OF pj SKIP LOCKED` cho phép một consumer giành quyền. Consumer kia có thể thấy dòng đang khóa, đang chạy hoặc đã hoàn tất và ACK mà không gọi Stage 2. Trước khi công bố kết quả, worker kiểm tra lại generation, lease theo giờ DB, source revision và trạng thái thu hồi. Unique key của extraction bảo vệ kết quả cuối. Khi worker chết sau một lần gọi bên ngoài, có thể cần thực thi lại. Cam kết ở đây là một kết quả logic.

**Tại sao cần cả TTL và next_attempt_at?**

TTL chỉ điều khiển thời điểm broker chuyển thông điệp từ retry queue về main queue. DB áp dụng backoff 5 hoặc 10 giây cộng jitter tới 1 giây. Nếu thông điệp về sớm, worker trả `NOT_DUE_YET` mà không tăng attempts. Sau ba lần trì hoãn, scheduler tiếp quản. Cách này tránh requeue liên tục và tránh giữ thread ngủ.

**Nếu DB hoàn lại một lần thử thì retry có thể lặp mãi không?**

Giả sử DB ghi nhận một lần thử nhưng header `x-tg-attempt` đã là 2. Nếu worker yêu cầu retry, router chọn tier đầu theo DB và gửi header 3. Nếu lần tiếp theo vẫn phải retry với header 3, router gửi `ATTEMPTS_EXHAUSTED` sang DLQ dù số lần thử trong DB còn thấp. Nhờ vậy, việc hoàn lượt khi xử lý trùng không thể đặt lại giới hạn của chuỗi delivery.

Nếu message đến quá sớm, router giữ số lớn hơn giữa header hiện tại và số lần thử trong DB cộng một. Trường hợp này chỉ tăng bộ đếm trì hoãn. Đến giới hạn ba lần, scheduler tiếp quản.

**Tại sao poison message được xử lý riêng?**

Nội dung lỗi có thể chứa dữ liệu nhạy cảm. Ứng dụng tạo thông báo mới với UUID, mã lỗi cố định và thời gian thay vì chuyển tiếp body hoặc header gốc. Nếu không gửi được thông báo DLQ, worker ghi sự kiện an toàn và bỏ dữ liệu không tin cậy. DLQ có giới hạn dung lượng và không thay thế nhật ký giao dịch.

**Nếu tải tăng gấp mười?**

Đo thời gian chờ của job đến hạn, số lần trì hoãn, tỷ lệ fallback, độ sâu hàng đợi và mức sử dụng parser. Chỉ tăng consumer khi còn parser slot và kết nối DB. Prefetch bằng 1 giới hạn số message đang giữ. Queue đầy sẽ từ chối publish để PostgreSQL tiếp tục giữ công việc. Chưa có kết quả benchmark throughput hay p95 từ TG-044.

## Bằng chứng thực nghiệm và giới hạn

Lượt chạy Docker đạt 7/7 trường hợp trên PostgreSQL 18, RabbitMQ 4.4.2 và Java 21. Ba delivery trùng tạo đúng một extraction và một lần gọi hook Stage 2. Test retry xác nhận backoff thật và lần giao sớm trước khi tịnh tiến riêng dòng thử nghiệm để kiểm tra TTL. Ca mất broker dùng kết nối publisher trỏ đến endpoint không lắng nghe. Ca Admin dựng trạng thái NEEDS_REVIEW trên dữ liệu tổng hợp rồi gọi API duyệt thật.

Chỉ dùng mock AI và fixture tổng hợp. Chi phí USD 0.00 trên hạn mức USD 20.00. Xem [báo cáo triển khai](IMPLEMENTATION-REPORT.md) và [task brief](TASK-BRIEF.md).
