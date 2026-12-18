# TG-042 — Ghi chú phỏng vấn

## Kiến trúc và cách kiểm chứng

- `calibrator.py` mô phỏng `match-v1` bằng số nguyên theo đơn vị một phần triệu. Mỗi thành phần `AVAILABLE` được làm tròn `HALF_UP` trước khi tính trung bình có trọng số. Kết quả tổng hợp được làm tròn lần nữa theo cùng quy tắc. `CONFIRMED_MISSING` tăng mẫu số của điểm kỹ năng. Một kỹ năng `UNKNOWN` nằm ngoài mẫu số. Khi không có thành phần khả dụng mang trọng số dương, điểm tổng hợp là `UNKNOWN`.
- Lưới `simplex grid` luôn có baseline `45/30/20/5`. Với `step=10`, chương trình chấm 276 bộ trọng số trên 16 truy vấn calibration. `nDCG@10`, `Precision@10`, `MRR`, khoảng cách L1 và thứ tự tuple tạo thứ tự lựa chọn xác định. Tập 32 truy vấn held-out chỉ chấm hai cấu hình sau khi chốt trọng số.
- `cli.py` kiểm tra SHA-256 trên chính các byte được phân tích, xác thực nguồn gốc bundle và kiểm tra qrel so với tập hồ sơ đủ quyền ở cả hai split. Đường dẫn output sai bị từ chối trước khi chạy. Kết quả được ghi atomically. Thời gian thực thi đi ra stdout riêng để JSON có thể so sánh từng byte.
- `fairness.py` dùng `fairnessCohort` sau khi xếp hạng. Counterfactual giữ nguyên kỹ năng, kinh nghiệm, địa điểm, UUID, đối thủ và IDF. Chương trình thay headline theo bốn phong cách rồi đo chênh lệch điểm và vị trí. Thay đổi headline có thể làm đổi điểm semantic ngay cả khi các trường còn lại giống nhau.
- Kiểm toán cohort exposure so sánh tỷ lệ hiện diện trong Top 10 với tỷ lệ hồ sơ đủ điều kiện. Bộ sinh TG-037 gán archetype bằng `i % 8` và cohort bằng `i % 4`, nên kết quả exposure là mô tả trên dữ liệu tổng hợp. Tám nhóm CV Stage 1 đều được báo cáo cùng Wilson và Clopper–Pearson 95%. Không quan sát thấy false positive vẫn có thể đi kèm cận trên vượt 1%.

## Câu hỏi phỏng vấn

**Vì sao phải làm tròn hai lần?** Tử số dùng các điểm thành phần đã được làm tròn theo hợp đồng Java. Làm tròn một lần sau cùng có thể lệch một đơn vị ở chữ số thứ sáu và đổi thứ tự khi đồng điểm.

**Làm sao kiểm chứng held-out không ảnh hưởng tuning?** API chọn trọng số chỉ nhận `PreparedSplit` calibration. Test thay qrel held-out và xác nhận trọng số vẫn như cũ. Mỗi lượt đánh giá so baseline với bộ đã chọn đúng một lần trên held-out và ghi delta có dấu.

**Vì sao dùng grid search thay vì tối ưu liên tục?** Bốn trọng số nguyên với bước hữu hạn cho phép duyệt mọi ứng viên và tái hiện thứ tự phá hòa. Chi phí tăng theo số cấu hình và số cặp query–document. Tính trước các thành phần và vector TF-IDF theo split giúp dùng lại phần việc đó giữa các ứng viên.

**Kết quả audit nói được điều gì?** Counterfactual cho thấy độ nhạy với cách trình bày headline trong phép thử có kiểm soát. Exposure ghi nhận phân bố Top 10 của bộ sinh. Stage 1 ước lượng sai số theo nhóm CV tổng hợp. Cần dữ liệu đại diện và thiết kế kiểm định riêng để kết luận về nhóm nhân khẩu học thật.

[Kết quả đo và các cổng kiểm chứng](IMPLEMENTATION-REPORT.md)
