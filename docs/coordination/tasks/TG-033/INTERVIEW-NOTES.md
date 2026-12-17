# TG-033 — Ghi chú phỏng vấn & Kiến trúc Hybrid Search & Reciprocal Rank Fusion (RRF)

## 1. Hệ thống đã triển khai những gì?
- Kích hoạt chế độ tìm kiếm mặc định **`HYBRID`** (`scoringVersion = "hybrid-rrf-1"`) cho cả `GET /api/v1/search/jobs` (Candidate) và `GET /api/v1/companies/{companyId}/search/profiles` (Recruiter), hoàn tất cột mốc **`M5.1 Search Engine`**.
- **Reciprocal Rank Fusion (`ReciprocalRankFusion.java`)** dùng hằng số `k = 60` và giới hạn `K_pool = 100` mỗi danh sách (`SearchProperties.java`, cấu hình `app.search.hybrid-pool-size` trong `[1, 1000]`):
  - Khử trùng lặp giữ lần xuất hiện đầu tiên và đánh lại thứ hạng từ `1` trong mỗi danh sách (`keywordIds`, `semanticIds`).
  - Cộng chính xác bằng phân số tối giản (`RrfScore(numerator, denominator)` với `gcd = 1` và so sánh `BigInteger`, không sai số dấu phẩy động): `1/(60 + rank)` cho mỗi danh sách chứa tài liệu, vắng mặt cộng `0`.
  - Sắp xếp theo tổng RRF giảm dần, hòa điểm phá bằng **`UUID` không dấu tăng dần** (`Long.compareUnsigned` khớp 100% với `ORDER BY id ASC` của PostgreSQL, tránh bẫy so sánh có dấu của `java.util.UUID.compareTo`).
- **Tách ranh giới transaction & thất bại (`KeywordSearchService.java`)**:
  - Preflight (`401 -> 403 -> 409/404 -> 422 -> 400`) và giải mã HMAC cursor chạy trước khi gọi `EmbeddingProviderPort` (`0` provider calls khi yêu cầu sai).
  - Query embedding chạy ngoài SQL transaction với text đã lọc PII và khóa ngẫu nhiên `<uuid>:1`. Truy vấn không có `query` bỏ qua provider hoàn toàn.
  - Trong một snapshot `REPEATABLE_READ` duy nhất: kiểm tra lại phiên/quyền/model, lấy tối đa `K_pool` ID từ nhánh semantic và keyword (không parse JSON `requirements` cho các dòng ngoài trang trả về), hợp nhất RRF, rồi chỉ hydrate `<= limit` bản ghi hiển thị.
  - Nếu **nhánh semantic lỗi** (provider hoặc SQL), transaction được rollback sạch qua ngoại lệ nội bộ `SemanticSqlUnavailable` và chuyển sang snapshot mới chạy `200 KEYWORD_FALLBACK` (`degraded=true`, `degradedReason="SEMANTIC_UNAVAILABLE"`).
  - Nếu **nhánh keyword lỗi** trong chế độ `HYBRID`, trả về `503 SEARCH_UNAVAILABLE` (`Retry-After: 5`, `retryable=true`) — không bao giờ âm thầm hạ cấp `HYBRID` xuống `SEMANTIC_ONLY`.
- **HMAC Keyset Cursor cho Hybrid (`SearchCursor.java`)**: ràng buộc `filtersHash`, `model.space`, `model.dimensions` và `poolSize`, mã hóa phân số tối giản `num/den|uuid` với kiểm tra `gcd = 1` và `0 < num/den <= 2/61`, và từ chối mọi chuyển đổi cursor giữa `HYBRID` và `KEYWORD_FALLBACK`.

## 2. Trade-offs & Phương án thay thế
- **RRF vs cộng tuyến tính điểm thô (`α·fts + β·cosine`):** `ts_rank_cd` và cosine distance thuộc hai thang đo không tương thích và dễ lệch phân phối theo độ dài câu truy vấn. RRF chỉ dựa vào thứ hạng (`1/(60 + rank)`), ổn định không cần hiệu chuẩn tham số ban đầu (`ADR-010`), đồng thời giữ trần `2 * K_pool = 200` ID để `TG-040`/`TG-041` đánh giá recall.
- **Phân số tối giản (`num/den`) vs `double` trong cursor:** Với `K_pool` lên tới `1000`, hiệu số giữa hạng `999` và `1000` nhỏ hơn `1e-6`. Dùng phân số tối giản đảm bảo không bao giờ mất độ chính xác hay lệch hòa điểm khi phân trang qua keyset.
- **Hydrate theo trang (`loadByIds`) vs fetch đầy đủ `K_pool` bản ghi:** Fetch trước chỉ lấy `UUID`, chỉ parse JSON `requirements` và query `profile_fact` cho tối đa `limit` bản ghi thực sự trả về, vừa tiết kiệm I/O vừa tránh lỗi JSON từ một dòng nằm ngoài trang trả về.

## 3. Câu hỏi phỏng vấn mẫu
1. *Tại sao không dùng `java.util.UUID.compareTo()` để phá hòa điểm (tie-break) khi hợp nhất kết quả với PostgreSQL?*
   - Vì `UUID.compareTo()` trong Java so sánh `mostSignificantBits`/`leastSignificantBits` dưới dạng `long` **có dấu**, khiến UUID bắt đầu bằng `8..f` bị xếp trước `0..7`, ngược với `ORDER BY id ASC` không dấu của PostgreSQL. Dùng `Long.compareUnsigned` giữ nhất quán tuyệt đối giữa SQL và tầng Java.
2. *Khi SQL của nhánh semantic bị lỗi ngay trong transaction `REPEATABLE_READ` của `HYBRID`, vì sao không thể trực tiếp gọi `keywordPage()` trong cùng transaction đó?*
   - Trong PostgreSQL, bất kỳ lỗi SQL nào cũng đưa block transaction hiện tại vào trạng thái aborted (`25P02`) cho tới khi rollback. Ném ngoại lệ nội bộ `SemanticSqlUnavailable` buộc `TransactionTemplate` rollback sạch snapshot đó trước khi mở một snapshot `REPEATABLE_READ` mới chạy `KEYWORD_FALLBACK`.
3. *Sự khác biệt về xử lý sự cố keyword giữa `SEMANTIC_ONLY` và `HYBRID` là gì?*
   - `SEMANTIC_ONLY` lành mạnh không phụ thuộc keyword nên vẫn trả `200 SEMANTIC_ONLY` khi keyword gặp sự cố. Ngược lại, theo `TG-006` và `ADR-010`, `HYBRID` bắt buộc cần cả hai tín hiệu (và fallback cũng là keyword), nên keyword lỗi trong `HYBRID` phải fail-closed trả `503 SEARCH_UNAVAILABLE` có `Retry-After: 5`.
