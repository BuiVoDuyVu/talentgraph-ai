# TG-046 v0.2.0 — Redis và khử trùng lặp embedding

## Cách trình bày trong phỏng vấn

Ứng dụng có hai nguồn lãng phí. Khi người dùng tìm cùng một câu ở hai chế độ semantic và hybrid, cả hai luồng đều cần vector truy vấn. Khi một công ty đăng nhiều tin cùng nội dung chuẩn hóa, mỗi tin có một `search_document` riêng. Tôi giữ cơ chế tái sử dụng vector hiện có trong PostgreSQL rồi thêm Redis để chia sẻ phần tính toán lặp lại trong phạm vi cho phép.

## Ba quyết định thiết kế

| Lớp | Phạm vi và thời gian sống | Điều kiện dùng lại |
| --- | --- | --- |
| `qemb` | Tài khoản ứng viên hoặc cặp công ty và tài khoản nhà tuyển dụng, 300 giây | Cùng văn bản đã chuẩn hóa và lọc, model space và số chiều. Chỉ cho phép mock khi cổng trả phí đóng. |
| `demb` | Một hồ sơ gắn với tài khoản sở hữu hoặc một công ty, 600 giây | Cùng hash nội dung, model space và số chiều. Hai tin cùng công ty có thể dùng chung vector. Hai hồ sơ khác nhau luôn tách biệt. |
| `srch` | Phạm vi người gọi và tập công việc hoặc hồ sơ, 60 giây | Cùng route, bộ lọc, chế độ, phiên bản xếp hạng, kích thước tập ứng viên, giới hạn trang và cursor. |

HMAC-SHA256 tách từng miền khóa. Người đọc danh sách khóa Redis không thấy câu tìm kiếm, UUID hay tên công ty. Với vector, ứng dụng kiểm tra MAC gắn với khóa, số chiều, giá trị hữu hạn và chuẩn khác 0. Với trang kết quả, ứng dụng chỉ giữ danh sách tham chiếu theo thứ tự, phiên bản, chế độ và cursor kế tiếp. AES-256-GCM dùng khóa dẫn xuất riêng, IV 96 bit mới mỗi lần và khóa Redis làm AAD. Nếu sao chép ciphertext sang phạm vi khác, bước xác thực sẽ thất bại.

## Luồng đọc và ghi

1. Xác thực phiên, quyền trên hồ sơ hoặc tư cách thành viên công ty. Đọc `revocation_cursor.last_sequence` trong snapshot được phép và kiểm tra journal. Kiểm tra cả bộ lọc và cursor trước khi đọc Redis.
2. Thực hiện I/O Redis ngoài giao dịch SQL. Khi trúng `srch`, mở trang rồi kiểm tra lại quyền trong snapshot mới. Nạp lại từng dòng qua `jobsByIds` hoặc `profilesByIds`, giữ đúng thứ tự và đối chiếu phiên bản.
3. Tin phải còn được công bố, được duyệt đúng phiên bản và thuộc công ty đang hoạt động. Hồ sơ phải còn hiệu lực, đồng ý cho tìm kiếm, có nguồn gốc synthetic hợp lệ và tài khoản ứng viên đang hoạt động. Nếu bất kỳ dòng nào sai, tính lại cả trang để giữ đúng thứ hạng và phân trang.
4. Với tài liệu, PostgreSQL được kiểm tra trước. Nếu cần tính lại, tra `demb` rồi mới gọi provider khi thiếu vector. Trước khi ghi, khóa chủ sở hữu bằng `FOR SHARE`, khóa `search_document` bằng `FOR UPDATE` và kiểm tra lại quyền, hash, phiên bản cùng model. Nếu có thay đổi trong lúc chờ, hủy kết quả cũ.

## Các câu hỏi thường gặp

**Vì sao không chỉ đặt TTL ngắn?** Một người vừa rút quyền hiển thị không thể chờ thêm 60 giây. `DiscoveryCacheInvalidationPort` đổi epoch sau commit khi xóa hồ sơ, xóa CV, rút đồng ý, khóa tài khoản, khóa công ty hoặc thu hồi thành viên. Các cập nhật projection và vector cũng đổi epoch của tập kết quả. Rollback không kích hoạt callback. Bản ghi cũ hết hiệu lực về mặt truy cập ngay khi khóa đổi và hết hạn vật lý theo TTL tối đa 900 giây.

**Nếu Redis loại khóa epoch hoặc mất kết nối thì sao?** Khi thiếu epoch, ứng dụng tạo mã ngẫu nhiên mới bằng thao tác có điều kiện. Nếu ghi vô hiệu hóa thất bại, tiến trình chặn tái sử dụng cho tới khi thay được thế hệ chung. Lỗi Redis hoặc payload hỏng cho phép quay về SQL và mock provider. Khi thiếu bằng chứng về quyền truy cập hoặc trạng thái journal, ứng dụng từ chối thao tác. API bảo vệ vẫn giữ `Cache-Control: no-store`.

**Vì sao cần kiểm tra SQL nếu đã có sequence?** Các lần xóa làm tăng sequence bền vững, kể cả khi thông báo Redis bị mất. Một số thay đổi như chỉnh sửa tin tuyển dụng đi qua luồng khác. Kiểm tra nguồn sở hữu sống giúp tránh trả lại đối tượng đã bị ẩn. Journal phát lại các tombstone còn thiếu trước khi hệ thống sẵn sàng.

**Vì sao một lượt xóa có thể ảnh hưởng đến người đang tìm việc ở công ty khác?** Journal ghi bền vững trước khi PostgreSQL commit. Nếu journal đã ở N + 1 mà snapshot vẫn thấy N, chênh lệch này có thể xuất hiện trong một giao dịch hợp lệ. Khi journal còn nguyên vẹn, ứng dụng bỏ qua Redis và tính lại từ dữ liệu đã được phân quyền. Nếu chênh lệch xuất hiện khi khôi phục trang, ứng dụng bỏ cả khóa trang và khóa vector cũ. Nếu phát hiện lúc chuẩn bị ghi, ứng dụng trả kết quả mà không lưu trang. Nếu journal hỏng hoặc SQL đi trước journal, API trả 503.

**Làm sao kiểm tra tình huống này mà không phụ thuộc tốc độ máy?** Giữ giao dịch thu hồi thành viên mở sau khi ghi journal. Trên một luồng độc lập, tìm việc bằng tài khoản khác và tạo embedding cho một tin. Kiểm tra HTTP 200, trạng thái `CREATED` và số lần đọc, ghi trang hoặc vector bằng 0. Sau đó rollback giao dịch thu hồi. Journal báo mất toàn vẹn cho đến khi đối soát xong. Test kiểm tra HTTP 503 trong khoảng này.

**Nếu tiến trình dừng sau SQL commit nhưng trước callback thì sao?** Một thao tác khóa tài khoản có thể không tạo tombstone. Vì vậy, mỗi lần đối soát thành công với DB đều đổi thế hệ chung trước khi báo sẵn sàng, kể cả khi không có mục nào để phát lại. Khi Redis lỗi, tiến trình chặn dùng lại cache cho đến khi đổi thế hệ thành công. Trong một giao dịch, mỗi phạm vi được gom vào một tập và chỉ cập nhật một lần sau commit.

**Vì sao cần giới hạn kết nối lại?** Khi mất mạng, một luồng thử kết nối, các luồng còn lại chuyển ngay sang SQL hoặc mock provider. Nếu kết nối thất bại, ứng dụng chờ ít nhất một khoảng timeout trước lần thử kế tiếp. Test dùng đồng hồ giả và hai luồng để kiểm tra giới hạn này mà không dựa vào thời gian chạy thực.

**Số đo có đại diện cho sản xuất không?** Bài thử dùng dữ liệu tổng hợp và cùng thứ tự đầu vào cho hai lượt. Đếm lời gọi thật qua `EmbeddingProviderPort.embed` với mock. Tách phần tạo lại embedding hồ sơ có chủ đích khỏi phần tìm kiếm lạnh và ấm. So sánh cả thứ tự và nội dung kết quả. Tỷ lệ giảm phụ thuộc mức lặp của dữ liệu. Số token mô phỏng không phải số token xuất hóa đơn. Xem [báo cáo triển khai](IMPLEMENTATION-REPORT.md) để đối chiếu số đo và giới hạn.

**Điểm cần cân nhắc khi mở rộng?** Đổi epoch cả tập giúp xử lý cả trang có bản ghi mới nhưng có thể giảm hit rate khi dữ liệu thay đổi liên tục. Việc đọc lại PostgreSQL vẫn có chi phí. Hai yêu cầu đồng thời cùng trượt cache có thể cùng tính một vector. Trước khi thêm cơ chế đồng bộ nhiều tiến trình, cần đo tải đồng thời, p95, tỷ lệ trượt và mức tranh chấp. TG-046 giữ kiến trúc modular monolith và không thay đổi chỉ mục hay schema.
