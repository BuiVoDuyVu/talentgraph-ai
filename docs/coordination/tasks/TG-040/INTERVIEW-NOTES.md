# TG-040 — Ghi chú chuẩn bị phỏng vấn (Search Quality Metrics & Stage 1 Binomial Confidence Intervals)

## 1. Mình đã triển khai gì ở TG-040 (Mở đầu Milestone `M6.2 Ranking Evaluation`)?
- Xây dựng bộ tính toán chỉ số đánh giá tìm kiếm IR (`eval/metrics/ranking.py`): **`Precision@K`**, **`Recall@K`**, **`MRR` / `MRR@K`**, và **`DCG@K` / `IDCG@K` / `nDCG@K`** theo chuẩn TREC/Järvelin–Kekäläinen với gain mũ `(2^rel - 1) / log2(rank + 1)` cho thang chấm độc lập `0/1/2/3` từ `TG-039`.
- Xây dựng bộ đánh giá Stage 1 CV Quality Gate (`eval/metrics/screening.py`, đáp ứng `FR-33` & `NFR-12`): ma trận nhầm lẫn đầy đủ 8×8 theo enum `V7_SCREENING_STATUSES`, phân rã 15 nhóm CV, `Precision/Recall/F1`, tỷ lệ chặn nhầm CV hợp lệ (`FPR`) & tỷ lệ lọt CV không hợp lệ (`FNR`), theo dõi riêng tỷ lệ dán nhầm `SUSPECTED_SPAM` (`FR-26`), và tính khoảng tin cậy nhị thức 95% (**Wilson score** + **exact Clopper–Pearson** bằng pure stdlib `math.lgamma` trong log-space + tìm kiếm nhị phân đơn điệu đạt sai số `<= 1e-12`).
- Xây dựng CLI offline (`eval/metrics/cli.py`) hỗ trợ `--mode self-check` và `--mode evaluate-run` xác minh chữ ký SHA-256/`bundleSha256` của `TG-039` trước khi chấm điểm và chặn tuyệt đối rò rỉ chéo giữa `calibration` và `held_out`.

## 2. Quyết định thiết kế & Bảo mật ATTT (`SEC-STD-001`)
1. **Chống gian lận chỉ số & sai công thức kinh điển:** `Precision@K` luôn chia cho `K` (không bao giờ chia cho `len(ranked[:K])` để tránh trả 1 kết quả đúng rồi nhận `P@10 = 1.0`); `rankedDocumentIds` bắt buộc không trùng lặp để không lặp cùng 1 tài liệu liên quan nhiều lần; truy vấn thiếu trong run bị chấm `0.0`, còn truy vấn lạ hoặc truy vấn thuộc split khác bị từ chối fail-closed (`rc=2`).
2. **Trung thực thống kê về `NFR-12` (`FPR <= 1%`):** Với cỡ mẫu `held_out` nhỏ (ví dụ `0/70` lỗi), ước lượng điểm `FPR = 0.0%` nhưng cận trên Clopper–Pearson 95% là `5.13% > 1%`. Engine báo cáo tách biệt cả `pointEstimateMeetsTarget` lẫn `clopperPearsonUpperBoundMeetsTarget` để không bao giờ đánh tráo mẫu nhỏ thành bằng chứng thống kê.
3. **Fail-closed JSON & Path Security:** Chặn `NaN`/`Infinity` ở cả chiều đọc (`_reject_json_constant`) và chiều ghi (`allow_nan=False`), chặn duplicate keys, kiểm tra đường dẫn mở rộng/UNC/mixed-slash/symlink/junction và khóa ghi trong repo về `eval/out/`.

## 3. Câu hỏi phỏng vấn thường gặp
- **Hỏi:** Vì sao dùng thêm khoảng tin cậy Clopper–Pearson ngoài ước lượng điểm `FPR`?
  **Trả lời:** Khi `FPR = 0/70 = 0%`, chỉ nhìn ước lượng điểm có thể tạo cảm giác an toàn giả. Clopper–Pearson là khoảng tin cậy nhị thức chính xác (exact binomial CI, không phụ thuộc xấp xỉ chuẩn khi `k = 0`) cho biết ở độ tin cậy 95%, xác suất lỗi thật có thể lên tới `1 - 0.025^(1/70) ≈ 5.13%`. Để cận trên 95% xuống dưới `1%` khi `k = 0`, cần tối thiểu `n >= 369` CV hợp lệ độc lập.
- **Hỏi:** Khác biệt giữa `MRR`, `Precision@10` và `nDCG@10` khi đánh giá tìm việc làm?
  **Trả lời:** `MRR` chỉ đo vị trí kết quả phù hợp đầu tiên (phù hợp khi người dùng chỉ cần 1 kết quả đầu), `Precision@10` đo tỷ lệ kết quả đạt ngưỡng liên quan trong top 10 (nhị phân, không phân biệt top 1 với top 10), còn `nDCG@10` vừa phân biệt mức độ liên quan bậc `0/1/2/3` vừa thưởng mạnh khi kết quả bậc 3 đứng ở đầu danh sách.
