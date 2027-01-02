# RR2 Auto Farmer

App Android tự farm ngọc tím trong Royal Revolt 2. App nhìn màn hình game, quyết định, rồi chạm thay bạn. Không cần root, không cần máy tính sau khi cài, không sửa game và không có quyền truy cập mạng.

> **Đây là bản thử nghiệm.** App đã chạy trọn vòng farm với trình mô phỏng game của dự án, nhưng **chưa chạy được trận nào trong Royal Revolt 2 thật**: game bắt đăng nhập bằng tài khoản Google, còn môi trường kiểm thử không có tài khoản nào. Hãy bắt đầu bằng chế độ Chạy thử và mục [Kiểm tra nhận diện](#6-kiểm-tra-nhận-diện-trước-khi-chạy-thật). Chi tiết cái gì đã đạt, cái gì chưa nằm trong [TEST_REPORT.md](TEST_REPORT.md).

> **Rủi ro khóa tài khoản.** Game có sẵn thông báo khóa tài khoản vì vi phạm quy định, và tự động hóa thường bị nhà phát hành cấm. Hãy dùng tài khoản phụ. Bạn tự chịu rủi ro khi bật app này.

## App làm được gì

- Mở game, chờ tải, vào màn hình tìm đối thủ.
- Đọc chỉ số của đối thủ và chỉ đánh khi chỉ số nằm trong khoảng bạn đặt, mặc định 0 đến 500. Không đọc được thì đọc lại, vẫn không được thì bỏ qua, không bao giờ đánh liều.
- Dẫn hero về phía cổng thành, gọi quân, dùng phép, theo dõi thắng thua.
- Nhận thưởng và mở rương miễn phí. Rương đòi đá quý thì app chọn bỏ cuộc.
- Ghi số trận, thắng thua, ngọc tím, vàng và thức ăn đã dùng, lý do của từng quyết định.
- Tự dừng khi gặp màn hình lạ, pin yếu, máy nóng, thua nhiều trận liền, mất quyền, khóa màn hình hoặc khi bạn chuyển sang app khác.

App không có cách nào tiêu đá quý, mở rương trả phí, hồi sinh trả phí hoặc mua hàng. Các việc này bị khóa trong code, không phải là một công tắc đang tắt.

### Ngọc tím là gì

Bản tiếng Việt của game gọi Pearls là **Ngọc tím** và gọi Gems là **Đá quý**, tức tiền cao cấp. App chỉ đếm Ngọc tím. Ngọc tím đến từ rương trong Phòng Vận may (Chamber of Fortune) sau trận, từ nung chảy vật phẩm, và một số nguồn khác mà app không đụng tới. App không tự nung chảy vật phẩm, vì việc đó phá hủy đồ của bạn.

### Chỉ số phòng thủ 0 đến 500

Bản 12.11.0 **không có** chỉ số phòng thủ riêng cho đối thủ thường. Màn hình đối thủ chỉ có hai số cạnh biểu tượng cúp:

| Lựa chọn trong app | Con số trên màn hình |
|---|---|
| Cup của đối thủ | Số cạnh tên đối thủ |
| Cup nhận được khi thắng | Số trong hàng phần thưởng tối đa |
| Vùng tự vẽ | Chỗ bạn khoanh ở mục Căn chỉnh |

App không tự chọn thay bạn. Khi chưa chọn, app chỉ đọc và ghi nhật ký, không tấn công. Xem [GAME_COMPATIBILITY.md](GAME_COMPATIBILITY.md) để biết vì sao.

## Yêu cầu

| | |
|---|---|
| Android | 8.0 trở lên (API 26). Test tự động chạy trên Android 11, 13, 14, 15, 16 và 17 |
| CPU | ARM64 (hầu hết điện thoại) hoặc x86_64 |
| Royal Revolt 2 | `com.flaregames.rrtournament` 12.11.0. Bản khác có thể đổi giao diện |
| Tài khoản | Game tự đăng nhập qua Google Play services của máy. Hãy tự vào tới lâu đài trước. App này không hỏi và không đọc tài khoản |
| Dung lượng | khoảng 125 MB sau khi cài (đo trên emulator Android 13) |

## Bắt đầu

### 1. Tải APK

1. Đăng nhập GitHub, mở [tab Actions, workflow RR2 Auto Farmer - Build APK](https://github.com/nguyennquan/IPA/actions/workflows/build-rr2-apk.yml).
2. Mở lần chạy mới nhất có dấu xanh trên branch `feature/rr2-auto-farmer`.
3. Kéo xuống phần Artifacts, tải `RR2-Auto-Farmer-Android` và giải nén. Artifact được giữ 30 ngày.

Trong file nén có `RR2-Auto-Farmer-v1.0.0.apk` và file `.sha256`. Trên Windows, chạy lệnh dưới đây bằng PowerShell ở thư mục vừa giải nén rồi so với nội dung file `.sha256`:

```powershell
Get-FileHash .\RR2-Auto-Farmer-v1.0.0.apk -Algorithm SHA256
```

### 2. Cài đặt

Chép APK vào điện thoại, mở file và cho phép trình quản lý file cài ứng dụng khi Android hỏi. Play Protect có thể cảnh báo hoặc chặn, vì app cài ngoài CH Play mà lại xin quyền Trợ năng.

Nếu APK được ký bằng debug key (mặc định của workflow) thì mỗi lần build có một khóa khác, nên muốn lên bản mới bạn phải gỡ bản cũ trước, và mất cấu hình cùng thống kê. [BUILD.md](BUILD.md) hướng dẫn dùng một khóa cố định.

### 3. Bật dịch vụ Trợ năng

Mở app, vào mục **Quyền**, bấm **Mở cài đặt Trợ năng**, tìm RR2 Auto Farmer và bật lên.

Trên Android 13 trở lên, công tắc có thể bị mờ vì app không cài từ CH Play:

1. Chạm vào công tắc mờ một lần rồi đóng thông báo hiện ra.
2. Quay lại app, bấm **Mở thông tin ứng dụng**.
3. Bấm dấu ba chấm ở góc trên bên phải, chọn **Cho phép cài đặt bị hạn chế** (Allow restricted settings).
4. Bật lại dịch vụ.

Máy đang bật **Bảo vệ nâng cao** (Advanced Protection, có từ Android 16) thì không dùng được app: chế độ này chặn cài ứng dụng ngoài CH Play, và từ Android 17 chặn cả dịch vụ Trợ năng của app không phải công cụ hỗ trợ người khuyết tật. Bình thường nó tắt. Nếu bạn cần lớp bảo vệ đó thì đừng tắt nó chỉ để chạy app này.

App dùng Trợ năng để chạm thay bạn, biết khi nào bạn rời game, và hiện cửa sổ nổi. App không đọc chữ trong ứng dụng khác.

### 4. Ghi màn hình và cửa sổ nổi

- **Ghi màn hình**: Android hỏi mỗi lần bạn bấm Bắt đầu. Đây là quy định của hệ điều hành, app không nhớ hộ được. Nếu được hỏi chọn một ứng dụng hay toàn màn hình, hãy chọn **toàn màn hình**. Cầm ngang mà không thấy nút đồng ý thì cuộn khung hỏi đó xuống. Ảnh được xử lý trong máy rồi bỏ đi.
- **Cửa sổ nổi**: không cần cấp quyền "Hiển thị trên ứng dụng khác". Cửa sổ thuộc về dịch vụ Trợ năng bạn đã bật. Kéo phần chữ để dời, chạm phần chữ để mở rộng. Ô vuông đỏ là dừng khẩn cấp, có tác dụng ngay khi ngón tay chạm xuống. Khi cửa sổ che con số hay nút app cần thấy, app tự thu nhỏ nó và dời sang chỗ trống; mỗi lần vào trận thì đưa nó về mép trái, tránh chỗ camera khoét màn hình. App không dời cửa sổ trong lúc bạn đang chạm vào nó.
- **Thông báo**: không bắt buộc. Cho phép thì có thêm nút tạm dừng và dừng trong thanh thông báo.

### 5. Chọn chỉ số và giới hạn

Trong mục **Cài đặt**:

1. Phần **Chọn đối thủ**: chọn con số nào là chỉ số phòng thủ, đặt khoảng thấp nhất và cao nhất.
2. Phần **Khi nào thì dừng**: đặt số trận, thời gian chạy, mục tiêu ngọc tím, mức thức ăn, mức pin. Khi hết thời gian, app không tìm thêm đối thủ và không mở trận mới; trận đang đánh vẫn được đánh xong và nhận thưởng rồi app mới dừng.

Trong game, nên bật thêm cảnh báo khi tiêu đá quý (Gem Spend Warning Threshold) để có hai lớp bảo vệ.

### 6. Kiểm tra nhận diện trước khi chạy thật

Việc này không chạm vào game.

1. Mục **Điều khiển**, bấm **Kiểm tra nhận diện**. Game mở ra, cửa sổ nổi cho biết app đang thấy màn hình nào và đọc được số gì. App chỉ nhìn khi game đang ở trước.
2. Tự tay đi qua các màn hình: lâu đài, đối thủ, trong trận, kết quả, rương. So điều app báo với điều bạn thấy.
3. Chỗ nào app nhận sai thì chụp ảnh và căn chỉnh theo [CALIBRATION.md](CALIBRATION.md).
4. Để nguyên **Chạy thử (Dry Run)**, bấm **Bắt đầu** và đọc mục **Nhật ký**: app ghi lại việc nó định làm mà không chạm. Gặp màn hình chưa nhận ra, cửa sổ nổi hiện "Màn hình lạ, chưa nhận ra" và app nhìn tiếp trong lúc bạn tự bấm qua.

### 7. Chạy thật

Tắt **Chạy thử (Dry Run)**, bấm **Bắt đầu**, và ngồi xem vài trận đầu.

## Dừng app

| Cách | Tác dụng |
|---|---|
| **Tạm dừng** trên cửa sổ nổi, trong app hoặc thông báo | Ngừng thao tác, giữ phiên và số liệu |
| **Dừng** | Kết thúc phiên, lưu số liệu |
| **Dừng khẩn cấp** | Nhả tay ngay, kết thúc phiên, ngừng ghi màn hình |
| Mở app khác, kéo thanh thông báo xuống, khóa máy | App tự tạm dừng. Bấm Tiếp tục thì app đưa game trở lại rồi chạy tiếp |
| Về màn hình chính | App không biết bạn muốn thoát hay game tự đóng, nên cửa sổ nổi đếm ngược 10 giây rồi app mở lại game, tối đa 3 lần mỗi giờ. Muốn thoát thì bấm dừng trong lúc đó. Lúc chạy thử, hoặc khi đã tắt **Mở lại game khi game tự đóng** trong Cài đặt, app tạm dừng |
| Tắt dịch vụ Trợ năng | App mất hẳn khả năng chạm |

Khi bạn tự chạm vào màn hình trong lúc app đang giữ tay, Android hủy cú chạm của app.

## Các chế độ tự động

Mỗi phần bật tắt riêng trong **Cài đặt**.

- **Tự tìm đối thủ**: tắt thì app chờ bạn mở màn hình đối thủ, rồi đọc chỉ số và quyết định.
- **Tự đánh**: tắt thì bạn tự điều khiển trận, app chờ kết quả rồi làm tiếp. Bản 12.11.0 không có auto battle sẵn, nên app tự dẫn hero. Theo mã của game, cách kéo của app đúng cho cả kiểu "Cổ điển" lẫn kiểu "Cần", nên bạn không phải đổi gì trong Tùy chọn của game.
- **Tự gọi quân, Tự dùng phép**: chỉ nhấn ô đang sáng, theo thứ tự bạn xếp. App không bao giờ nhấn cuộn phép, vì cuộn phép tốn đá quý.
- **Tự nhận thưởng**.
- **Tự mở rương miễn phí**: mở theo thứ tự bạn chọn, không mở lại rương đã mở, dừng khi game đòi đá quý. Không phân biệt được miễn phí hay trả phí thì app tạm dừng và ghi rõ lý do.
- **Khi nhận vật phẩm**: giữ lại (mặc định) hoặc bán lấy vàng.

## Khi có trục trặc

App luôn ghi lý do dừng trên cửa sổ nổi, ở Bảng chính và trong Nhật ký.

| Hiện tượng | Nguyên nhân thường gặp và cách xử lý |
|---|---|
| Nút Bắt đầu bị mờ | Chưa bật Trợ năng hoặc chưa cài game. Xem dòng nhắc ở đầu trang |
| "Đã bật trong Cài đặt nhưng chưa hoạt động" | App từng bị buộc dừng. Tắt rồi bật lại dịch vụ Trợ năng |
| Phiên tắt sau vài phút, không báo lỗi | Hãng máy tắt app chạy nền. Mục Quyền, bấm **Mở cài đặt pin**, cho chạy không giới hạn |
| Dừng vì màn hình lạ | Game hiện hộp thoại app chưa biết. Tự đóng hộp thoại rồi bấm Tiếp tục. Bật **Lưu ảnh khi gặp màn hình lạ** để có ảnh mà căn chỉnh |
| Không đọc được chỉ số đối thủ | Thường do game đổi giao diện. Dùng **Thử đọc số trong vùng** ở mục Căn chỉnh |
| "Game không nối được tới máy chủ dù đã thử lại nhiều lần" | App đã bấm nút thử lại của game vài lần, mỗi lần chờ lâu hơn. Kiểm tra mạng, rồi mở game bằng tay xem nó có đang chờ đăng nhập Google không. Vào được lâu đài thì bấm Tiếp tục |
| "Game không còn ở trước màn hình" dù bạn không rời game | Có thứ đè lên game, như bảng tiện ích chơi game hoặc cảnh báo của hệ thống. Dòng lý do ghi gói nào đang che. Đóng nó rồi bấm Tiếp tục |
| Game đứng hình hoặc đen màn hình | App chỉ báo và dừng. Android không cho app thường tắt app khác, nên bạn phải tự đóng rồi mở lại game |
| Ghi màn hình tự ngắt khi khóa máy | Các bản Android mới dừng ghi màn hình khi khóa. Mở khóa, bấm Tiếp tục rồi đồng ý lần nữa |

Mục **Thiết bị** có nút sao chép thông tin máy để gửi kèm khi báo lỗi. Nhật ký lưu ra file được; hãy đọc qua trước khi gửi cho người khác.

## Khi game cập nhật giao diện

App lấy biểu tượng và font chữ trực tiếp từ bản game đang cài, nên thay đổi màu sắc hay kích thước nhỏ thường không ảnh hưởng. Khi nút bị đổi chỗ hoặc đổi hình:

1. Mục **Thiết bị**, xem dòng **Biểu tượng và chữ số mẫu**. "Đọc đủ từ game" là tốt; nếu báo thiếu thì game đã đổi tên file.
2. Chạy **Kiểm tra nhận diện** để biết màn hình nào bị ảnh hưởng.
3. Khoanh vùng hoặc cắt ảnh mẫu mới theo [CALIBRATION.md](CALIBRATION.md).

## Quyền riêng tư

App không khai báo quyền `INTERNET`, nên Android không cho nó gửi dữ liệu ra ngoài. Ảnh màn hình nằm trong bộ nhớ và bị bỏ ngay, trừ ảnh bạn tự chụp và ảnh chẩn đoán khi bạn bật tùy chọn đó. App không hỏi tài khoản game.

## Giới hạn đã biết

Đọc [KNOWN_ISSUES.md](KNOWN_ISSUES.md) trước khi dùng. Những điểm chính:

- Chưa có trận nào được kiểm chứng trên game thật.
- Máu hero, đồng hồ trận và vị trí hero chỉ đọc được khi bạn khoanh vùng.
- Cách dẫn hero dựa trên camera, tốc độ và thời gian trận đọc từ mã của game. Trình mô phỏng dùng đúng các số đó nên không thay được một trận thật.

## Tài liệu

| File | Nội dung |
|---|---|
| [ARCHITECTURE.md](ARCHITECTURE.md) | Cấu trúc code, máy trạng thái, các lớp an toàn |
| [GAME_COMPATIBILITY.md](GAME_COMPATIBILITY.md) | Kết quả phân tích bản game 12.11.0 |
| [CALIBRATION.md](CALIBRATION.md) | Căn chỉnh và đo độ chính xác |
| [BUILD.md](BUILD.md) | Tự build, ký APK, chạy test |
| [TEST_REPORT.md](TEST_REPORT.md) | Trạng thái từng chức năng, kèm bằng chứng |
| [EMULATOR_TEST_REPORT.md](EMULATOR_TEST_REPORT.md) | Môi trường giả lập và kết quả chạy game |
| [KNOWN_ISSUES.md](KNOWN_ISSUES.md) | Giới hạn, phần chưa kiểm chứng |
| [CHANGELOG.md](CHANGELOG.md) | Thay đổi theo phiên bản |

Royal Revolt 2 là sản phẩm của flaregames. Dự án này không liên quan tới flaregames và không kèm bất kỳ tài nguyên nào của game.
