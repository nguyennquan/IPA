# Báo cáo network

**Không kết luận gì về tình trạng server**: proxy của môi trường cloud chặn cả ba host được thử (HTTP 403 từ proxy).

## Endpoint tìm thấy (phân tích tĩnh)

| Host / path | Nguồn | Mục đích |
|---|---|---|
| `https://mrur.duckdns.org:443/config/1677:53646:5.7.0h:android:googleplay/datacenters` | DEX | Cấu hình khởi động, thay server Gameloft |
| `mrur.duckdns.org/reforged/v4gate` | `ReforgedBeta` | Kiểm tra quyền beta tester |
| `mrur.duckdns.org/reforged/claim`, `/crash`, `/ad_watched` | `Reforged*` | Chuyển save, crash, thưởng quảng cáo |
| `graph.mrur.duckdns.org` | DEX | Thay Facebook Graph |
| `/locate/asset`, `/locate/auth`, `/users/me/…` | Native | Dịch vụ online kiểu Gameloft (Iris, Osiris, Gaia) |
| `201205igp.gameloft.com`, `interstatic01.gameloft.com` | Native, DEX | Quảng bá chéo của Gameloft |
| SDK quảng cáo, Google, Facebook, Crashlytics | DEX | Bên thứ ba |

`mrur.duckdns.org` là server riêng của tác giả mod, không phải của Gameloft.

## App Transport Security

Endpoint của mod dùng HTTPS. Lưu lượng của game đi qua libcurl + OpenSSL tĩnh nên **không chịu ATS**; ATS chỉ
áp dụng cho phần viết lại bằng `NSURLSession`. OpenSSL là 1.0.2m-dev, không có TLS 1.3: server phải chấp nhận TLS 1.2.

## Ràng buộc với bản iOS

Client gửi ID bản APK và hash chứng chỉ ký về server, và server có beta gate. Bản iOS không có APK
signature; muốn được nhận như bản Android thì phải giả mạo định danh. Việc đó vượt cơ chế xác thực nên **không thực hiện**.
Cách đúng: xin tác giả mod hỗ trợ client iOS.

## Test case

| ID | Function | Environment | Expected | Actual | Status | Evidence | Root cause | Fix | Retest |
|---|---|---|---|---|---|---|---|---|---|
| NET-01 | HTTPS tới `mrur.duckdns.org` | Cloud Linux, curl | Bắt tay TLS | CONNECT 403 | BLOCKED | `connect_rejected` từ proxy | Network policy của môi trường | Cần cho phép host | Chưa |
| NET-02 | HTTPS tới `201205igp.gameloft.com` | như trên | như trên | CONNECT 403 | BLOCKED | như trên | như trên | như trên | Chưa |
| NET-03 | HTTPS tới `interstatic01.gameloft.com` | như trên | như trên | CONNECT 403 | BLOCKED | như trên | như trên | như trên | Chưa |
| NET-04 | Khởi tạo, đăng nhập, đồng bộ từ game | iPhone | Hoạt động | Không có bản chạy | BLOCKED | – | Chưa có IPA | – | Chưa |
| NET-05 | Mất mạng, mạng yếu, timeout, kết nối lại, server chết | iPhone | Không treo, không crash | Không có bản chạy | BLOCKED | – | Chưa có IPA | – | Chưa |
| NET-06 | Wi-Fi và mạng di động | iPhone | Hoạt động | Không có thiết bị | BLOCKED | – | Không có thiết bị | – | Chưa |
