# Tương thích với Royal Revolt 2

Tài liệu này ghi những gì đọc được từ bản cài **12.11.0** và mức độ chắc chắn của từng điều. App không kèm, không sửa và không ký lại bất kỳ phần nào của game.

Ba mức bằng chứng:

- **File**: đọc trực tiếp từ file cài đặt (manifest, asset, bảng ngôn ngữ, thư viện native).
- **Chạy thật**: thấy trên màn hình khi chạy game trong máy ảo.
- **Chưa rõ**: suy ra từ file nhưng chưa thấy trên màn hình, hoặc chưa có dữ liệu.

## File cài đặt

| | |
|---|---|
| File | `Royal+Revolt+2_+Tower+Defense_12.11.0_APKPure.xapk`, 138.515.972 byte |
| SHA-256 | `2279f6a4d627bc964ff77a6939cba569a186b22ac1bf16e069f09c5b00db3fd0` |
| Toàn vẹn | `unzip -t` không báo lỗi |
| Package, phiên bản | `com.flaregames.rrtournament`, 12.11.0 (236) |
| Activity khởi động | `com.keenflare.rrtournament.RRActivity` |
| SDK | minSdk 24, targetSdk 36 |
| CPU | chỉ có thư viện `arm64-v8a` |
| Đồ họa | OpenGL ES 2.0, engine riêng của keen games (`libkeengame.so`), không phải Unity hay Unreal |

| Split APK | SHA-256 |
|---|---|
| `com.flaregames.rrtournament.apk` | `689a5c82652268807ea9795b66ce102de28df3407ae67c73425afa2daac7c684` |
| `config.arm64_v8a.apk` | `217378b9992b9ae25a715a346cd7035d8781848f28960dad4c634e21aaade1d2` |
| `config.en.apk` | `d571ac3cfeb65cc129ad3f285bfba2a6babf5f24c835f62e7d80b971f4e89808` |
| `config.mdpi.apk` | `1807deda5a336324969cca407a074d465a464a849e86799bd960ef7ce05bcbb6` |

Cả bốn APK qua được `apksigner verify` và cùng một chứng chỉ của flaregames GmbH, SHA-256 `412522ea4494e6640d7515d3280412b8eb1524db93a520ac4ec3ffa7321aecc4`. Phải cài đủ cả bốn bằng `adb install-multiple`; chỉ cài file đầu tiên thì thiếu thư viện native.

Game tải thêm dữ liệu sau khi cài (gói lớn nhất khoảng 240 MB), nên lần chạy đầu cần mạng ổn định.

## Trả lời các câu hỏi về cơ chế

| Câu hỏi | Kết luận | Bằng chứng |
|---|---|---|
| Ngọc tím là gì | Pearls. Bảng tiếng Việt của game dịch đúng là "Ngọc tím", biểu tượng viên ngọc tím | File |
| Khác gì đá quý | Gems, "Đá quý", là tiền cao cấp, mua được bằng tiền thật | File |
| Kiếm ngọc tím thế nào | Rương trong Phòng Vận may, nung chảy vật phẩm, hầm ngục. Ngoài ra có hai nguồn tốn tiền mà app không dùng: tiêu đá quý và rương ngọc tím hằng ngày trả phí | File |
| Khi nào được mở rương | Phòng Vận may mở ra sau trận | File, chưa thấy trên màn hình |
| Số lượt mở miễn phí | Game **không** hiện con số này. Rương miễn phí cho tới khi mở trúng bẫy; lúc đó game hỏi thử lại bằng đá quý hoặc bỏ cuộc | File, chưa thấy trên màn hình |
| Cup của tài khoản | Số cạnh biểu tượng cúp ở lâu đài | File, chưa thấy trên màn hình |
| Cup của đối thủ | Số cạnh biểu tượng cúp trên hàng tên đối thủ | File, chưa thấy trên màn hình |
| Cup nhận được | Số cạnh biểu tượng cúp trong hàng "MAXIMUM REWARD:" ("Phần thưởng Tối đa:") | File, chưa thấy trên màn hình |
| Chỉ số phòng thủ của đối thủ | **Không tồn tại** trên màn hình đối thủ thường. "Defense Rating" ("Hiệu suất Phòng thủ") chỉ xuất hiện trong nội dung về liên minh và Chinh phục | File |
| Chi phí | Tấn công tốn thức ăn, đổi đối thủ tốn vàng | File |
| Auto battle có sẵn | Không tìm thấy trong bảng ngôn ngữ | File |

Vì không có chỉ số phòng thủ riêng, app buộc bạn tự chọn con số nào đóng vai trò đó. Chưa chọn thì app không tấn công. App không tự lấy tổng cup của đối thủ thay thế.

## Bố cục giao diện

Các số dưới đây đọc từ code vẽ giao diện trong `libkeengame.so`. Đơn vị là đơn vị giao diện của game, không phải pixel: ở 1280x720 một đơn vị là 1 pixel, ở 1920x1080 là 1,6875 pixel, ở 2560x1440 là 2,25 pixel.

| Thành phần | Kích thước, cách vẽ |
|---|---|
| Chữ | Chữ hoa và chữ số cao bằng 0,84 lần cỡ font. Cỡ mặc định 16, chữ trên nút 20 |
| Nút có giá | Cao 90, rộng 220 đến 300. Tên nút ở trên, bên dưới là biểu tượng tiền rộng 32 và con số cỡ 36 |
| Nút Tấn công, nút đối thủ khác | **Luôn** hiện con số giá, kể cả khi giá bằng 0. Vì vậy app coi việc không thấy giá là "chưa đọc được", không phải miễn phí |
| Thanh tài nguyên ở lâu đài | Bốn thanh 200x61 xếp dọc ở góc trên bên trái: vàng, đá quý, ngọc tím, thức ăn. Số cỡ 20 |
| Hàng tên đối thủ | Biểu tượng cúp 40x40, ngay sau là cup của đối thủ, cỡ 16. Đây là con số nhỏ nhất app phải đọc |
| Hàng phần thưởng | Biểu tượng cao 36, số cỡ 30, hoặc 24 khi có hơn ba phần thưởng |
| Thanh cup của chính người chơi ở lâu đài | Cùng hình chiếc cúp nhưng không đặt cỡ riêng (ảnh gốc 64x64), số cỡ 20 nằm bên trái cúp |
| Ô quân, ô phép | Khoảng 128, một số chế độ thu còn 0,8 lần. Ô quân hình khiên, ô phép tròn, khung xanh hoặc tím |
| Cuộn phép (tốn đá quý) | Hình thoi, không có khung tròn hay khung khiên. Trong 1.533 hình khác của game không có cuộn phép nào bị app nhận nhầm là ô được phép bấm |
| Biểu tượng tiền | Vàng, đá quý và ngọc tím là ảnh động 16 đến 33 khung hình, thức ăn là ảnh tĩnh |
| Hộp thoại | Phần màn hình phía sau tối còn một nửa trong 0,133 giây, hộp thoại trượt vào 15 đơn vị |
| Cú bấm | Nút chỉ kích hoạt khi ngón tay đặt xuống trên nút và nhấc lên lúc còn ở trên nút. Trượt ra ngoài rồi nhấc thì không tính |
| Nút đang bị nhấn | Cả nút hạ xuống 4 đơn vị và tối còn 0,627 lần, trở lại trong 0,2 giây sau khi nhấc |
| Hộp hồi sinh hero | Ở gần mép dưới. Nút hồi sinh (đá quý) rộng 220, cao 90 nằm bên trái nút rút lui, ở màn hình 16:9 có thể đè lên ô quân thứ ba |

Mức chắc chắn: **File**. Riêng công thức cỡ chữ và tỷ lệ phóng đã được đối chiếu với màn hình thật, đo trên hộp thoại mất kết nối của game ở ba độ phân giải:

| Màn hình | Bề rộng dòng thông báo | Chữ hoa ở dòng thông báo | Chữ hoa trên nút |
|---|---|---|---|
| 1280x720 | 287 pixel, 287,0 đơn vị | 13 pixel (tính ra 13,4) | 17 pixel (tính ra 16,8) |
| 1920x1080 | 485 pixel, 287,4 đơn vị | 22 pixel (tính ra 22,7) | 27 pixel (tính ra 28,4) |
| 2400x1080 | 485 pixel, 287,4 đơn vị | 22 pixel (tính ra 22,7) | 27 pixel (tính ra 28,4) |

## Trận đấu: camera, điều khiển, thời gian

Đọc từ mã máy của `libkeengame.so` và từ dữ liệu cân bằng của phần hướng dẫn (`balancing_tutorial_battlebasics`). Mức chắc chắn: **File**. Chưa ai thấy một trận thật để đối chiếu, và máy chủ có thể gửi về các con số khác.

| Điều đọc được | Chi tiết |
|---|---|
| Hero luôn ở giữa màn hình | Camera nhìn xuống 45°, góc mở 45°, cách hero 7,5 đơn vị theo chiều ngang và 7,5 theo chiều cao |
| Camera xoay theo đường | Hướng tới cổng thành luôn chạy chếch lên bên phải, khoảng 38° so với phương ngang của màn hình, cả sau khúc cua |
| Hai kiểu điều khiển | Trong Tùy chọn của game: "Cổ điển", hoặc "Cần" đặt bên trái hay bên phải |
| Kiểu "Cổ điển" | Hero đi về phía ngón tay đang giữ. Nhấc tay thì dừng trong nửa giây. Chạm nhanh dưới 0,2 giây thì hero tự đi tới chỗ đó hoặc đánh kẻ địch ở đó |
| Kiểu "Cần" | Tâm của cần là chỗ ngón tay **chạm xuống**, bất kỳ đâu trên mặt đất. Hero đi theo hướng ngón tay kéo ra khỏi tâm; giữ yên một chỗ thì hero không đi |
| Nhiều ngón tay cùng lúc | Game nhận tới tám ngón riêng biệt: một ngón dẫn hero, ngón khác bấm ô quân |
| Hero tự đánh | Có kẻ địch trong tầm là đánh, kể cả đang đi. App không phải chỉ mục tiêu |
| Tường hai bên đường | Hero trượt dọc theo tường, không bị kẹt lại |
| Tốc độ hero | 3 đơn vị mỗi giây ở mọi cấp; một ô đường dài 5 đơn vị |
| Thời gian một trận | Theo số ô đường: 13 ô 80 giây, 15 ô 90, 17 ô 102, 19 ô 114, 21 ô 126, 23 ô 138, 25 ô 150 |
| Ô quân và ô phép | Có cờ khiến ô vẫn được dùng khi ngón tay trượt ra ngoài. App rút tay khỏi ô thì quân hoặc phép đó có thể vẫn được dùng; hai loại này không tốn đá quý |

Vì vậy app dẫn hero bằng cách đặt ngón tay xuống cạnh hero rồi **kéo ra** theo hướng lên bên phải 40° và giữ ở đó. Cách này đúng cho cả hai kiểu điều khiển nên bạn không phải đổi Tùy chọn của game. Nếu hướng đọc được từ file mà sai, app thấy mặt đất không trôi thì thử lần lượt các hướng khác. Cách dò này chỉ bù được sai lệch vừa phải, xem [KNOWN_ISSUES.md](KNOWN_ISSUES.md).

## Khởi động và đăng nhập

Đọc từ phần native và phần Java của game. Mức chắc chắn: **File**, và khớp với những gì thấy khi chạy thật.

| Bước | Điều game làm |
|---|---|
| Lấy danh sách máy chủ | Tải từ `serverlists.rr2-cloud.net` bằng HTTP thường, thử tối đa ba lần. Không được thì dùng máy chủ mặc định `rr2-live-1-alb.rr2-cloud.net` qua HTTPS |
| Xin giấy đăng nhập | Hỏi Google Sign-In của Google Play services để lấy một ID token. Máy chưa có tài khoản thì mở màn hình đăng nhập của Google |
| Có token | Gửi yêu cầu đăng nhập tới máy chủ |
| Không có token | Chờ 15 giây rồi báo "Cannot connect to server", **không gửi gì** tới máy chủ của game |
| Bấm "Take me back!" | "Could not establish connection" khoảng 14 giây, "Connecting…" khoảng 24 giây, rồi hộp thoại hiện lại |

Vì vậy bản 12.11.0 trên Android **không vào được bằng tài khoản khách**. Bảng ngôn ngữ có dòng "KHÔNG ĐĂNG NHẬP", nhưng trong code chạy trên Android không có đường nào tới yêu cầu đăng nhập mà thiếu token của Google. Muốn đi tiếp phải có một tài khoản Google trên máy có Google Play services thật.

Thông báo lỗi của game dễ gây hiểu nhầm: nó nói về mạng cả khi thứ còn thiếu là đăng nhập. Trong máy ảo, máy chủ mặc định trả lời được (HTTP 303, chứng chỉ hợp lệ) mà game vẫn không mở một kết nối nào tới nó.

## App dựa vào điều gì của game

| Điều app dùng | Khi game đổi thì sao |
|---|---|
| Biểu tượng (cúp, nút trận chiến, nút quay lại, tiền tệ, khung ô quân và ô phép...) đọc từ asset | Đổi hình: app tự theo. Đổi tên file: mục Thiết bị báo thiếu |
| Font chữ số của game | Đổi font: app tự theo. Đổi định dạng file: chỉ còn OCR, app sẽ từ chối tin số nếu bật "Bắt buộc hai cách đọc" |
| Nhãn tiếng Anh và tiếng Việt | Đổi chữ: màn hình đó thành "lạ", app dừng |
| Công thức phóng giao diện theo độ phân giải | Đổi công thức: nhận diện biểu tượng giảm, cần cắt ảnh mẫu |
| Hero ở giữa màn hình, đường chạy lên bên phải | Đổi camera: hero đi sai hướng, app tự dò hướng khác nên trận chậm hơn hoặc thua |

Ngôn ngữ khác tiếng Anh và tiếng Việt chưa được hỗ trợ. Hãy đổi ngôn ngữ game sang một trong hai.

## Đã thấy khi chạy thật

Trong ba máy ảo x86_64 có dịch lệnh ARM64: một máy Android 13, và emulator chính thức của Google với Android 11 và Android 14. Chi tiết ở [EMULATOR_TEST_REPORT.md](EMULATOR_TEST_REPORT.md).

- Cài đủ bốn APK, `primaryCpuAbi=arm64-v8a`, phiên bản khớp.
- Game khởi động được ở 1280x720, 1920x1080 và 2400x1080, vẽ được màn hình mở đầu, hiện số phiên bản 12.11.0.
- Game dừng ở bước đăng nhập, như mục "Khởi động và đăng nhập" ở trên mô tả. Trên emulator Android 11, 85 giây sau khi mở, game tự gọi màn hình đăng nhập Google. Máy không có tài khoản nào nên Google chuyển sang trang thêm tài khoản, rồi trang đó báo không liên lạc được với máy chủ của Google, vì mạng của môi trường thử không cho tới các địa chỉ này. Không ai đăng nhập trong lúc thử.
- Khi không vào được, game hiện hộp thoại có một nút và không tự thử lại; phải bấm nút đó. App đã nhận ra hộp thoại này và bấm đúng nút, game phản ứng.

Mọi màn hình sau bước đăng nhập **chưa được nhìn thấy**.

## Chưa rõ, cần kiểm tra trên game thật

- Hình dạng màn hình lúc đang tìm đối thủ và lúc tải trận.
- Vị trí và hình dáng các rương trong Phòng Vận may. Game vẽ rương bằng mô hình 3D nên trong file không có ảnh rương để làm mẫu. Vị trí cũng không đọc trước được: code đặt tối đa 6 rương vào các điểm `helper_chest` của mô hình phòng (`treasure_chamber_scene_a`, `_b` hoặc `_c.smodel`), mà cả ba mô hình đều không có trong XAPK, game tải về sau. Bạn phải khoanh vùng, nhưng chỉ một lần cho mỗi máy: camera của phòng đứng yên, chỉ khác nhau theo tỷ lệ màn hình.
- Trận thật có đúng như mục "Trận đấu" ở trên không: camera, tốc độ hero, thời gian trận.
- Rương ngọc tím hoặc vàng trả thưởng tại chỗ hay qua hộp thoại. App xử lý cả hai.
- Máy chủ của game có từ chối emulator hay không. Trong code của chính game, cả phần native lẫn phần Java, không thấy đoạn nào kiểm tra emulator hay root. Những đoạn như vậy chỉ có trong các SDK đi kèm để quảng cáo, đo lường và báo lỗi (AppLovin, AppsFlyer, Pangle, BidMachine, Unity Ads, Google Ads, Crashlytics).

## Rủi ro về tài khoản

Bảng ngôn ngữ của game có thông báo khóa tài khoản vì vi phạm Điều khoản Dịch vụ, và thông báo buộc nghỉ giải lao. Gặp một trong hai, app dừng phiên và báo cho bạn. App không tìm cách né các cơ chế này.
