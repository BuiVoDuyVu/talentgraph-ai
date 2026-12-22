# TG-043 — Ghi chú phỏng vấn

## Trình bày kết quả

**Phase 6 đã đánh giá được gì?** Tôi tổng hợp corpus tổng hợp, taxonomy, bộ nhãn độc lập, ranking, Stage 1 Quality Gate và fairness vào cùng một scorecard. Mỗi kết quả gắn với commit, seed, preset và hash. `MET (OFFLINE SYNTHETIC)` chỉ có hiệu lực trong phạm vi thí nghiệm đã ghi. Phase 7 sẽ đo API latency, throughput, error rate, giảm truy vấn DB, Redis deduplication và backend coverage.

**Giải thích mục tiêu Hybrid Precision@10 ra sao?** Trên Full held-out, BM25 + `eval-1` TF-IDF với RRF `k=60` đạt `0.887500`. Cấu hình mô phỏng FTS + mock embedding đạt `0.081250`. Strict AND FTS thiếu ứng viên khi từ đồng nghĩa dùng cách viết khác nhau. Mock embedding mã hóa token và có giới hạn về nghĩa. Việc đạt mốc `0.80` thuộc cấu hình offline đã đo. Kết quả Small tốt nhất trong nhóm BM25 + `eval-1` là `0.628125`, với ít tài liệu liên quan cho nhiều truy vấn tìm việc.

**Vì sao giữ `match-v1` `45/30/20/5`?** Chọn trọng số trên 16 calibration queries rồi mới chấm một lần trên 32 held-out queries. Small giảm `0.092958` nDCG@10. Full tăng `0.019066` nDCG@10 nhờ profile search, đồng thời P@10, MRR và kết quả job search giảm. Một seed tổng hợp cho thấy rủi ro overfitting và chưa đủ bằng chứng để chuyển trọng số sang production.

**Counterfactual audit và cohort exposure khác nhau thế nào?** Counterfactual cố định ứng viên và các trường chấm điểm, rồi thay cách viết headline để đo chênh lệch điểm và rank. Marker `#00000` nằm ngoài vocabulary của corpus TG-037. Cohort exposure đo tỷ lệ xuất hiện Top 10 của nhóm trong corpus. Archetype `i % 8` và cohort `i % 4` có liên hệ cấu trúc nên exposure chỉ mô tả dữ liệu tổng hợp. Mẫu đó không đại diện cho các nhóm nhân khẩu học thật.

**Quan sát 0 false positive đã đủ cho mục tiêu 1% chưa?** Full có `0/126` với cận trên Clopper–Pearson hai phía 95% là `2.89%`. Mỗi nhóm Full có `0/14` với cận trên `23.16%`. Khi quan sát 0 lỗi, cần ít nhất 368 CV hợp lệ độc lập để cận trên đạt 1%. Nếu muốn kết luận riêng cho từng nhóm, cỡ mẫu áp dụng riêng cho nhóm đó. Khoản `38.44%` tiết kiệm Stage 2 là `MODEL_PROJECTION_ONLY_NOT_ACTUAL_SPEND`. Chi phí thực tế là USD 0.00.

## Giải thích cách triển khai

Verifier dùng Git inventory và blob ở mốc `f86c569` để phát hiện thay đổi trong các cây đã khóa. Nó kiểm theo tên dòng và cột trong bảng để một con số đúng ở sai cấu hình vẫn bị phát hiện. Các lệnh tái lập ghi ngoài repo, và reviewer có thể chạy lại từ các seed, phiên bản và hash được công bố. Khi mở rộng, giữ workload, bộ nhãn và phép đo cố định trước khi so sánh, đồng thời bổ sung seed và thu thập workload Phase 7 theo kế hoạch riêng.

[Báo cáo đánh giá Phase 6](../../../evaluation/EVALUATION-REPORT.md)
