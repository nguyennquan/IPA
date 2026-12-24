# Cài và test Auto Play trên điện thoại

**Đọc trước khi cài**

- Chỉ chạy trên **Android 7 trở lên**, đã cài sẵn Minion Rush ReForged V4.5 và vào chơi được. **Không chạy trên iPhone.**
- Đây là **bản test đầu tiên**. App đã chạy thử trên Android 9 và 13 (máy ảo) với một đường chạy tự vẽ, **chưa từng chạy với game thật**. Có thể phải chỉnh vài lần mới né tốt.
- App chỉ vuốt trái, phải, lên, xuống trên **đường chạy bộ 3 làn, màn hình dọc**. Nó không bấm menu, không mua hàng, không hồi sinh, không tự bắt đầu lượt mới. Boss, đoạn bay, lái xe và minigame không được hỗ trợ: hãy tắt Auto và tự chơi.
- Nên test ở chế độ chơi đơn. Dùng bot ở phần đua hoặc bảng xếp hạng là không công bằng với người khác và có thể bị khóa tài khoản.

## App cần quyền gì

| Quyền | Dùng để làm gì | Phạm vi dữ liệu |
|---|---|---|
| Hỗ trợ tiếp cận | Gửi thao tác vuốt, biết ứng dụng nào đang mở | Không đọc nội dung cửa sổ, không gõ phím |
| Ghi màn hình | Nhìn đường chạy | Khi bật, Android cho app thấy **toàn bộ màn hình**. App bỏ qua mọi hình khi game không ở phía trước. Hình của game chỉ nằm trong RAM: 40 giây cuối và vài chục hình để căn đường |

App không có quyền Internet nên không tự gửi gì ra ngoài. Nó không sửa game và không đọc bộ nhớ của game.
Chơi xong hãy bấm **Dừng nhìn**.

**Gỡ bỏ:** Cài đặt → Ứng dụng → Auto Play → Gỡ cài đặt. Hai quyền trên mất theo app, game không bị ảnh hưởng.

## 1. Cài APK

1. Trên điện thoại, tải [AutoPlay.apk](https://github.com/nguyennquan/IPA/raw/claude/confident-darwin-j5ni1t/autoplay-android/dist/AutoPlay.apk) bằng trình duyệt, hoặc chép file từ máy tính vào thư mục Download.
2. Mở file bằng app Tệp (Files). Nếu máy hỏi, cho phép app đó **cài ứng dụng không rõ nguồn gốc**, rồi bấm **Cài đặt**. Cài xong nên tắt lại quyền này.

Nếu **Play Protect chặn cài**: đừng tắt Play Protect. Google có cơ chế [chặn app ngoài cửa hàng xin quyền Hỗ trợ tiếp cận](https://developers.google.com/android/play-protect/warning-dev-guidance) nên chuyện này có thể xảy ra. Hãy báo lại trong cuộc trò chuyện, hoặc cài bằng USB theo mục cuối trang.

## 2. Bật quyền vuốt

1. Mở Auto Play → **Mở cài đặt Hỗ trợ tiếp cận** → **Ứng dụng đã tải xuống** → **Auto Play** → bật → **Cho phép**.
2. Trên Android 13 trở lên, lần đầu máy sẽ báo **“Chế độ cài đặt bị hạn chế”**. Làm đúng thứ tự:
   1. Bấm **OK** ở thông báo đó (phải chạm vào mục bị mờ một lần thì bước sau mới hiện).
   2. Vào **Cài đặt → Ứng dụng → Auto Play** (hoặc “Xem tất cả ứng dụng”).
   3. Bấm **⋮** góc trên bên phải → **Cho phép các chế độ cài đặt bị hạn chế**.
   4. Quay lại bật dịch vụ như ở mục 1.

Trên máy Android 13 đã thử, **⋮** chỉ hiện khi vào từ Cài đặt → Ứng dụng, không hiện khi mở trang thông tin bằng đường tắt. Máy của hãng khác có thể đặt tên menu khác.

## 3. Bật nhìn màn hình

Bấm **Bắt đầu nhìn** → đồng ý. Android bắt xác nhận lại mỗi lần bật, và tự dừng khi khóa màn hình (tùy phiên bản).

## 4. Căn đường chạy (làm một lần)

1. Mở game, **chơi tay khoảng 15 giây**, cố ở làn giữa.
2. **Nhấn giữ** nút tròn nổi để quay lại Auto Play → **Căn đường**.
3. Kéo thanh trượt để chọn hình nhân vật **đang chạm đất, ở làn giữa** (không chọn hình đang nhảy).
4. Căn ba thứ bằng cách kéo ngón tay trên hình:
   - **Chân**: vạch đỏ nằm ngang đế giày.
   - **Độ rộng**: hai vạch xanh trùng hai mép làn giữa, ở ngang chân.
   - **Điểm tụ**: hai vạch xanh vẫn chạy dọc theo mép làn ở phía xa.
5. Bấm **Lưu**.

Bước này quyết định app né đúng hay sai, nên làm kỹ. Trước khi bấm Lưu, nhìn lại cả ba vạch: chạm nhầm lên hình cũng làm vạch xê dịch.

![Căn sai và căn đúng](can-duong.jpg)

## 5. Cho chạy

Vào game, bắt đầu một lượt, chạm nút **▶ Auto**.

| Nút hiện | Nghĩa |
|---|---|
| ▶ Auto | Đang tắt, chạm để bật |
| ■ trái / giữa / phải | Đang chơi hộ, nhân vật ở làn đó. Chạm để tắt |
| ■ chờ chạy | Chưa thấy đường chuyển động, app không vuốt |
| ■ ngoài game | Game không ở phía trước, app không vuốt |
| Auto: chưa căn đường | Quay lại bước 4 |

Kéo nút để dời chỗ, nhấn giữ để mở app.

## 6. Chỉnh

- Nhảy **trễ**, đụng vật: tăng “Nhảy trước vật cản” thêm 0,03 giây. Nhảy **sớm**, rơi trúng vật: giảm.
- Trượt trễ hoặc sớm: làm tương tự với “Trượt trước vật cản”.
- Chuyển làn sai liên tục: căn lại đường.

## 7. Gửi lại để sửa

Ngay sau một lần đụng hoặc né sai:

1. Nhấn giữ nút nổi → **Lưu 40 giây cuối** → chọn thư mục Tải xuống.
2. Mở tệp zip xem trước. Trong đó là hình thu nhỏ của game và nhật ký quyết định. Nếu hình có tên tài khoản mà bạn không muốn gửi thì đừng gửi.
3. Gửi zip vào cuộc trò chuyện này, kèm: hãng và đời máy, phiên bản Android, tên chế độ hoặc khu vực đang chơi.

Nếu kẹt trước bước 5, chỉ cần cho biết đang ở bước mấy, kèm ảnh chụp màn hình báo lỗi.

## Cài bằng USB (chỉ khi không cài được từ app Tệp)

Cần PC Windows có Android SDK Platform-Tools và cáp USB. Phải bật **Gỡ lỗi USB** trên điện thoại; việc này cho PC điều khiển điện thoại, nên **tắt lại ngay khi cài xong**.
Không có gì bảo đảm Play Protect sẽ bỏ qua cách này.

Máy chạy: PC, PowerShell, quyền user thường, đứng trong thư mục chứa APK.

Xem điện thoại đã được nhận chưa. Kết quả cần thấy: một dòng kết thúc bằng `device`.

```powershell
adb devices
```

Cài app. Kết quả cần thấy: `Success`.

```powershell
adb install AutoPlay.apk
```
