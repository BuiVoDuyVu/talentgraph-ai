# TG-041 — Ghi chú chuẩn bị phỏng vấn (Comparable Ranking Experiments & Stage 1 Quality-Gate Ablation)

## 1. Mình đã triển khai gì ở TG-041?
- Xây dựng bộ thực nghiệm so sánh công bằng trên cùng tập `held_out` của `TG-039` (`small` và `full` `10,000` hồ sơ / `1,000` tin tuyển dụng, đo hoàn toàn qua `TG-040`):
  - **Keyword baselines:** `keyword_pg_fts` (mô phỏng trung thực `plainto_tsquery('simple', q)` kiểu AND trong `JdbcKeywordSearchRepository.java`) và `keyword_bm25` (Okapi BM25 OR-ranked giữ nguyên token kỹ thuật `c++`, `c#`, `.net`, `node.js`, `ci/cd`).
  - **Semantic baselines:** `semantic_mock_hash1536` (mô phỏng chính xác `MockEmbeddingProvider.java` `mock:hash-1536:v1:1536`) và `semantic_tfidf_eval1` (TF-IDF cosine chuẩn hóa đồng nghĩa qua `eval-1` của `TG-038` với chi phí `USD 0.00`).
  - **Hybrid RRF & k-Ablation:** Hợp nhất chính xác theo phân số hữu tỉ `1/(k + rank)` + phá hòa unsigned UUID như `ReciprocalRankFusion.java` qua `k ∈ {20, 40, 60, 80, 100}`, kiểm chứng trung thực giả thuyết `Hybrid Precision@10 >= 0.80` của `PRD.md` mà không làm đẹp số liệu.
- Xây dựng thực nghiệm **Ablation Without-vs-With Stage 1 CV Quality Gate** (`FR-33`, `stage1-v2.0.0` + `SimHash64 <= 6`) đo tỷ lệ chặn CV nhiễu/spam/trùng lặp, `0` mẫu prompt injection lọt sang Stage 2, độ trễ cục bộ so với `NFR-11` (`< 500 ms`), và phần chi phí dự phóng tiết kiệm được (gắn nhãn rõ `MODEL_PROJECTION_ONLY_NOT_ACTUAL_SPEND`, chi phí chạy thực tế `USD 0.00`).

## 2. Quyết định thiết kế & Bảo mật ATTT (`SEC-STD-001`)
1. **Cách ly tuyệt đối chỉ mục theo split & quyền riêng tư:** Chỉ lập chỉ mục tài liệu thuộc đúng split đang đánh giá (`held_out`), tuyệt đối loại bỏ hồ sơ `discoveryOptIn = false` và skill `CONFIRMED_MISSING`, và không bao giờ đọc `archetype` hay `fairnessCohort` từ `eval_sidecar.jsonl`.
2. **Toàn vẹn mật mã giữa corpus và dataset:** Khi truyền `--corpus-dir` và `--dataset-dir` từ ngoài, CLI đối chiếu chặt `dataset.corpusBundleSha256 == corpus.bundleSha256`, cùng `seed`, `preset`, `taxonomyVersion` và `taxonomySha256`.
3. **Tái lập từng byte cho artifact báo cáo:** Toàn bộ thông số độ trễ đồng hồ thực (wall-clock) được tách sang `runtimeTelemetry` trên stdout, còn tệp JSON lưu bằng `--output-json` (`allow_nan=False`, ghi nguyên tử trong `eval/out/`) tái lập giống nhau 100% từng byte giữa các lần chạy.

## 3. Câu hỏi phỏng vấn thường gặp
- **Hỏi:** Vì sao `keyword_pg_fts` (`plainto_tsquery`) lại có Recall thấp trên truy vấn tự nhiên, và Hybrid RRF cải thiện điều gì?
  **Trả lời:** `plainto_tsquery('simple', q)` ghép mọi từ khóa bằng toán tử `AND` nghiêm ngặt: chỉ cần người tìm việc gõ 1 từ đồng nghĩa như `k8s` hoặc `psql` thay vì `kubernetes`/`postgresql` là truy vấn trả về 0 kết quả. Khi kết hợp lexical OR-BM25 hoặc `pg_fts` với tín hiệu ngữ nghĩa/đồng nghĩa `eval-1` qua RRF (`1/(k+rank)`), các tài liệu dùng từ đồng nghĩa vẫn được kéo lên top đầu ngay cả khi nhánh từ khóa trượt.
- **Hỏi:** Tại sao báo cáo chi phí tiết kiệm ở Stage 1 Ablation phải gắn nhãn `MODEL_PROJECTION_ONLY_NOT_ACTUAL_SPEND`?
  **Trả lời:** Vì hệ thống chạy hoàn toàn offline với mock AI (`USD 0.00` thực tế). Ta dùng đúng công thức micro-USD của `AiCostEstimator.java` và đơn giá tham chiếu `gpt-4o-mini` để ước lượng tỷ lệ tiết kiệm khi bật Stage 1, nhưng luôn tách bạch rõ với chi phí đã chi trả thực tế để tuân thủ nguyên tắc trung thực kỹ thuật.
