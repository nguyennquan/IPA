# Giới hạn và phần chưa kiểm chứng

## Chưa kiểm chứng trên game thật

Môi trường kiểm thử chạy được game tới màn hình kết nối nhưng không ra được tới máy chủ của game. Vì vậy những điều sau **chưa ai thấy hoạt động trên Royal Revolt 2 thật**:

| Phần | Đã kiểm tra tới đâu | Rủi ro khi dùng thật |
|---|---|---|
| Nhận ra lâu đài, màn hình đối thủ, trong trận, kết quả, rương | Trên khung hình ghép từ biểu tượng và font lấy trong file game, và trên trình mô phỏng. Cỡ chữ, nút, thanh tài nguyên theo số đo đọc từ code của game | Vị trí chính xác của từng thành phần có thể khác. App không nhận ra thì dừng |
| Đọc cup của đối thủ | Như trên, với font số của chính game | Nền thật nhiều chi tiết hơn |
| Dẫn hero tới cổng thành | Trên trình mô phỏng có camera, đường cong, tường và tốc độ lấy theo số đọc từ mã của game | Số đọc từ mã có thể khác trận thật. Khi đó hero đi sai hướng, app phải dò, trận có thể thua hoặc hết giờ |
| Màn hình lúc đang tìm đối thủ và lúc tải trận | Chỉ biết từ file game | App chờ tới hết giờ rồi khôi phục hoặc tạm dừng |
| Rương trong Phòng Vận may | Trình mô phỏng | Phải khoanh vùng rương trước, xem mục dưới |

Cách tự kiểm chứng an toàn: **Kiểm tra nhận diện**, rồi **Chạy thử (Dry Run)**. Cả hai đều không chạm vào game.

## Giới hạn do game

- **Không có chỉ số phòng thủ của đối thủ.** Bản 12.11.0 chỉ hiện cup của đối thủ và cup nhận được khi thắng. Bạn phải chọn số nào đóng vai trò chỉ số phòng thủ; chưa chọn thì app không tấn công.
- **Không có số lượt mở rương còn lại.** App mở rương cho tới khi game hiện hộp thoại đòi đá quý, rồi chọn bỏ cuộc.
- **Chỉ hỗ trợ game ở tiếng Anh hoặc tiếng Việt.**
- **Tài khoản mới phải tự chơi phần hướng dẫn.** App không biết các màn hình của phần này và sẽ tạm dừng.

## Giới hạn do Android

- **App không tắt được game bị treo.** Android không cho ứng dụng thường đóng ứng dụng khác. App báo nguyên nhân và tạm dừng, bạn tự đóng rồi mở lại game.
- **Phải đồng ý ghi màn hình mỗi lần bắt đầu.** Khóa máy có thể làm việc ghi màn hình dừng hẳn, tùy phiên bản Android.
- **Lần đầu mở game toàn màn hình**, Android phủ lời nhắc về cách thoát toàn màn hình lên game. Bạn bấm xác nhận một lần, app không bấm thay.
- **Hãng máy có thể tắt app chạy nền** để tiết kiệm pin. Cho app chạy không giới hạn ở mục Quyền.

## Giới hạn của app

- **Rương phải được khoanh vùng** ở mục Căn chỉnh. Game vẽ rương bằng mô hình 3D nên trong file không có ảnh nào làm mẫu được. Không thấy rương nào sau 10 giây thì app tạm dừng và nhắc bạn.
- **Rương trông không giống miễn phí thì app không mở.** Thấy một con số, hoặc một hình giống viên đá quý trên rương, là app chờ rồi tạm dừng để bạn tự xem. App thà bỏ sót rương miễn phí còn hơn bấm nhầm rương tốn đá quý.
- **Máu hero, đồng hồ trận và vị trí hero** chỉ dùng được khi bạn khoanh vùng. Không khoanh thì app vẫn đánh, nhưng không ưu tiên phép hồi máu theo máu thật và phát hiện game treo chậm hơn.
- **App không biết bản đồ.** Hero đi theo hướng đọc từ mã của game, thấy mặt đất đứng yên thì thử hướng khác. Khi quân hai bên đông, chúng che mặt đất nên app thường không biết hero có đang đi hay không và cứ giữ hướng cũ.
- **Điện thoại nhìn chậm hơn 4 giây một lượt thì thường thua.** Tính trên trình mô phỏng: tới 4 giây một lượt hero vẫn kịp tới cổng ở kiểu "Cổ điển", tới 2,5 giây ở kiểu "Cần".
- **App không tự nung chảy vật phẩm** để lấy ngọc tím, vì việc đó phá hủy đồ của bạn.
- **Tốc độ nhận diện trên điện thoại thật chưa đo.** Số đo hiện có là của máy tính và emulator, xem [TEST_REPORT.md](TEST_REPORT.md).
- **APK ký bằng debug key** nếu chưa khai báo khóa riêng, nên bản mới không cài đè lên bản cũ. Cách khắc phục nằm ở [BUILD.md](BUILD.md).

## Cần thêm dữ liệu gì để hoàn thiện

Ảnh chụp toàn màn hình, đúng độ phân giải, đã che tên tài khoản:

1. Lâu đài, màn hình đối thủ, lúc đang tìm, lúc tải trận.
2. Trong trận: đầu trận, giữa trận, khi hero yếu máu.
3. Thắng, thua, hồi sinh.
4. Phòng Vận may trước và sau khi mở rương, lúc trúng bẫy, lúc nhận vật phẩm.

Mục Căn chỉnh có sẵn chức năng chụp và đo độ chính xác trên chính các ảnh này, làm ngay trên điện thoại.
