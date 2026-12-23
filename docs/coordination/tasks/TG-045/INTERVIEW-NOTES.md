# TG-045 — Transactional Outbox & Recovery

## Giải thích trong một phút

Ở TG-044, PostgreSQL đã lưu job nhưng tiến trình có thể dừng ngay trước khi gửi thông báo cho RabbitMQ. Scheduler vẫn tìm được job, nhưng ứng dụng mất dấu lần gửi chưa hoàn thành. TG-045 ghi thêm một dòng `outbox_event` trong cùng transaction tạo job và kết quả screening. Sau commit, ứng dụng thử gửi ngay. Nếu tiến trình dừng, relay khác có thể tìm lại sự kiện trong PostgreSQL.

Ví dụ, ứng viên tải CV thành công lúc broker mất kết nối. API trả HTTP 202, job vẫn `PENDING`, outbox ghi mã lỗi an toàn và thời điểm thử lại. Khi broker hoạt động, relay lấy lại sự kiện đến hạn. Nếu scheduler đã hoàn tất job trước đó, relay hủy sự kiện đang chờ.

## Thành phần và dữ liệu

- `ResumeService` tạo job phiên bản đầu tiên khi upload mới. Replay cùng idempotency key dùng lại kết quả cũ. `ScreeningService` tạo job phiên bản kế tiếp khi Admin phê duyệt Stage 2.
- `OutboxWriter` yêu cầu transaction đang hoạt động. `ResumeMessageCodec` tạo JSON có sáu trường. UUID của sự kiện cũng là `messageId` cho mọi lần gửi lại. Không đưa nội dung CV, tên tệp, khóa đối tượng hay thông tin liên hệ vào outbox.
- `OutboxRepository` thực hiện SQL có bind parameter. `OutboxRelayService` điều phối claim, gửi và ghi kết quả. `OutboxWakeup` xử lý `AFTER_COMMIT`. `OutboxRelayScheduler` quét theo lô và ngăn các lần quét trong cùng tiến trình chồng lên nhau.
- Khi xóa profile hoặc CV, D1/D2 khóa lần lượt các dòng job, screening, extraction rồi đến outbox. Trong bảng outbox, cả hai đường đều khóa theo `oe.id` tăng dần để tránh tranh chấp do thứ tự khóa khác nhau. D2 tìm job theo `resumeId` dù thiếu `profileId`. Consumer vẫn kiểm tra quyền xử lý vì message đã vào broker có thể đến sau khi thu hồi.

## Câu hỏi phỏng vấn

**Vì sao vẫn cần scheduler khi đã có AFTER_COMMIT?**

JVM có thể dừng sau khi PostgreSQL commit nhưng trước khi callback chạy. Callback giúp giảm độ trễ. Lịch quét phục hồi những sự kiện đến hạn. Khi broker mất kết nối kéo dài, scheduler của processing job vẫn có thể hoàn thành công việc từ DB.

**Hai relay có thể gửi cùng lúc không?**

Khi tranh chấp cùng một dòng, `FOR UPDATE OF oe SKIP LOCKED` cho phép một relay nhận việc. Relay tăng `generation`, tăng `attempts`, cấp lease theo đồng hồ DB rồi commit. Trong lúc chờ broker confirm, relay không giữ khóa SQL. Worker chậm chỉ được ghi kết quả nếu dòng vẫn `PUBLISHING`, đúng generation và lease còn hiệu lực. Khi lease hết hạn, có thể xảy ra gửi trùng.

**Nếu broker đã ACK nhưng tiến trình chết trước khi ghi PUBLISHED thì sao?**

Sau khi thu hồi lease và chờ backoff, relay có thể phát lại cùng `messageId` và `jobId`. Consumer claim đúng job và phiên bản. Generation, lease, source revision và khóa duy nhất của extraction bảo vệ kết quả cuối. Mục tiêu là một kết quả logic trong các ca kiểm thử đã định nghĩa. Không thể suy ra mọi lời gọi bên ngoài chỉ xảy ra đúng một lần.

**Tại sao có hai giới hạn retry?**

Relay thử gửi thông báo gốc tối đa năm lần theo mặc định, với backoff tăng từ một giây và trần 30 giây. Sau khi giao thành công, retry xử lý CV dùng bộ đếm và các tier của TG-044. Outbox `FAILED` chỉ phản ánh việc gửi. Trạng thái xử lý CV được lưu riêng trong `processing_job`.

**Vì sao bỏ qua job PROCESSING?**

Job đang có worker xử lý vẫn có thể phải chạy lại nếu worker chết. Trạng thái `PROCESSING` tự nó không làm mất sự kiện. Relay hủy sự kiện nếu phiên bản đã lệch, job đã kết thúc hoặc profile/CV bị thu hồi.

**Điều gì xảy ra nếu giảm giới hạn gửi lại trong lúc có sự kiện chờ?**

Ví dụ, sự kiện đã thử hai lần và còn một giờ backoff. Sau khi giới hạn giảm từ năm xuống hai, điều kiện claim sẽ luôn bỏ qua dòng đó. Pha 0 quét một lô theo thứ tự ID, bỏ qua dòng đã khóa và chuyển các sự kiện hết lượt sang `FAILED` với mã `ATTEMPTS_EXHAUSTED`. Relay tăng `generation` và không chờ đến hạn gửi.

**Làm sao chứng minh D2 đã xóa outbox trực tiếp?**

FK có `ON DELETE CASCADE`, nên đếm sau khi xóa job có thể che mất lỗi. Trong test PostgreSQL, mình gọi `purgeDerivedForResume(null, resumeId)` và kiểm tra số dòng outbox giảm từ một xuống không ngay trước câu lệnh xóa job. Lệnh xóa job thật vẫn chạy sau phép kiểm tra.

**Khi tải tăng, em đo gì?**

Theo dõi tuổi của sự kiện đến hạn lâu nhất, số lần thu hồi lease, thời gian confirm, tỷ lệ retry và độ sâu hàng đợi. Đối chiếu với số kết nối DB, parser slot và tốc độ consumer trước khi tăng batch hoặc số replica. Hai partial index phục vụ tìm việc đến hạn và lease hết hạn. Chưa có cam kết throughput hoặc p95 từ TG-045.

## Phạm vi bằng chứng

Ngày 23/12/2026, cả 12 ca live trên PostgreSQL 18 và RabbitMQ 4.4.2 đều đạt. Trong ca crash sau confirm, broker đã ACK. Test chủ động bỏ qua lần ghi `PUBLISHED` đầu tiên, cho lease của dòng thử nghiệm hết hạn rồi chờ backoff. Hai bản tin cùng ID vào queue, nhưng chỉ có một lần chạy Stage 2 và một extraction. Trong ca worker chậm, log ghi `FENCED_ABORTED` và toàn bộ dòng sau reclaim giữ nguyên.

Các ca này mô phỏng điểm ngắt rồi gọi relay thật. JVM và broker vẫn chạy trong quá trình thử nghiệm. Xem [báo cáo triển khai](IMPLEMENTATION-REPORT.md) để đối chiếu các phép đo. Chỉ dùng fixture tổng hợp và mock AI, chi phí USD 0.00 trên hạn mức USD 20.00.
