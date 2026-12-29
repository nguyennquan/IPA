# Căn chỉnh và đo độ chính xác

App tự tìm nút và con số bằng hình ảnh lấy từ bản game bạn đang cài. Bạn chỉ cần căn chỉnh khi app nhận sai, hoặc khi muốn app đọc thêm những thứ nó không tự tìm được:

| Thứ cần khoanh vùng | Không khoanh thì sao |
|---|---|
| Thanh máu hero | App không biết hero yếu, nên phép hồi máu chỉ dùng như phép thường |
| Đồng hồ trận | Game treo giữa trận thì app chỉ biết sau khi hết thời gian tối đa của một trận. Khoanh rồi thì app nhận ra sau 20 giây |
| Vị trí hero | App lấy chính giữa màn hình, nơi camera của game luôn giữ hero. Chỉ cần khoanh nếu bạn thấy hero đứng lệch |
| Rương trong Phòng Vận may | App không tìm ra rương. Sau 10 giây app tạm dừng và nhắc bạn khoanh, chứ không chạm mò |

## Chụp ảnh màn hình game

1. Mục **Căn chỉnh**, bấm **Mở game để chụp** và cho phép ghi màn hình.
2. Tới màn hình cần căn chỉnh.
3. Bấm **Chụp ảnh** trên cửa sổ nổi. Cửa sổ tự biến mất khỏi ảnh. Chụp bao nhiêu ảnh cũng được.
4. Bấm **Đóng**, quay lại app. Ảnh nằm trong mục **Ảnh chụp**.

Có ảnh sẵn thì bấm **Chọn ảnh từ máy**. Ảnh phải là ảnh chụp toàn màn hình, đúng độ phân giải của máy.

## Khoanh vùng

1. Mở một ảnh, chọn thứ cần khoanh ở **Vùng cần căn chỉnh**.
2. Kéo một ngón trên ảnh để vẽ khung vàng. Hai ngón để phóng to. Cần chính xác hơn thì sửa số ở bốn ô Trái, Trên, Phải, Dưới.
3. Với con số, bấm **Thử đọc số trong vùng**. App cho biết từng bộ đọc thấy gì.
4. Bấm **Lưu vùng**. Khung chuyển sang tím.

Mẹo khoanh vùng số: lấy đủ chiều cao chữ số, chừa một chút lề hai bên, đừng để biểu tượng bên cạnh lọt vào.

Với hero và thanh máu, khoanh lúc màn hình đang ở trong trận. Với rương, khoanh từng rương; vùng Rương nhận nhiều khung. Theo code của game, rương và camera trong phòng đứng yên, nên khoanh một lần là dùng được cho các lần sau.

## Cắt ảnh mẫu

Dùng khi app không nhận ra một nút.

1. Khoanh sát nút đó, bấm **Cắt làm ảnh mẫu**, đặt tên.
2. App tìm nút bằng ảnh bạn cắt, ở mọi độ phân giải cùng tỷ lệ màn hình.
3. Muốn thay, khoanh vùng khác rồi bấm **Thay bằng vùng đang khoanh**.

Chọn phần không đổi của nút: viền, biểu tượng. Tránh phần có chữ số hoặc hiệu ứng nhấp nháy.

## Thử nhận diện

**Thử nhận diện cả ảnh** chạy đúng bộ nhận diện dùng khi farm, vẽ khung lên từng nút tìm được, và báo loại màn hình, độ tin cậy, các con số, thời gian xử lý.

## Đo độ chính xác

Con số độ chính xác chỉ có nghĩa khi đo trên màn hình thật của máy bạn.

1. Với từng ảnh, chọn **Màn hình** đúng và gõ con số đúng, bấm **Lưu đáp án**.
2. Bấm **Đo trên ... ảnh có đáp án**.
3. App báo riêng ba con số: **đúng**, **sai**, **không nhận ra**.

"Sai" mới là điều đáng lo, vì app có thể hành động theo. "Không nhận ra" chỉ làm app nhìn lại hoặc dừng. Nếu có dù chỉ một lần sai ở chỉ số đối thủ, hãy tăng **Độ tin cậy tối thiểu** và **Số khung hình phải khớp nhau** trong Cài đặt, rồi đo lại.

Nên có ít nhất 5 ảnh cho mỗi màn hình: lâu đài, đối thủ, trong trận, thắng, thua, rương.

## Bộ căn chỉnh

- Mỗi bộ gắn với một cỡ màn hình. Vùng lưu theo tỷ lệ nên dùng lại được ở độ phân giải khác có cùng tỷ lệ khung hình.
- **Xuất ra file** và **Nhập từ file** dùng một file `.zip` gồm cấu hình và ảnh mẫu. Ảnh chụp màn hình không nằm trong đó.
- Chọn **Không dùng, app tự nhận ra** để bỏ mọi căn chỉnh mà không phải xóa.

## Lưu ý riêng tư

Ảnh chụp có thể chứa tên tài khoản game. Ảnh nằm trong thư mục riêng của app và mất khi gỡ app. Ảnh mẫu xuất ra file là hình ảnh của game, nên chỉ dùng cho cá nhân.
