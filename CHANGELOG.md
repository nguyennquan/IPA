# Thay đổi

## 1.0.0 (bản thử nghiệm)

Bản đầu tiên.

- Vòng farm đầy đủ: mở game, tìm đối thủ, đọc chỉ số, đánh hoặc bỏ qua, điều khiển trận, nhận thưởng, mở rương miễn phí, ghi thống kê, lặp lại.
- Lọc đối thủ theo khoảng 0 đến 500, hai cách đọc số độc lập phải khớp nhau trên nhiều khung hình.
- Con số hay cái giá nào bị cửa sổ nổi của app che, dù chỉ một phần, thì app dời cửa sổ rồi đọc lại, không đoán từ phần còn ló ra.
- Ngọc tím và thức ăn được đọc lại mỗi lần về lâu đài. Lần nào không đọc lại được, Nhật ký ghi rõ là đang dùng số cũ.
- Rương được cộng vào thống kê ngay khi mở, nên vẫn đủ khi bạn dừng giữa chừng hoặc khi một hộp quảng cáo che lâu đài.
- Danh sách cho phép với từng nút bấm; không có đường nào tiêu đá quý hay tiền thật.
- Dẫn hero bằng một ngón tay kéo và giữ, đúng cho cả hai kiểu điều khiển của game, trong lúc ngón khác bấm ô quân và ô phép; hero đứng yên thì tự dò hướng khác. Biết hero đang đi hay đứng nhờ mặt đất, kể cả khi quân lính vây quanh.
- Máy càng chậm thì trong trận app càng ít tìm lại ô quân và đọc lại chữ, để dành thời gian dẫn hero và gọi quân.
- Rương chỉ được mở sau hai lần nhìn liên tiếp đều thấy không có giá; không chắc thì tạm dừng.
- Nhìn lại trước khi nhấc tay: màn hình đổi trong lúc app đang chạm thì app rút tay ra, không bấm nhầm nút vừa hiện.
- Nhường người dùng: họ đang bấm trong cửa sổ nổi thì app chờ, họ đặt tay vào đó giữa lúc app đang chạm thì app rút tay ra, không bấm nút của game.
- Bấm Tạm dừng hoặc Dừng thì app không chạm vào game thêm lần nào, kể cả khi nó đang nhìn màn hình dở dang.
- Tắt Trợ năng đúng lúc app đang chạm vào game thì app tạm dừng và ghi rõ lý do, không báo nhầm là lỗi trong app.
- Chạy thử (Dry Run) bật sẵn, Kiểm tra nhận diện, dừng khẩn cấp.
- Android tự đóng hộp thoại xin ghi màn hình, ví dụ vì máy vừa xoay, thì app hỏi lại chứ không coi là bạn từ chối.
- Ghi màn hình mà không nhận được khung hình nào thì app tạm dừng và nói rõ; bấm Tiếp tục là app xin ghi lại từ đầu.
- Android không cho ghi màn hình dù bạn đã đồng ý, ví dụ vì sự đồng ý đã hết hạn, thì app báo lý do chứ không bị tắt ngang.
- Dừng theo số trận, thời gian, mục tiêu ngọc tím, vàng, thức ăn, pin và số trận thua liên tiếp. Hết giờ thì không mở trận mới; trận đang đánh vẫn được đánh xong và nhận thưởng.
- Cửa sổ nổi đang thu nhỏ vẫn nói vì sao app tự dừng, app không hiểu màn hình nào, và khi nào game sắp được mở lại.
- Cửa sổ nổi kéo được, tự tránh chỗ sắp chạm, tự dời đi khi che thứ app cần đọc, tránh chỗ camera khoét màn hình. Nút dừng khẩn cấp nằm yên một chỗ và có tác dụng ngay khi chạm xuống.
- Căn chỉnh trên điện thoại: khoanh vùng, cắt ảnh mẫu, thử đọc số, đo độ chính xác, xuất và nhập cấu hình.
- Khôi phục khi mất mạng, game tắt, hộp thoại lạ, màn hình đen, đồng hồ trận đứng yên. Tạm dừng thì ghi rõ lý do: thứ gì đang che game, máy chủ không nối được, pin yếu.
- Giao diện tiếng Việt: Bảng chính, Điều khiển, Cài đặt, Căn chỉnh, Thống kê, Nhật ký, Thiết bị, Quyền.

Chưa kiểm chứng trên Royal Revolt 2 thật, xem [KNOWN_ISSUES.md](KNOWN_ISSUES.md).
