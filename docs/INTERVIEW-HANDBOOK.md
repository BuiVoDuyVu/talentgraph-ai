# Sổ tay phỏng vấn TalentGraph AI

## TG-005 v0.2.0 — Bốn câu hỏi từ vòng review

**Xóa CV có làm mất kỹ năng không?** Nếu chỉ chấp nhận gợi ý từ CV, kỹ năng vẫn phụ thuộc nguồn. Nếu chọn lưu độc lập, hệ thống giữ giá trị tự khai và bỏ liên kết, đoạn trích, vị trí bằng chứng. Xóa toàn bộ profile thu hồi cả hai loại và khóa việc chuyển stage của đơn ngay khi yêu cầu xóa được chấp nhận. Tách các assertion thành từng hàng giúp kiểm tra chủ sở hữu và lần theo nguồn. JSON có giới hạn phù hợp cho dữ liệu gợi ý chưa được chấp nhận.

**Vì sao biên nhận xóa cần cả owner và target?** Sau purge, khóa ngoại tới CV có thể đã NULL. Biên nhận vẫn có mã đối tượng bất biến và tài khoản sở hữu để trả trạng thái cho đúng người. Khi phục hồi từ backup cũ, cần nhật ký thu hồi ngoài snapshot để tránh mở lại dữ liệu đã xóa.

**Vì sao cập nhật FTS ngay nhưng để embedding chạy sau?** Người dùng cần tìm được tin vừa đăng dù provider đang ngừng hoạt động. Transaction ghi luôn nội dung từ khóa, còn vector chỉ hợp lệ nếu hash và model vẫn khớp. Chi phí là GIN phải cập nhật theo mỗi lần ghi. Exact search là baseline; cần đo recall và p95 ở TG-047/050 trước khi chọn HNSW. Vector toàn số 0 không dùng được cho cosine.

**Tại sao retry phải kiểm tra thời điểm và trạng thái đã ghi?** Worker chờ khóa có thể hết lease dù lúc bắt đầu transaction vẫn còn hạn. Kiểm tra bằng clock_timestamp() sau khi lấy khóa. Với lệnh chuyển stage, tra command_id sau kiểm tra quyền và trước so sánh revision để trả đúng kết quả lần đầu. Với chi phí, chỉ hủy ngay khoản HELD chắc chắn chưa gửi. Khi đã ghi DISPATCHING mà bị timeout, tiếp tục giữ tiền tới khi đối soát. Khóa trên job hoặc ngân sách có thể gây chờ khi tải cao; cần kiểm thử hai kết nối và đo tranh chấp trước khi thay thiết kế.

## TG-005 v0.1.0 — Thiết kế dữ liệu đang chờ nghiệm thu

**Vì sao cần cả unique constraint và row lock?** Hai request nộp đơn cùng mục đích phải quy về một đơn duy nhất cho cặp ứng viên–tin. Nhưng lệnh đóng tin chỉ sửa bảng job. Khóa duy nhất trên application không thể chặn việc đóng tin giữa lúc đọc và ghi. Thiết kế đề xuất cho hai lệnh dùng chung khóa trên job, rồi mới kiểm tra điều kiện tạo đơn trong transaction. Nếu đơn đã commit trước đó, lần gửi lại có quyền đọc vẫn lấy được kết quả cũ.

**Vì sao chưa chọn HNSW ngay?** Exact vector search tạo baseline có thể lặp lại trên cùng tập dữ liệu đủ quyền. Chỉ mục gần đúng có thể giảm latency nhưng tốn bộ nhớ, tăng chi phí ghi và có thể làm giảm recall khi lọc theo quyền. Muốn bảo vệ quyết định này khi phỏng vấn, cần đo cả recall lẫn p95 trên cùng corpus. Hiện mới có kiểm tra cấu trúc tài liệu và mô hình thứ tự sự kiện.

## TG-004 v0.1.0 đã nghiệm thu

Ví dụ để giải thích khi phỏng vấn: ràng buộc duy nhất trên cặp ứng viên–tin tuyển dụng giúp chống trùng đơn. Lệnh đóng tin và lệnh tạo đơn còn phải thống nhất thứ tự ghi, vì hai thao tác này tác động lên dữ liệu khác nhau. Kiến trúc đã duyệt cho phép dùng một PostgreSQL transaction. Việc chọn khóa, ràng buộc và cơ chế tuần tự hóa cụ thể nằm trong kế hoạch TG-005.

## TG-004 — Khi nào cần tách worker?

Đề xuất ban đầu chạy worker có giới hạn song song trong cùng JVM với API. PostgreSQL lưu job và lượt claim để việc xử lý có thể tiếp tục sau khi tiến trình khởi động lại. Lựa chọn này giúp một người vận hành được bản demo local, nhưng parser có thể tranh CPU và bộ nhớ với request. Khi triển khai, hãy đo tuổi job lâu nhất, số retry và p95 của API dưới cùng tải. Nếu worker làm chậm request hoặc cần cách ly parser mạnh hơn, có thể tách tiến trình mà vẫn giữ quy tắc claim và commit đã nghiệm thu. Hiện chưa có số đo runtime.

## Mốc nghiệm thu TG-003 v0.1.1

Product Owner đã nghiệm thu đặc tả ngày 29/11/2026. Khi phỏng vấn, có thể trình bày quy tắc đã chốt và tình huống cần kiểm thử. Ví dụ, một đơn đã ghi trước khi tin đóng có thể được đọc lại khi retry. Bằng chứng ở mốc này là use case và bảng trạng thái. Bằng chứng thực thi sẽ cần test kiểm tra cả số đơn lẫn số lần ghi lịch sử khi triển khai.

## TG-003 v0.1.1 — Retry sau khi tin đóng

**Client mất phản hồi, tin vừa đóng, có trả lỗi cho lần gửi lại không?** Trước hết kiểm tra quyền hiện tại và xem đơn cùng mục đích đã được ghi chưa. Nếu đã ghi, trả lại đơn đó. Nếu chưa ghi, quy tắc của tin đã đóng chặn việc tạo đơn mới. Nếu lần nào cũng kiểm tra tin còn mở trước, người dùng có thể nhận thông báo thất bại cho một đơn thực tế đã tồn tại. Đây là quyết định trong đặc tả. Khi triển khai cần tái hiện cả hai thứ tự commit và kiểm tra số bản ghi lịch sử.

## Phase 1 — Diễn giải thiết kế đang chờ nghiệm thu

**Đã làm gì?** Hai baseline sản phẩm và yêu cầu đã được nghiệm thu. TG-003 mô tả luật, luồng, trạng thái và quyền truy cập. Chứng cứ hiện tại là tài liệu. Chưa có class, module chạy thực tế hay benchmark.

**Nếu ứng viên bấm Apply hai lần thì sao?** Hai request có thể cùng đọc thấy chưa có đơn. Thiết kế dùng cặp candidate/job làm business identity và kiểm tra điều kiện nhận đơn khi ghi. Nếu server đã commit nhưng client mất phản hồi, retry trả kết quả cũ sau khi kiểm tra lại quyền. Khi triển khai, cần thử hai request đồng thời và trường hợp tin bị đóng giữa lúc đọc và ghi.

**Vì sao không giữ transaction khi gọi AI?** Thời gian phản hồi bên ngoài có thể dài và timeout không cho biết nhà cung cấp đã xử lý hay chưa. Thiết kế tách claim, lời gọi bên ngoài và commit kết quả. Worker phải kiểm tra claim còn hiệu lực và CV còn tồn tại. Đổi lại, hệ thống cần lưu trạng thái bền vững và có cách phục hồi.

**Mở rộng worker bằng cách nào?** Nhiều worker có thể cùng tìm việc nhưng chỉ claim hợp lệ được phép ghi kết quả. Trước khi khẳng định tăng throughput, cần đo với cùng dữ liệu, số worker và tải. RabbitMQ thuộc milestone sau.

**Một ví dụ về authorization?** Recruiter được xem đơn thuộc công ty mình. Khi ứng viên tắt discovery, recruiter không được dùng đường dẫn shortlist cũ để đọc profile. Hai quyền này có mục đích khác nhau.

**Giải thích ngân sách bằng con số.** Còn 1 USD và có hai request cùng cần 0,70 USD. Nếu cả hai cùng đọc số dư rồi gửi đi, tổng có thể lên 1,40 USD. Atomic reservation chỉ cho phép một request đủ hạn mức được gửi. Khi timeout, phải đối soát trước khi giải phóng khoản giữ.

Tài liệu để trình bày gồm [use cases](requirements/USE-CASES.md), [state transitions](requirements/STATE-TRANSITIONS.md) và [permission matrix](requirements/PERMISSION-MATRIX.md).

## TG-006 — Hợp đồng HTTP và quyền riêng tư

1. **Vì sao cần cả commandId và expectedRevision?** Khi mất phản hồi, client gửi lại đúng commandId để nhận sự kiện đã ghi. Nếu hai recruiter thực hiện hai quyết định khác nhau trên cùng revision, chỉ một quyết định được ghi. Lệnh còn lại nhận 409 và phải đọc lại hồ sơ đơn.
2. **Vì sao API trả 404 khi đoán ID của công ty khác?** Nếu có thể phân biệt ID tồn tại và ID sai, người dùng sẽ suy ra dữ liệu riêng. Đường dẫn chứa companyId giúp xác định công ty đang thao tác khi mở nhiều tab. Server vẫn kiểm tra membership ở lúc ghi. Candidate gọi chức năng admin nhận 403 ngay ở cấp vai trò.
3. **Vì sao dùng cursor?** Khóa sắp xếp cùng ID giúp đọc tiếp từ vị trí cuối, tránh phải bỏ qua nhiều hàng bằng offset. Kết quả có thể dịch chuyển khi thứ hạng hoặc quyền thay đổi. Mỗi trang phải kiểm tra quyền hiện tại. Upload cũng cần giới hạn dung lượng và số request nhận đồng thời để bảo vệ tài nguyên.
4. **Khi tìm kiếm không trả về ai, UI nên hiển thị gì?** Nếu truy vấn chạy thành công thì 200 với danh sách rỗng. Nếu chỉ còn keyword thì vẫn có thể trả 200 kèm KEYWORD_FALLBACK. Nếu cả hai nhánh lỗi, 503 cho phép UI mời thử lại. Trạng thái UNKNOWN của kỹ năng không chứng minh ứng viên thiếu kỹ năng đó.
5. **Xóa CV khác xóa profile thế nào?** D2 giữ dữ liệu được lưu độc lập rõ ràng, còn bằng chứng gắn với CV bị xóa. D1 đóng băng lịch sử đơn ngay khi thu hồi profile. Công ty chỉ đọc các trường nghiệp vụ tối giản. Client tra biên nhận cleanup bằng tài khoản ngay cả khi bản ghi nguồn đã bị purge.
6. **Tại sao biểu diễn USD bằng chuỗi sáu chữ số thập phân?** Đơn giá có thể nhỏ hơn một cent. Chuỗi giữ đúng độ chính xác giữa JSON và NUMERIC(14,6). Timeout của provider vẫn giữ phần ngân sách đã giữ chỗ, cho tới khi có kết quả đối soát.
7. **Vì sao duyệt nội dung job cần hai revision?** rowRevision bảo vệ lệnh ghi đồng thời. contentRevision xác định nội dung admin đã xem. Sửa nội dung xóa clearance cũ. Lỗi REVISION_CONFLICT trong cùng error envelope giúp frontend biết lúc cần tải lại.

Đây là thiết kế wire contract. Thời gian phản hồi, transaction trên PostgreSQL, phân quyền HTTP và khả năng chịu tải multipart cần đo trong các task triển khai.

## TG-006 — Bài học từ vòng review đầu

**Nếu hai admin cùng đọc trạng thái tài khoản, điều gì ngăn lệnh cũ ghi đè?** Cả hai gửi expectedSessionEpoch. Giao dịch đầu đổi trạng thái và tăng epoch, làm mất hiệu lực các phiên cũ. Lệnh đến sau nhận 409 và phải tải lại.

**Nếu hai đơn có cùng submittedAt thì phân trang thế nào?** Sắp xếp thêm theo ID giảm dần và giữ cả hai giá trị trong cursor. Chiều này khớp với index đã thiết kế. Hiệu năng thực tế cần xác minh bằng execution plan trên PostgreSQL.

## TG-007 — Từ CV đến kết quả tìm kiếm

1. **Vì sao phải đếm code point?** Một ký tự ngoài BMP chiếm hai đơn vị UTF-16 trong Java. Thay từng code point nhạy cảm bằng một ký tự mặt nạ giữ nguyên tọa độ bằng chứng; bỏ qua mọi đoạn cắt qua mặt nạ.
2. **Có JSON hợp lệ thì tin được kỹ năng không?** Schema kiểm tra hình dạng. Validator còn đối chiếu đoạn văn bản, loại dữ liệu và bằng chứng; mục không được chứng minh chuyển thành unknown. Thiếu bằng chứng không phải là ứng viên xác nhận thiếu kỹ năng.
3. **Hai bộ máy tìm kiếm có thang điểm khác nhau thì hợp nhất thế nào?** RRF dùng thứ hạng duy nhất của mỗi ID trong từng danh sách. Hai kết quả cùng tổng điểm được xếp theo ID; k=60 là cấu hình ban đầu cần đánh giá bằng tập có nhãn.
4. **Tại sao timeout vẫn chiếm ngân sách?** Nhà cung cấp có thể đã nhận request. Giữ UNCERTAIN và đối soát trước khi giải phóng. Mỗi lần thử mới cần hạn mức riêng và tiền giữ chỗ làm tròn lên tới micro-USD.
5. **Vì sao chọn parser Java và mock?** Dùng cùng modular monolith giảm công vận hành. Mock kiểm tra được validator và trạng thái mà không tốn tiền. Giới hạn CPU/heap trong JVM vẫn cần test bằng fixture; kết quả mock chưa đo chất lượng của mô hình thật.

**Vì sao model trả quote thay vì tự đếm ký tự?** Server tìm đúng một vị trí khớp trong cửa sổ đã che thông tin. Nếu quote lặp, lineIndex có thể xác định dòng chứa bằng chứng. Server loại quote còn mơ hồ trong dòng đó, giao với vùng che hoặc không xuất hiện. Cộng baseOffset ở đơn vị code point để trả tọa độ tuyệt đối.

## TG-008 v0.1.0 — Thiết kế bảo mật

### Vì sao cần kiểm tra session_epoch khi JWT đã có chữ ký?

Chữ ký chứng minh token do hệ thống cấp. Identity còn phải kiểm tra account.enabled, epoch và thời hạn của session để lệnh khóa tài khoản có hiệu lực ngay. Mỗi request tốn thêm một indexed lookup. Access token giữ trong memory, refresh cookie có HttpOnly để JavaScript không đọc được. Origin check bảo vệ thao tác refresh.

### Hai tab cùng dùng refresh token cũ thì chuyện gì xảy ra?

Transaction đầu khóa account rồi session và đổi credential. Transaction sau nhận ra digest đã dùng, tăng session_epoch rồi commit trước khi trả 401. Cả token vừa cấp cũng mất hiệu lực. Single-flight giữa các tab giảm trường hợp người dùng phải đăng nhập lại.

### Làm sao chặn cross-company IDOR và vẫn giải thích được lỗi cho ứng viên?

Server kiểm tra 401 cho phiên, 403 cho role, 409 nếu Self thiếu live profile, sau đó 404 cho target thuộc tenant khác hoặc bị ẩn. Cùng một predicate áp dụng cho count, cursor và write. Runtime chỉ có INSERT trên audit_event. Nếu ghi audit thất bại, moderation rollback. Khóa chung khi thay đổi tập admin giúp hai request đồng thời không thể vô hiệu hóa admin cuối cùng.

### Vì sao restore có thể làm lộ hồ sơ đã xóa?

Snapshot cũ có thể vẫn chứa object và vector. Operator kiểm tra journal ngoài snapshot với checkpoint độc lập, replay tombstone theo sequence, rồi thử đọc lại trước khi mở traffic. Thiếu đoạn cuối thì hệ thống tiếp tục ở maintenance mode, kể cả khi PostgreSQL khởi động thành công.

### Public demo xác minh nguồn dữ liệu thế nào?

Seeder xác minh chữ ký của manifest và ràng buộc profile với account, ID và nội dung. Tự khai syntheticFixture không đủ để bật discovery. TG-053 chỉ phục vụ dữ liệu đã seed qua các route TG-006 hiện có. Edge và API đều chặn multipart upload.

### Đổi HMAC key khi worker đang retry có hậu quả gì?

Một processing_job_id có thể sinh operation_key mới khiến ledger coi retry là lần chi khác. Operator đóng paid gate, đợi xử lý hết retry và đối soát uncertain hold trước khi đổi khóa. Crash sau khi dispatch giữ nguyên hold. Các trả lời này mô tả thiết kế. Python chỉ kiểm tra mô hình, các phép thử trên Spring, PostgreSQL và trình duyệt còn NOT_VERIFIED.

### TG-008 v0.2.0 — Nếu journal đã fsync nhưng PostgreSQL chưa commit thì sao?

Khi khởi động, service giữ /ready ở 503, kiểm tra chuỗi MAC đến checkpoint độc lập rồi áp dụng lại tombstone và lưu cursor trong cùng transaction. MAC bao gồm sequence và action_type vì đổi DELETE_PROFILE thành OPT_OUT_PROFILE sẽ giữ lại dữ liệu đáng lẽ phải xóa. Python kiểm tra được phép sửa này. Thử nghiệm crash recovery trên PostgreSQL thuộc TG-054.

## TG-009 — Bốn câu hỏi kiến trúc

1. Vì sao chọn modular monolith? Tuyển dụng và kiểm duyệt cần transaction chung. Bảy module vẫn có chủ thể ghi riêng cho mỗi entity.
2. Vì sao giữ exact search? Cần baseline trên cùng tập kết quả hợp lệ để đo recall và latency trước khi thêm ANN index.
3. Vì sao kiểm tra lease ngay lúc ghi? Worker có thể chờ khóa tới sau khi hết hạn. Kiểm tra clock_timestamp và generation ngay khi publish chặn kết quả cũ.
4. Vì sao timeout vẫn giữ tiền? Provider có thể đã xử lý. Giữ toàn bộ khoản dự phòng đến khi đối soát được kết quả để tránh chi hai lần.

## TG-009 — Các tình huống kiểm chứng

**Vì sao giữ modular monolith và PostgreSQL chung?** Một transaction có thể cập nhật stage cùng audit history. Tách dịch vụ hoặc vector store buộc hai bên đồng bộ quyền sau opt-out. Ở TG-047/050, so sánh API p95, throughput, query plan và recall trên cùng corpus khi worker bật và tắt. Chỉ xem xét tách khi số đo cho thấy nhu cầu scale độc lập hoặc isolation.

**Worker cũ thức dậy sau khi hết lease thì sao?** SKIP LOCKED phân phối công việc. Khi publish, generation và lease_until theo database clock phải còn hợp lệ dù chưa có worker khác nhận job. TG-025 thử dừng worker giữa claim và commit.

**Restore bản sao trước lúc xóa profile có làm dữ liệu hiện lại không?** D1 đóng băng đơn, D2 quy định dữ liệu nào phụ thuộc nguồn. Khi restore, service giữ readiness đóng, xác minh MAC chain với checkpoint độc lập rồi replay các revocation. TG-054 thử thiếu phần cuối journal và thử replay lặp.

**Vì sao xác minh JWT lại cần đọc database?** Chữ ký xác nhận token đã được cấp. Live session_epoch mới cho biết quyền hiện tại. Khi refresh token đã dùng bị phát lại, việc tăng epoch thu hồi cả successor. TG-016 thử hai lần refresh tranh chấp.

**Timeout sau dispatch xử lý ngân sách ra sao?** Giữ nguyên worst-case hold ở UNCERTAIN. Operator đối soát rồi mới settle hoặc release theo bằng chứng. TG-026/029 thử hai admission cùng lúc bằng mock để kiểm tra một khoản tiền không bị cam kết hai lần.

Đây là design rationale. Mọi số đo latency, throughput, recall và kết quả concurrency, restore, security runtime đều là NOT_VERIFIED.

### TG-010 — UI/UX và kiến trúc frontend

**Vì sao dùng semantic tokens cho Tailwind và shadcn/ui?** Một badge lấy nền, viền và chữ từ cùng nhóm token. Khi màu cảnh báo đổi, chỉ cập nhật theme và kiểm tra lại contrast của cặp màu. Từng component vẫn giữ đúng ý nghĩa và icon.

**Tại sao Skill Gap Analysis cần UNKNOWN?** Nếu CV không nhắc đến kỹ năng, hệ thống thiếu bằng chứng để kết luận. Chỉ MANUAL mới xác nhận CONFIRMED_MISSING. Với D2, ACCEPT_FROM_CV giữ liên kết bằng chứng, còn KEEP_INDEPENDENTLY ghi nhận lựa chọn độc lập và bỏ trích dẫn.

**Khi nào hiển thị empty state của tìm kiếm?** Với 200 có danh sách rỗng, giữ bộ lọc và gợi ý điều chỉnh. Với 200 KEYWORD_FALLBACK, hiển thị chế độ suy giảm kể cả khi vẫn có kết quả. Với 503 SEARCH_UNAVAILABLE, giữ truy vấn để người dùng retry.

**D1 ảnh hưởng thế nào đến recruiter pipeline?** Khi profile bị thu hồi, chỉ hiển thị lịch sử tối giản và khóa stage command mới. Khi ứng viên chỉ opt-out, phải loại họ khỏi discovery và shortlist nhưng recruiter vẫn có thể chuyển stage hợp lệ trên hồ sơ ứng tuyển hiện có.

**Kiểm tra accessibility khi chuyển sang mobile ra sao?** Dùng Playwright kiểm tra focus khi mở và đóng drawer, keyboard order và reflow ở 390×844. Chạy axe-core và kiểm tra thủ công thông báo lỗi bằng screen reader. Các kết quả runtime hiện là NOT_VERIFIED.

### TG-011 — Git và quản lý cấu hình

1. **Vì sao cần .gitattributes trước commit đầu?** Git có thể chuẩn hóa CRLF thành LF khi staging. Với tài liệu đã nghiệm thu theo SHA-256, quy tắc -text giữ nguyên byte qua checkout.
2. **.gitignore bảo vệ secret đến đâu?** Nó lọc untracked files khi staging. Tệp đã tracked vẫn có thể chứa secret, nên phải kiểm tra staged diff và chạy secret scan.
3. **Vì sao đặt repo-local identity?** Commit lưu cả author và committer. Kiểm tra effective identity trước commit giúp phát hiện biến môi trường ghi đè user.email.
4. **Mock default và .env.example giúp gì?** Template công bố tên biến và placeholder. Paid dispatch mặc định tắt để kiểm thử local không phát sinh phí.
5. **Vì sao hạn chế reset --hard và force push?** Reset có thể làm mất thay đổi trong working tree. Force push có thể thay lịch sử mà reviewer đã đối chiếu. Commit sửa lỗi mới giữ được audit trail.

### TG-012 — Spring Boot modular monolith

1. **Vì sao chọn modular monolith?** Bảy module có ranh giới sở hữu dữ liệu riêng và dùng chung một đơn vị triển khai. Nhóm có thể thay đổi logic của một module mà chưa cần vận hành nhiều service. Khi tăng tải, cần đo bottleneck trước khi quyết định tách service.
2. **Liveness và readiness trả lời hai câu hỏi nào?** Liveness cho biết tiến trình còn phục vụ HTTP. Readiness tổng hợp các ReadinessIndicator để quyết định instance có thể nhận traffic hay chưa. Khi dependency lỗi, client nhận 503 và Retry-After 5 giây, còn tên dependency được giữ nội bộ.
3. **Error envelope bảo vệ dữ liệu đầu vào thế nào?** FAIL_ON_UNKNOWN_PROPERTIES phát hiện field ngoài contract. Response dùng route template, chỉ trả field và code cho lỗi validation, và đặt Cache-Control no-store để tránh lưu lỗi vào cache.
4. **Vì sao foreign preflight cần xử lý tại CorsProcessor?** Spring MVC có thể từ chối OPTIONS trước khi vào controller. Tại điểm từ chối, processor ghi trực tiếp HTTP 403 và serialize ApiErrorResponse bằng ObjectMapper chung để giữ đúng contract.
5. **Vì sao phải dọn MDC trong finally?** Tomcat tái sử dụng thread. Nếu request ném exception mà correlationId còn trong MDC, log của request kế tiếp có thể mang nhầm UUID. Filter dọn MDC cả khi xử lý thành công lẫn khi phát sinh lỗi.

## TG-013 · React, TypeScript, Tailwind và accessibility

**Vì sao tách CSS custom properties khỏi Tailwind utility?** Mỗi giá trị thiết kế có một nguồn trong tokens.css. Tailwind ánh xạ màu, bán kính và shadow sang var(--tg-*), nên có thể rà contrast hoặc đối chiếu cả 35 giá trị với bản đã duyệt.

**TypeScript xử lý lỗi API thế nào khi JSON đến từ mạng?** Kiểu generic mô tả dữ liệu thành công ở thời điểm biên dịch. Với lỗi, client kiểm tra cấu trúc runtime, giữ correlationId và Retry-After để tra cứu hoặc cân nhắc thời gian thử lại. Lỗi mạng trả thông báo an toàn. HTTP 200 với KEYWORD_FALLBACK vẫn là kết quả hợp lệ.

**Vì sao dùng Vite proxy với cookie SameSite=Strict?** Trình duyệt gọi /api/v1 trên origin của frontend. Vite chuyển tiếp sang backend cổng 8080. Cookie theo quy tắc của trình duyệt, còn backend chịu trách nhiệm kiểm tra quyền.

**React tránh cập nhật trạng thái cũ sau khi unmount thế nào?** Effect tạo AbortController riêng cho từng lần gọi. Cleanup hủy request và callback kiểm tra signal trước khi cập nhật. Nút Retry khởi tạo lần kiểm tra mới sau lỗi.

**Kiểm tra keyboard accessibility của drawer thế nào?** Dùng Tab tới nút mở, kiểm tra focus bị giới hạn trong native modal, nhấn Escape và kiểm tra focus trở về nút mở. RTL kiểm tra handler và focus return; Antigravity kiểm tra hành vi trình duyệt thật ở 390×844.

## TG-014 · PostgreSQL, Flyway và pgvector

**Vì sao Flyway và ứng dụng dùng hai role?** Migrator sở hữu schema và áp dụng DDL theo thứ tự phiên bản. Runtime chỉ có các quyền phục vụ nghiệp vụ. Flyway kiểm tra checksum để phát hiện migration đã áp dụng bị sửa.

**D1 và D2 khác nhau thế nào khi xóa dữ liệu?** Với D1, giao dịch purge xóa cả profile_id và submission_intent_digest nhưng giữ stage cuối. Với D2, fact lấy từ CV cần extraction_id và evidence_path. Chỉ khi chủ sở hữu lưu độc lập mới ghi OWNER_AUTHORED và bỏ cả hai liên kết bằng chứng.

**Tại sao dùng FK ghép cho cleanup?** Hai FK đơn có thể cùng trỏ đến những hàng tồn tại nhưng resume lại thuộc profile khác. Cặp (profile_id, resume_id) phải khớp cùng một hàng resume khi cả hai còn giá trị.

**pgvector phối hợp với full-text search thế nào?** GIN trên tsvector hỗ trợ tìm từ khóa theo loại nguồn. Toán tử <=> tính cosine distance cho vector tương thích. CHECK kiểm tra số chiều lúc ghi. TG-047 sẽ đo recall và độ trễ trước khi chọn ANN index.

**Kiểm chứng quyền audit thế nào?** Đăng nhập bằng runtime role, tạo UUID phía ứng dụng và INSERT. Đọc lại qua audit_event_redacted. Thử SELECT, UPDATE và DELETE trên bảng gốc, kiểm tra SQLSTATE 42501. Savepoint cho phép tiếp tục kiểm tra sau lỗi mà vẫn rollback toàn bộ fixture.

## TG-015 — Docker Compose cục bộ

**Vì sao PostgreSQL 16 trong Compose chạy cùng PostgreSQL 18 trên Windows được?** PostgreSQL 16 lắng nghe trên bridge nội bộ. Backend kết nối qua DNS `postgres:5432`. Host vẫn dùng cổng 5432 cho PostgreSQL 18.

**Multi-stage build thay đổi runtime image như thế nào?** Maven và Node biên dịch ở build stage. Runtime stage chỉ nhận JAR hoặc thư mục dist, nên không cần mang compiler và dependency phục vụ build vào container chạy ứng dụng.

**Non-root backend ghi dữ liệu ở đâu?** Dockerfile cấp quyền hai thư mục storage và journal cho user talentgraph trước khi chuyển USER. Named volume mới nhận quyền từ mount point. Nếu volume cũ sai owner, phải kiểm tra quyền trước khi xử lý lỗi ghi.

**Vì sao Nginx chuyển tiếp /api/ cùng origin?** Browser gửi request tới cùng scheme, host và port đã phục vụ SPA. Nginx phân biệt đường dẫn API với client route và proxy tới backend qua DNS nội bộ. API trả lỗi vẫn có security headers và no-store.

**Healthcheck nào cho biết hệ thống sẵn sàng?** pg_isready qua TCP kiểm tra PostgreSQL đã nhận kết nối. Backend phải trả thành công ở /api/v1/ready trước khi Compose khởi động frontend. Cần kiểm tra cả đường dẫn qua Nginx để phát hiện proxy cấu hình sai.

## TG-016 — Authentication và RBAC

**Vì sao dùng tryAcquire trước Argon2id?** Mỗi phép hash yêu cầu vùng nhớ 64 MiB. Hai permit giới hạn số phép tính đồng thời. Request thứ ba nhận 503 và Retry-After trước khi cấp phát. Login không tồn tại vẫn thực hiện dummy hash cùng chi phí.

**Ed25519 xác minh điều gì?** Server chọn public key từ kid trong key ring cục bộ, kiểm tra EdDSA, chữ ký, issuer, audience, thời hạn và các claim định kiểu. Chỉ server có private key mới ký được access token. Khi đổi khóa, giữ public key cũ đến hết thời hạn token.

**Tại sao refresh replay phải commit trước khi trả 401?** Hai transaction khóa account rồi session theo cùng thứ tự. Lần đầu thu hồi session và tạo session kế thừa deadline. Lần sau nhìn thấy revoked trong epoch còn hiệu lực nên tăng epoch. Ném exception trước commit sẽ rollback việc vô hiệu hóa. Kiểm tra Origin hoặc Referer bảo vệ thao tác dùng cookie khỏi CSRF.

**Vì sao GET /me vẫn cần PostgreSQL?** Chữ ký không phản ánh việc sign-out, disable hoặc đổi role vừa xảy ra. Join theo sid và accountId kiểm tra epoch, deadline, role và trạng thái. Khi DB lỗi, trả 503 để giữ quyền truy cập ở trạng thái đóng.

**Tại sao khóa từng account chưa đủ cho last-admin guard?** Hai transaction có thể khóa hai admin khác nhau rồi cùng đếm được hai người. Transaction advisory lock dùng chung tuần tự hóa cả phép đếm lẫn thay đổi. Khi chỉ còn một enabled admin, thao tác tiếp theo nhận 409.

**Khi tăng số replica cần xem lại gì?** Mỗi instance có token bucket và hai permit riêng. Tổng lưu lượng cho phép tăng theo số replica. Production phải chia sẻ key ring để mọi instance xác minh cùng một grant; TG-046 kiểm tra quota phân tán.

## TG-017 — CI và Phase 2 Demo #1

**Vì sao đặt governance trước ba job còn lại?** Nếu sai quyền, baseline bị đổi hoặc guard phát hiện paid AI, workflow dừng trước khi chạy ứng dụng. Sau đó backend, frontend và Compose có thể chạy song song. Concurrency theo ref hủy lượt build cũ khi cùng nhánh có commit mới.

**Service container kiểm tra điều gì mà MockMvc chưa kiểm tra được?** Flyway chạy trên PostgreSQL 16 thật với extension vector. Migrator sở hữu schema, application dùng role hạn quyền. Sai grant hoặc migration lỗi sẽ làm integration test thất bại. Mỗi job khởi tạo database và mật khẩu riêng nên hai nhánh không chia sẻ dữ liệu.

**Vì sao cần cả Gitleaks và Trivy?** Gitleaks tìm dấu hiệu credential trong file. Digest đã duyệt chỉ được miễn khi khớp cả giá trị lẫn đường dẫn verifier. Trivy đọc Dockerfile để phát hiện sai cấu hình HIGH hoặc CRITICAL trước khi build image.

**Làm sao chứng minh telemetry vẫn truy vết được khi che credential?** Test gắn ListAppender, gửi password, Bearer JWT và refresh cookie có marker riêng, rồi kiểm tra log và MDC qua các mã 201, 401, 403, 422 và 200. Correlation ID phải khớp response ngay trong request và biến mất khỏi MDC sau khi request kết thúc.

**Làm sao bảo đảm chi phí AI bằng 0 trong CI?** Guard kiểm tra mock mode, paid dispatch tắt, key rỗng và lifetime cap đúng cấu hình. Ba job phụ thuộc guard. Mức cap USD 10 là trần lịch sử của giai đoạn V1.x (TG-017), sau đó được Product Owner nâng lên trần tối đa **USD 100.00** qua forward-only migration `V7` trong `CR-001` (vẫn giữ mock mặc định USD 0.00). Mỗi lần sử dụng dịch vụ trả phí vẫn cần owner duyệt riêng.


## TG-018 — Candidate Profiles, D2 Fact Provenance, Privacy & Admin Controls

**Tại sao kiểm tra JWT ở Security Filter là chưa đủ cho các write transaction trong TG-018?** Trong môi trường concurrent, một request hợp lệ ở bước filter có thể chờ lock DB trong khi tài khoản vừa bị Admin disable hoặc session vừa logout/xoay `session_epoch`. Nếu không kiểm tra lại dưới lock, write transaction sẽ commit với quyền đã bị thu hồi (TOCTOU race). Do đó mọi mutation của `ProfileService` và `AdministrationService` gọi `AccountModerationPort.requireLiveUnderLock` khóa `account -> session` theo đúng thứ tự `TG-005`, kiểm tra lại `enabled`, `role`, `session_epoch`, `revoked_at IS NULL` và `expires_at > clock_timestamp()` sau khi nhận lock (riêng `toggleEnabled` khóa `actor` và `target` theo thứ tự UUID tăng dần dưới `pg_advisory_xact_lock(840016)` để chống deadlock).

**Cơ chế D2 Fact Provenance và xác thực `evidencePath` hoạt động như thế nào để chống lộ dữ liệu chéo và đảm bảo quyền xóa CV?** Khi ứng viên chọn `ACCEPT_FROM_CV`, hệ thống kiểm tra quyền sở hữu `profile_fact` trước (`404 NOT_FOUND` theo thứ tự A1), rồi khóa `resume -> processing_job -> extraction` (`FOR SHARE`), xác minh `resume.profile_id` trùng chủ hồ sơ, `revoked_at IS NULL`, `processing_job.state = 'COMPLETED'`, `extraction.source_revision = resume.source_revision`, và parse nghiêm ngặt JSON Pointer `^/suggestions/(0|[1-9][0-9]*)/evidence/(0|[1-9][0-9]*)$` trỏ tới span có `0 <= start < end`. Chỉ khi ứng viên chủ động chọn `KEEP_INDEPENDENTLY` (hoặc tạo `MANUAL`), hệ thống mới lưu `OWNER_AUTHORED` và xóa sạch `extraction_id`/`evidence_path`; chỉ `MANUAL` mới được phép khẳng định `CONFIRMED_MISSING` (tránh AI hoặc omission suy diễn sai thành thiếu kỹ năng).

**Vì sao `GET /api/v1/profile` dùng `REPEATABLE_READ` và `DELETE /api/v1/profile/facts/{factId}` trả `ETag` trên `204 No Content`?** Dưới mức mặc định `READ COMMITTED`, hai câu `SELECT` liên tiếp trên `profile` và `profile_fact` có thể đọc hai snapshot khác nhau (torn read: trả danh sách `facts` của revision `N+1` nhưng gán `ETag: "N"`). `REPEATABLE_READ` chỉ đọc một MVCC snapshot nhất quán của PostgreSQL mà không giữ write lock. Khi xóa liên tiếp nhiều fact, client dùng `apiFetchWithMeta` đọc đúng header `ETag` do server trả về trên `204` và gửi lại làm `If-Match` ở lệnh xóa kế tiếp, ngăn ghi đè mù (lost update) khi có chỉnh sửa đồng thời từ tab khác.

**Làm sao thiết kế keyset cursor an toàn và đảm bảo tính nguyên tử (atomicity) giữa kiểm duyệt tài khoản với `audit_event`?** `KeysetCursor` mã hóa base64url (tối đa `2048` ký tự) và ký `HMAC-SHA-256` ràng buộc `(callerScope, route, filtersHash, sort, rankingVersion)` kèm so sánh constant-time (`MessageDigest.isEqual`), từ chối cursor rỗng/sửa đổi/dùng chéo admin với `400 INVALID_CURSOR`. Ở lớp kiểm duyệt, `AdministrationService.moderateAccount` chạy `accounts.toggleEnabled(...)` và `audit.recordEvent(...)` (`Propagation.MANDATORY`, lệnh `INSERT` thuần không có `RETURNING` để tương thích quyền `INSERT`-only của `talentgraph_app`) trong cùng một transaction: nếu ghi audit lỗi, thay đổi `enabled` và `session_epoch` tự động rollback toàn bộ; việc đọc audit chỉ đi qua view `audit_event_redacted` với khoảng `[from, to)` có biên thời gian hợp lệ.

**Cơ chế bảo vệ privacy khi ứng viên bật `discoveryOptIn` hoặc chỉnh sửa hồ sơ synthetic là gì?** `POST /api/v1/profile` luôn bỏ qua cờ `syntheticFixture: true` do client tự khai báo và khởi tạo `synthetic_fixture = false`, `discovery_opt_in = false`. Chỉ hồ sơ synthetic do seeder offline xác thực bằng HMAC-SHA-256 trên mảng JSON chuẩn hóa các trường nội dung mới được phép bật `discoveryOptIn = true`; mọi nỗ lực bật trên hồ sơ chưa xác thực bị từ chối fail-closed với `422 INVALID_VALUE` và `0` bản ghi thay đổi. Ngược lại, ngay khi ứng viên tắt opt-in hoặc sửa nội dung vượt khỏi bản đã xác thực, hệ thống xóa `fixture_provenance_hash`, tắt `discovery_opt_in` và xóa đồng bộ `search_document` (cascade `embedding`) ngay trong cùng transaction.


## TG-019 — Company & Job Management, Moderation & Public Browse

**Vì sao bảng `job` tách hai số phiên bản `row_revision` và `content_revision` thay vì dùng một cột `version` duy nhất?** `row_revision` là optimistic lock cho mọi thay đổi trạng thái/metadata trên hàng `job` (chặn lost update giữa các request đồng thời như Recruiter bấm Publish cùng lúc Admin bấm Suppress), trong khi `content_revision` chỉ tăng khi Recruiter chỉnh sửa nội dung tin tuyển dụng (`PUT /companies/{companyId}/jobs/{jobId}`). Lệnh duyệt nội dung (`POST /admin/jobs/{jobId}/clearance`) ghi `cleared_content_revision = content_revision` và tăng `row_revision` nhưng giữ nguyên `content_revision`. Nhờ vậy, nếu Recruiter sửa tin sau khi Admin duyệt, `content_revision` tăng làm `cleared_content_revision` trở nên lỗi thời và bị xóa về `NULL`, chặn đứng việc công khai nội dung chưa qua kiểm duyệt (cũng được ép cứng bằng `CHECK` constraint ở PostgreSQL).

**Tại sao `GET /api/v1/jobs` dùng `INNER JOIN search_document` kèm `sd.job_id IS NOT NULL AND sd.source_revision = j.content_revision` và so sánh tuple `(j.published_at, j.id) < (?, ?)`?** Thứ nhất, partial GIN index `search_job_fts` trên `search_document(fts_vector)` có điều kiện `WHERE job_id IS NOT NULL`; viết tường minh `sd.job_id IS NOT NULL` và không bọc `COALESCE` quanh `sd.fts_vector` giúp PostgreSQL planner sử dụng trực tiếp GIN index. Thứ hai, ràng buộc `sd.source_revision = j.content_revision` loại bỏ ngay mọi bản ghi projection cũ không đồng bộ. Thứ ba, so sánh row-value tuple `(j.published_at, j.id) < (?, ?)` với `OffsetDateTime` UTC (thay vì `OR` hoặc `java.sql.Timestamp` phụ thuộc timezone JVM) cho phép PostgreSQL quét trực tiếp B-tree index `job_published_page (published_at DESC, id DESC)` ổn định và không sai lệch giờ mùa hè (DST).

**Hệ thống xử lý tranh chấp đồng thời (race condition) giữa Recruiter `publishJob` và Admin `suppressJob` hoặc `toggleCompanyEnabled(false)` như thế nào để không deadlock và không rò rỉ dữ liệu?** Mọi luồng ghi tuân thủ nghiêm ngặt thứ tự khóa chuẩn `TG-005`: `account -> session -> company -> membership -> job -> search_document -> audit_event`. Trong race `publish` vs `suppress`, cả hai đều khóa `company (FOR SHARE)` rồi `job (FOR UPDATE)` — đúng một bên thắng (`200`), bên thua nhận `409 REVISION_CONFLICT`, và `search_document` đồng bộ 100% với trạng thái cuối. Trong race `publish` vs `disable company`, `disable company` khóa `company (FOR UPDATE)` rồi khóa các `job` theo thứ tự `id ASC FOR SHARE` và xóa `search_document` theo `id ASC FOR UPDATE` qua `DiscoveryProjectionPort` (giữ ranh giới module sạch, Discovery không truy vấn bảng `job`): nếu disable thắng trước thì publish nhận `404`; nếu publish thắng trước thì disable chạy kế tiếp sẽ xóa ngay `search_document` và chặn public browse/detail.

**Trong React (`RecruiterWorkspace`), vì sao đưa `selectedCompanyId` vào dependency array của `useCallback` kết hợp `useEffect` lại là lỗi nghiêm trọng, và cách khắc phục chuẩn là gì?** Khi `loadCompanies` phụ thuộc `selectedCompanyId` và `useEffect` gọi `loadCompanies`, mỗi lần đổi công ty hoặc tạo công ty mới sẽ làm `loadCompanies` đổi reference, kích hoạt lại `useEffect`, gọi thừa API, nháy trạng thái loading và có thể ghi đè mất công ty vừa tạo nếu nó không nằm ở trang đầu `id ASC`. Cách chuẩn là lưu ID công ty đang chọn qua `useRef` (hoặc truyền tham số tường minh `preferredId`), để `useEffect` chỉ tải lần đầu, xóa ngay danh sách `jobs` cũ khi chuyển công ty và dùng bộ đếm tuần tự `jobsSeqRef` loại bỏ mọi response trả về trễ (out-of-order).


## TG-020 — Saved Jobs, Idempotent Apply & Cross-Tab UI Safety

**Tại sao lệnh nộp đơn (`POST /jobs/{jobId}/applications`) phải khóa `job FOR UPDATE` và kiểm tra đơn đã tồn tại trước khi kiểm tra trạng thái `PUBLISHED` của tin tuyển dụng?** Nếu hai request xảy ra đồng thời — ứng viên nộp đơn đúng lúc recruiter đóng tin (`POST .../close`) — khóa duy nhất `(profile_id, job_id)` trên bảng `application` không đủ để tuần tự hóa với lệnh `UPDATE job`. Cả hai giao dịch đều phải lấy khóa `job FOR UPDATE` theo đúng thứ tự chuẩn `TG-005` (`account -> session -> company -> profile -> job`). Trong vùng khóa đó, server kiểm tra cặp `(profile_id, job_id)` trước: nếu ứng viên đã nộp đơn thành công nhưng bị rớt mạng lúc nhận phản hồi, lần gửi lại với cùng `submissionIntentDigest` (`SHA-256` chuẩn `apply-v1` so sánh constant-time) sẽ trả `200 OK` cùng `applicationId` cũ kể cả khi tin vừa bị đóng sau đó; nếu đổi `Idempotency-Key` hoặc `contentRevision`, trả `409 INTENT_CONFLICT`; còn nếu là đơn mới mà tin đã đóng/ẩn, trả `404 NOT_FOUND` trước khi kiểm tra `409 REVISION_CONFLICT` để không làm lộ tin ẩn.

**Tại sao thứ tự kiểm tra `lockLiveProfileIdShared` trước khi trả `404` và phạm vi cursor gắn `profileId` lại quan trọng trong TG-020?** Theo quy tắc A1 (`401 -> 403 -> 409 INVALID_STATE -> 404`), ứng viên chưa có hoặc vừa bị thu hồi profile phải nhận `409 INVALID_STATE` chứ không được nhận `404` (nếu kiểm tra `company.enabled` hoặc `job` rỗng trước khi khóa `profile`, một lệnh `DELETE /profile` chạy song song trong lúc chờ khóa `company` có thể làm rò rỉ trạng thái tồn tại của công ty/tin). Tương tự, sau khi profile bị xóa theo D1 (`application.profile_id = NULL`, `subject_revoked = TRUE`, `submission_intent_digest = NULL`) rồi ứng viên tạo lại profile mới với `profileId` mới, việc gắn `"CANDIDATE:" + accountId + ":" + profileId` vào chữ ký HMAC của cursor bảo đảm cursor cũ từ hóa thân profile trước bị từ chối bằng `400 INVALID_CURSOR`, tránh bỏ sót dữ liệu ở profile mới.

**Vì sao `DELETE /saved-jobs/{jobId}` trả `204` kể cả khi `jobId` không tồn tại, và vì sao cả `PUT`/`DELETE` trên `/saved-jobs/{jobId}` phải từ chối request body bất ngờ?** Thao tác bỏ lưu là phép trừ tập hợp (set subtraction) trong phạm vi `profile_id` của chính người gọi (`DELETE FROM saved_job WHERE profile_id = ? AND job_id = ?`) nên không cần truy vấn sang bảng `job` hay tiết lộ tin có tồn tại hay không; lặp lại nhiều lần đều hội tụ an toàn về `204`. Ngược lại, hợp đồng `TG-006` quy định rõ các endpoint không có body (`—`) phải từ chối mọi trường đầu vào không hợp lệ (ví dụ gửi `{"role":"ADMIN"}`): gọi `ContractValidation.requireEmptyBody(request)` kiểm tra `getInputStream().read() != -1` giúp trả `400 INVALID_REQUEST` đồng nhất thay vì lặng lẽ bỏ qua payload lạ.

**Bài học kiến trúc React từ lỗi regression Round 2 trên `PublicJobDetail` (khi đồng bộ phiên `BroadcastChannel` giữa các tab) là gì?** Khi người dùng mở thẳng link `/jobs/:jobId` ở tab mới, `load()` tải chi tiết tin công khai trước rồi phiên đăng nhập `CANDIDATE` mới đồng bộ bất đồng bộ qua `BroadcastChannel` làm `actor?.accountId` thay đổi từ `undefined` sang UUID. Nếu gộp `setJob(null); setCompany(null)` vào cùng `useEffect([jobId, actor?.accountId])` trong khi `load()` chỉ phụ thuộc `[jobId]`, giao diện sẽ xóa trắng thẻ công việc mà không gọi lại `load()`. Cách thiết kế sạch là tách rạch ròi: `useEffect([jobId])` chỉ reset tài nguyên công khai (`job`/`company`), còn `useEffect([jobId, actor?.accountId])` chỉ reset trạng thái riêng của ứng viên (`saved`/`applied`/notices/`intentKeyRef`) và kích hoạt lại hydration có hàng rào `seqRef` + `candidateSeqRef`.


## TG-021 — Recruitment Pipeline, Manual Shortlist & Modular Monolith Boundaries

**Vì sao `POST /companies/{companyId}/applications/{applicationId}/stages` phải khóa `profile (FOR SHARE)` TRƯỚC `job` và `application (FOR UPDATE)`, và vì sao phải tra `(application_id, command_id)` trước cả D1 freeze lẫn `expectedRevision`?** Thứ nhất, luồng xóa hồ sơ D1 (`DELETE /profile`) khóa `profile (FOR UPDATE)` rồi mới đóng băng `application (FOR UPDATE)`. Nếu luồng chuyển stage của recruiter khóa `application` trước rồi mới kiểm tra/khóa `profile`, hai giao dịch chạy song song sẽ khóa chéo gây deadlock. Pre-read lấy `profile_id` rồi khóa theo đúng thứ tự `TG-005` (`account -> session -> company -> membership -> profile -> job -> application`) loại bỏ deadlock hoàn toàn và bắt được cả trạng thái D1 pre-purge (`profile.revoked_at IS NOT NULL`) lẫn post-purge (`profile_id IS NULL`). Thứ hai, kiểm tra `(application_id, command_id)` đầu tiên giúp một request retry sau khi rớt mạng nhận lại đúng `Event` gốc (`200 OK`, không tạo trùng `stage_event`/`audit_event`) kể cả khi đơn đã chuyển sang revision cao hơn hoặc profile bị thu hồi ngay sau đó; còn mọi `commandId` mới (hoặc gửi sai `expectedRevision`/`targetStage`) bị chặn bởi `409 APPLICATION_HISTORY_FROZEN` hoặc `409 INTENT_CONFLICT`.

**Vì sao `GET /api/v1/admin/audit-events` phải lọc `WHERE reason_code IS NOT NULL`, dù `PipelineService` vẫn ghi `APPLICATION_STAGE_TRANSITION` vào bảng `audit_event`?** Trong `TG-006` và `PERMISSION-MATRIX`, mọi lệnh chuyển stage của recruiter phải ghi nhật ký kiểm toán nguyên tử cùng transaction (`APPLICATION_STAGE_TRANSITION`, không có `reasonCode` kiểm duyệt), nhưng vai trò `ADMIN` bị cấm đọc lịch sử tuyển dụng `FR-06` và hợp đồng `Audit` trên `/admin/audit-events` yêu cầu `reasonCode` khác `null` thuộc tập `ReasonCode` kiểm duyệt `FR-17`. Lọc `WHERE reason_code IS NOT NULL` ở `AuditTrailService.listRedacted` giữ nguyên tính nguyên tử và toàn vẹn kiểm toán trong PostgreSQL mà không làm rò rỉ dữ liệu pipeline sang giao diện Admin.

**Làm sao giữ đồ thị phụ thuộc giữa 7 module của Modular Monolith không có chu trình (acyclic DAG) và tránh deadlock khi sắp xếp khóa nhiều `account` bằng Java `UUID`?** Ở `TG-021`, `Discovery` cần xác thực quyền thành viên công ty từ `Recruitment`, còn `Recruitment` cần đọc `ProfileProjection` và ghi `audit_event` từ `Discovery`/`Administration`. Thay vì để module import chéo nhau tạo vòng tròn (`recruitment <-> discovery`, `recruitment <-> administration`), ta tách ba cổng SPI nhỏ (`AuditEventRecorder`, `CompanyScopeAuthorizer`, `ProfileProjectionReader`) vào `shared.ports` và kiểm tra tự động đồ thị DAG không chu trình trong `verify.py`. Đồng thời, vì `UUID.compareTo` của Java so sánh `long` có dấu (trái ngược `ORDER BY id ASC` không dấu của PostgreSQL trên ~50% cặp UUIDv4), `AccountModerationPort` dùng `Long.compareUnsigned` theo MSB/LSB để thứ tự khóa đa tài khoản khớp tuyệt đối với PostgreSQL.

**Trong React (`RecruiterPipelinePanel` & `RecruiterShortlistPanel`), vì sao không nên giữ nguyên `commandId` khi gặp lỗi `409 INTENT_CONFLICT` và vì sao cần `key={selectedCompanyId}` + `mutationSeqRef` khi chuyển công ty?** `commandId` chỉ đại diện cho một ý định ghi đang mơ hồ về kết quả mạng (`status === 0`, `429`, `5xx`, `retryable === true`). Nếu giữ lại `commandId` sau một lỗi `4xx` đã bị server từ chối dứt khoát như `409 INTENT_CONFLICT` hay `409 REVISION_CONFLICT`, người dùng bấm thử lại sẽ bị kẹt vĩnh viễn với chính `commandId` lỗi đó. Ngoài ra, nếu đổi công ty khi `appsLoading`/`inspecting` hoặc một mutation `POST/PUT` của công ty cũ đang chạy mà không mount mới theo `key={selectedCompanyId}` và không rào `finally` bằng `mutationSeqRef`, request cũ trả về trễ có thể khóa cứng màn hình ở trạng thái loading hoặc xóa nhầm cờ `busyAction` của công ty mới.

## TG-022 — Dashboards, Accessibility & Live Phase 3 Demo #2

**Tại sao các class như `bg-surface/95` hay `bg-lavender/40` trong Tailwind v3 bị "mất nền" khi dùng CSS custom properties dạng hex, và bạn phát hiện/phòng ngừa thế nào?** Khi `tailwind.config.ts` ánh xạ token trực tiếp tới hex variable (`var(--tg-surface)`) mà không tách kênh RGB/HSL kèm `<alpha-value>`, trình biên dịch Tailwind v3.4 không thể ghép độ mờ alpha nên bỏ qua âm thầm các class có `/95` hay `/40` khỏi CSS bundle, khiến thanh điều hướng di động bị trong suốt khi cuộn trang. Giải pháp là dùng class semantic đặc (`bg-surface`, `bg-lavender`), kiểm tra trực tiếp file CSS sau `vite build`, và gắn regex guard trong `verify.py` để chặn tái diễn.

**Khi mở chi tiết hồ sơ ứng tuyển (`Inspect details`) rồi bấm `Close details` lúc một request inspect khác đang chạy, tại sao gọi `.focus()` đồng bộ bị thất bại và bạn xử lý thế nào?** Khi người dùng bấm `Inspect details` ở dòng 2, nút đó lập tức rơi vào trạng thái `disabled` để chống bấm lặp. Nếu người dùng bấm `Close details` ngay lúc request đang bay và handler gọi `lastInspectTriggerRef.current?.focus()` đồng bộ trước khi React commit `setInspectingAppId(null)`, trình duyệt bỏ qua `.focus()` trên nút đang `disabled` và rơi focus về `document.body`. Cách làm chuẩn là đặt cờ `pendingFocusRestoreRef.current = true` và thực hiện `.focus()` trong `useEffect([selectedApp, inspectingAppId])` sau khi React commit xong trạng thái nút đã bật lại.

**Vì sao không nên đặt `focus:outline-none` trên `<section tabIndex={-1}>` nhận focus theo chương trình (programmatic focus)?** `.focus\:outline-none:focus` có specificity `(0,2,0)`, ghi đè lên quy tắc toàn cục `@layer base { :focus-visible { outline: 2px solid ... } }` có specificity `(0,1,0)`. Điều này xóa mất viền focus 2px với người dùng bàn phím, vi phạm WCAG 2.1 AA 2.4.7 (Focus Visible). Chỉ cần bỏ `focus:outline-none`, trình duyệt sẽ hiển thị vòng `:focus-visible` rõ nét khi thao tác bàn phím mà không làm xấu khi click chuột.

**Tại sao cần đồng thời cả kiểm thử tự động (Vitest + PostgreSQL IT) lẫn Live Demo #2 chạy trên Docker Compose thật (`tg022demo`) ở cả Desktop `1440×960` và Mobile `390×844`?** Mock trong JSDOM không chạy CSS layout thật, Nginx reverse proxy, cookie `HttpOnly`/`SameSite=Strict`, hay luồng chuyển vai trò liên hoàn Recruiter → Admin → Guest → Candidate → Recruiter → Candidate trên PostgreSQL thật. Live Demo #2 xác minh toàn bộ vòng đời thực tế từ tạo công ty/tin tuyển dụng, duyệt bài, lưu/ứng tuyển, chuyển giai đoạn đến kiểm tra tràn ngang và thanh bottom navigation trên màn hình `390×844`, sau đó dọn sạch container/volume để môi trường không bị ô nhiễm.

## TG-023 — Resume Upload, Private Storage, Revocation Journal & Cleanup Receipts

**Trong `LocalRevocationJournal`, tại sao giữ `synchronized(fileLock)` trong khi chạy `SELECT ... FROM revocation_cursor FOR UPDATE` lại gây kẹt `/api/v1/ready` (`503`) hoặc làm rẽ nhánh (fork) chuỗi HMAC, và cách sửa đúng là gì?** Nếu Tx 1 thoát `fileLock` trước khi SQL `COMMIT` và chỉ cập nhật `verifiedSequence` trong `TransactionSynchronization.afterCompletion`, Tx 2 có thể lấy `fileLock` rồi chờ DB lock; ngay khi Tx 1 commit, DB mở khóa trước khi `afterCompletion` của Tx 1 kịp chạy, khiến Tx 2 thấy `cursor == N+1 != verifiedSequence == N` và khóa cứng `/ready` ở `503`. Tệ hơn, nếu Tx 1 rollback, Tx 2 có thể ghi đè một bản ghi `seq = N+1` thứ hai vào file đã có `seq = N+1` của Tx 1, làm hỏng vĩnh viễn chuỗi HMAC! Cách chuẩn là lấy PostgreSQL `SELECT ... FOR UPDATE` **trước** `fileLock` (để DB tuần tự hóa writer), đồng thời cập nhật `(diskSequence, diskMacHex)` đồng bộ ngay sau khi `fsync` file: nếu Tx 1 commit, Tx 2 thấy `cursor == disk` và nối tiếp mượt mà; nếu Tx 1 rollback, Tx 2 thấy `cursor < diskSequence` và fail-closed `503` ngay lập tức mà không bao giờ fork file journal.

**Tại sao Spring Boot multipart mặc định làm vô hiệu hóa `Semaphore` chống quá tải upload (`503`), và bạn khắc phục như thế nào?** Mặc định `spring.servlet.multipart.resolve-lazily` là `false`, nên `DispatcherServlet` đã đọc và spill toàn bộ payload 10–12 MB ra `/tmp` trước khi request chạm tới `ResumeController` và `Semaphore.tryAcquire()`. Khi bật `resolve-lazily: true`, đổi `spring.servlet.multipart.location` vào thư mục riêng `0700` dưới `STORAGE_LOCAL_ROOT`, rồi kiểm tra `Content-Type`, `Idempotency-Key`, `Content-Length` và chiếm slot `Semaphore` **trước** khi gọi `getParameterMap()`/`getFile()`, các request quá tải hoặc thiếu header bị từ chối tức thì trước khi đọc body hay chạm đĩa.

**Tại sao `DELETE /api/v1/profile` bắt buộc header `X-Profile-Id` và vì sao `CleanupProcessor` phải tách bước `DERIVED` / `PROJECTIONS` khỏi bước xóa file vật lý `SOURCE` ngoài SQL?** `X-Profile-Id` khóa yêu cầu xóa vào đúng UUID bất biến của hồ sơ cũ: nếu mạng gửi lại một yêu cầu `DELETE /profile` bị trễ sau khi ứng viên đã tạo hồ sơ mới với UUID khác, server tìm thấy receipt `COMPLETED` của UUID cũ và trả `200 OK` mà tuyệt đối không xóa nhầm hồ sơ mới. Còn việc tách xóa file vật lý ra ngoài transaction SQL vừa tránh giữ khóa PostgreSQL xuyên qua I/O đĩa, vừa đảm bảo nếu xóa file lỗi (`AC-18b`), các bước `PROJECTIONS=DONE` và `DERIVED=DONE` vẫn được bảo toàn, receipt chuyển `FAILED` để worker thử lại thay vì báo `COMPLETED` sớm.

**Tại sao `SyntheticFixtureAdmissionVerifier` không nên tự hash và ký lại file trên classpath lúc khởi động mà phải kiểm tra manifest ghim sẵn (`PINNED_BUNDLE_SHA256`)?** Nếu ứng dụng tự hash và ký bất kỳ file nào nằm trong classpath lúc runtime, kẻ tấn công hoặc lỗi đóng gói làm thay đổi file fixture sẽ vẫn vượt qua kiểm tra một cách im lặng. Khi ghim sẵn `manifest.json` kèm `PINNED_BUNDLE_SHA256` trong code và xác minh từng byte/SHA-256 theo thời gian hằng (`MessageDigest.isEqual`) cùng `ReadinessIndicator`, mọi thay đổi dù chỉ 1 byte hoặc thiếu fixture đều lập tức đóng `/api/v1/ready` (`503`) và chặn hoàn toàn việc nhận upload.

## CR-001 — Master Project Update V2.0 (Two-Stage CV Screening & Forward-Only USD 100 Migration)

**Tại sao nâng trần ngân sách từ USD 10 lên USD 100 phải tạo Flyway migration `V7` mới thay vì sửa trực tiếp `V5`, và tại sao trong `V7` lại phải dò `pg_constraint` động thay vì viết cứng tên constraint?** Trong Flyway, các migration đã áp dụng (`V1`–`V6`) được lưu checksum trong `flyway_schema_history`: sửa trực tiếp `V5` sẽ làm vỡ mọi môi trường local/test/CI đã migrate trước đó và làm mất lịch sử kiểm toán. Hơn nữa, trong `V5`, các inline `CHECK` constraint trên `project_budget.cap_usd` và `budget_envelope.authorized_ceiling` dùng tên tự động của PostgreSQL — dùng block `DO $$` truy vấn `pg_constraint` theo `pg_get_constraintdef(oid)` để xóa đúng constraint cũ rồi tạo lại `project_budget_cap_usd_v2_check` (`<= 100.000000`) đảm bảo migration chạy an toàn, lặp lại ổn định trên mọi phiên bản PostgreSQL 16–18 mà không phá dữ liệu cũ.

**Vì sao bảng `cv_screening_result` được tách trực giao (orthogonal) với `processing_job.state` thay vì nhồi thêm 8 trạng thái sàng lọc vào `processing_job.state`?** `processing_job.state` quản lý vòng đời thực thi worker kỹ thuật (`PENDING`, `PROCESSING`, `COMPLETED`, `FAILED`, `CANCELLED`) vốn đã được khóa bởi các bất biến lease/generation/retry ở `TG-003`/`TG-005`/`TG-023`. Trái lại, `cv_screening_result.screening_status` biểu diễn kết luận nghiệp vụ của tầng **Stage 1 CV Quality Gate** (`VALID`, `INVALID_FILE`, `QUARANTINED`, `DUPLICATE`, `SUSPECTED_SPAM`, `NEEDS_REVIEW`, `PROCESSING_FAILED`) cùng `reason_codes`, `quality_score`, `confidence_level` và cờ `stage2_eligible`. Tách trực giao vừa không phá vỡ hợp đồng đã nghiệm thu, vừa cho phép PostgreSQL ép cứng ngay ở tầng DB hai bất biến tối quan trọng: `CHECK (NOT (stage2_eligible AND screening_status <> 'VALID'))` (chặn tuyệt đối tài liệu không hợp lệ đi vào Stage 2 AI trả phí) và FK ghép `(profile_id, duplicate_of_resume_id) REFERENCES resume(profile_id, id)` (ngăn hoàn toàn việc lộ thông tin trùng lặp chéo giữa các ứng viên khác nhau).

**Tại sao Stage 1 CV Quality Gate không bao giờ được tự động xếp loại spam hay tự động loại ứng viên với CV scan ảnh, CV song ngữ Việt–Anh, hoặc CV ngắn của sinh viên/fresher?** Trong bài toán Responsible AI tuyển dụng, lỗi False Positive trên CV hợp lệ gây thiệt hại trực tiếp đến cơ hội nghề nghiệp của ứng viên. Các hồ sơ scan ảnh, song ngữ Việt–Anh, trình bày lạ hoặc của sinh viên năm cuối/fresher có ít kinh nghiệm thường có cấu trúc văn bản khác mẫu chuẩn: hệ thống chỉ dùng `quality_score` để đo **khả năng xử lý kỹ thuật của tài liệu** (tuyệt đối không phải điểm đánh giá ứng viên), đẩy các trường hợp mơ hồ sang `NEEDS_REVIEW` cho con người duyệt hoặc mời ứng viên nộp lại bản text-based PDF/DOCX, và giữ mục tiêu False Positive Rate trên CV hợp lệ ở mức `<= 1%` (sẽ đo bằng tập synthetic held-out 15 nhóm và báo cáo kèm khoảng tin cậy ở Phase 6).

## TG-024 — Safe Java PDF/DOCX Parsing, Stage 1 Quality Gate & Owner-Scoped Duplicate Detection

**Tại sao kiểm tra đồ thị active-content của PDF phải dùng thuật toán 3-color DFS (`activePath` tách biệt `safeVisited`) thay vì một tập `visited` duy nhất?** Một file PDF hợp lệ có thể tái sử dụng cùng một indirect object benign `/URI` cho nhiều link annotation (hoặc gộp chung từ điển `/AcroForm` field và page widget theo chuẩn PDF 1.7), tạo thành đồ thị hình thoi (DAG diamond) chứ không phải vòng lặp độc hại. Nếu dùng một tập `visited` duy nhất và fail-closed khi thấy lại node, parser sẽ tự chặn nhầm (false quarantine) các CV hợp lệ. Dùng 3-color DFS (`activePath` chỉ giữ nhánh đệ quy hiện tại để bắt chu trình thực sự và chặn độ sâu `> 32`; `safeVisited` ghi nhớ các node đã xác minh an toàn; `outlineVisited` kiểm soát riêng cây bookmark) vừa giữ độ phức tạp tuyến tính `O(V+E)`, vừa không làm giảm khả năng chặn các chuỗi `/Next` vòng lặp hay indirect JavaScript.

**Vì sao `OoxmlSecurityInspector` phải đối chiếu cả Central Directory (`ZipFile`) lẫn `ZipInputStream` sau `closeEntry()`, đọc `.rels` trước `.xml`, và dùng StAX cứng hóa thay vì regex đơn thuần?** Trong file ZIP độc hại (polyglot hoặc forged LFH), kẻ tấn công có thể khai báo `compressedSize = -1` hoặc giả mạo kích thước trong Local File Header để lọt qua kiểm tra tỷ lệ nén (`100:1` zip bomb), hoặc dùng mã hóa thực thể XML như `TargetMode="&#69;xternal"` / UTF-32 để qua mặt regex tìm chuỗi `External`. Đối chiếu `ZipFile` Central Directory với `entry.getCompressedSize()` sau `closeEntry()` cùng đối chiếu tập tên entry (`seenEntries.equals(centralCompressedSizes.keySet())`) khép chặt lỗ hổng ZIP; đọc các part `.rels` bằng StAX (`SUPPORT_DTD=false`, `ACCESS_EXTERNAL_DTD=""`) **trước** `.xml` đảm bảo XML lỗi ở `document.xml` không thể che giấu lệnh `QUARANTINED` của `TargetMode="External"` và kiểm soát đồng nhất cả ở Level 0 (`UploadContentValidator`) lẫn Level 1 (`SafeDocumentParser`).

**Tại sao `SafeDocumentParser` phải giải phóng `Semaphore` ở block `finally` bên trong worker thread của `ThreadPoolExecutor` cố định thay vì giải phóng ở luồng gọi khi `future.get()` hết thời gian chờ?** Nếu luồng gọi gọi `parseSlots.release()` ngay khi bắt được `TimeoutException` trong khi worker bị treo (hoặc chưa thoát khỏi vòng lặp PDFBox/POI) vẫn đang chiếm CPU và RAM 64 MiB, các request mới sẽ tiếp tục lấy permit và tạo thêm worker mới dẫn tới cạn kiệt tài nguyên (resource exhaustion). Chuyển `parseSlots.release()` vào `finally` của chính worker (với cờ nguyên tử `workerStarted`/`permitReleased` xử lý trường hợp bị từ chối trước khi chạy), dùng `ThreadPoolExecutor` kích thước cố định bằng `maxConcurrentParses` và chung một mốc `deadlineNanos` cho cả `tryAcquire` lẫn `future.get` đảm bảo hệ thống fail-closed thực sự dưới tải cao.

**Làm sao `OwnerDuplicateDetector` ngăn chặn cả rò rỉ dữ liệu chéo giữa các ứng viên lẫn việc khớp nhầm phiên bản xử lý cũ (`processing_version`)?** Theo `ADR-016`, mọi truy vấn phát hiện trùng lặp nhị phân (`content_digest`), trùng văn bản chuẩn hóa (`normalized_text_sha256`), và gần trùng (`simhash64` khoảng cách Hamming `<= 6`) đều lọc cứng `profile_id = ?`, `r.revoked_at IS NULL`, và ràng buộc `NOT EXISTS (... pj_newer.processing_version > pj_cur.processing_version)` để chỉ đối chiếu với phiên bản xử lý mới nhất đang `VALID` của chính ứng viên đó. Nhờ vậy ứng viên B tải lên file giống hệt ứng viên A không bao giờ nhận cờ trùng lặp hay `duplicateOfResumeId`, còn một CV của chính ứng viên A sau khi xử lý lại từ `v1 VALID` sang `v2 NEEDS_REVIEW` cũng không thể kích hoạt trùng lặp sai.

## TG-025 — Persistent Processing Worker, Lease Fencing & Human Review Queue

**Tại sao khi hai Admin bấm `APPROVE_FOR_STAGE2` đồng thời trên cùng một CV, khóa `resume FOR SHARE` gây lỗi PostgreSQL `READ COMMITTED` EvalPlanQual (EPQ) và cách khắc phục `FOR NO KEY UPDATE` hoạt động thế nào?** Khi cả hai giao dịch đều khóa `resume FOR SHARE` rồi chạy `SELECT ... FROM processing_job WHERE resume_id = ? ORDER BY processing_version DESC LIMIT 1 FOR UPDATE`, giao dịch B chờ trên dòng `v1`. Sau khi giao dịch A chèn dòng `v2` mới và commit, cơ chế EPQ của PostgreSQL `READ COMMITTED` chỉ đánh giá lại đúng tuple `v1` đã khớp trước đó chứ không quét lại bảng để thấy `v2` mới chèn, khiến giao dịch B trả sai `409 INVALID_STATE` (hoặc va chạm `UNIQUE(resume_id, processing_version)`) thay vì `409 REVISION_CONFLICT`. Đổi khóa `resume` sang `FOR NO KEY UPDATE` (tuân thủ thứ tự khóa `TG-005` và không chặn khóa `FOR KEY SHARE` kiểm tra FK từ các bản ghi `duplicate_of_resume_id` khác) tuần tự hóa hoàn toàn hai quyết định Admin ngay trước khi đọc `processing_job`, bảo đảm chắc chắn một giao dịch nhận `200` và giao dịch kia thấy `v2` để trả `409 REVISION_CONFLICT`.

**Tại sao `ProcessingJobWorker.publishOutcomeUnderLock` cần khóa advisory theo `profileId` trước `profile FOR SHARE` và cần cơ chế re-enqueue không tốn attempt khi target trùng lặp bị xóa giữa chừng?** Khi hai worker xử lý song song hai bản tải lên giống hệt nhau của cùng một ứng viên ngoài khóa SQL, cả hai đều có thể thấy chưa có bản `VALID` trước đó rồi cùng publish `VALID`. Dùng `pg_advisory_xact_lock(hashtextextended('tg-stage1-publish:' || profileId, 0))` (namespace tách biệt, lấy trước mọi khóa dòng domain nên không thể deadlock với `CleanupService`/`ResumeService`) tuần tự hóa bước kiểm tra trùng lặp và ghi kết quả theo từng hồ sơ: worker thứ hai chắc chắn thấy bản đầu đã `VALID` và ghi `DUPLICATE`. Ngược lại, nếu CV `R2` vốn là `DUPLICATE` của `R1` (nên bỏ qua Stage 2), nhưng `R1` bị xóa ngay trước lúc `R2` commit làm `R2` chuyển thành `VALID` khi có `Stage2ExtractionHook`, worker không bao giờ đánh dấu `COMPLETED` rỗng mà đưa `R2` về `PENDING` (`generation++`, giữ nguyên số lần thử) để Stage 2 chạy trọn vẹn.

**Vì sao `AdministrationService.getScreeningSummary()` phải khai báo tường minh `Isolation.REPEATABLE_READ` dù `ScreeningService.getScreeningSummary()` đã có sẵn annotation này?** Trong Spring `@Transactional`, khi lớp ngoài mở transaction mặc định `READ COMMITTED` rồi gọi lớp trong dùng `Propagation.REQUIRED` + `Isolation.REPEATABLE_READ`, Spring âm thầm bỏ qua mức isolation của lớp trong vì đang tham gia transaction sẵn có. Vì `getScreeningSummary()` chạy hai câu truy vấn SQL riêng (`countsByStatus` và tổng hợp `stage2EligibleCount`/`median`), một worker commit giữa hai truy vấn dưới `READ COMMITTED` sẽ tạo dữ liệu lệch (torn read: `countsByStatus["VALID"] != stage2EligibleCount`). Khai báo `Isolation.REPEATABLE_READ` ngay ở transaction ngoài giữ cả hai câu truy vấn trên cùng một MVCC snapshot nhất quán.
