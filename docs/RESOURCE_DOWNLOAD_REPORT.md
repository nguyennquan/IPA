# Báo cáo tải tài nguyên

## Kết luận

**APK chỉ là vỏ cộng một phần nhỏ nội dung; phần chơi được phải tải từ server.** Port riêng file APK này,
dù hoàn hảo, vẫn chưa đủ để vào một màn chơi nếu server không phục vụ client iOS.

| Kiểm tra trên APK | Được tham chiếu | Có trong APK | Thiếu |
|---|---:|---:|---:|
| Texture trong `levels/*.texturestreaming` | 1.420 | 116 | **1.304** |
| Thư viện script Clara trong `pced_odrclaralibref.json` | 77 | 4 | **73** |

4 thư viện script có sẵn là `data_driven_code_lib`, `introlib`, `intro43regatta`, `intro44maya`; không có thư viện của bất kỳ
map nào (`amulib`, `beachlib`, `citylib`…). `odr_config.json` khai báo 94 pack, mục `AppBundleAssets` chỉ liệt kê
4: hai font, `0_bundle` và `special_event_2_up44maya_intro`. Các pack bắt buộc như `characters_1_mandatory`,
`map_1_mandatory`, `running_areas_1_mandatory`, `minigames_1_mandatory` không nằm trong đó.

## Cơ chế (phân tích tĩnh, chưa quan sát lúc chạy)

- Module "manhattan" tải pack `dlc_*` theo TOC (bảng nội dung) có version, kèm hash-file để kiểm tra.
- `gamemanhattanconfig.json` đặt `dlc_mode: 1`; file tạm nằm ở `dlc/temp`.
- libcurl trong game có hỗ trợ resume (`CURLE_BAD_DOWNLOAD_RESUME`); việc game có dùng hay không là chưa biết.
- Profile `DLC_low/medium/high` trong `GameOptions.json` chọn mức chất lượng theo thiết bị.

## Test case

| ID | Function | Environment | Expected | Actual | Status | Evidence | Root cause | Fix | Retest |
|---|---|---|---|---|---|---|---|---|---|
| RES-01 | Đủ asset offline để chơi | Phân tích APK | Đủ | Thiếu 1.304/1.420 texture, 73/77 script | FAIL | Bảng trên | Nội dung phân phối qua DLC | Cần server hoặc DLC hợp lệ | Chưa |
| RES-02 | Lấy TOC và manifest | Cloud Linux | Nhận TOC | Host bị proxy chặn | BLOCKED | NET-01 | Network policy | – | Chưa |
| RES-03 | Tải lần đầu, tải bổ sung, giải nén, load | iPhone | Vào được game | Không có bản chạy | BLOCKED | – | Chưa có IPA | – | Chưa |
| RES-04 | Toàn vẹn, cache, resume | iPhone | Đúng | Không có bản chạy | BLOCKED | – | Chưa có IPA | – | Chưa |
| RES-05 | Hết dung lượng, force close, file hỏng, kẹt loading | iPhone | Phục hồi được | Không có bản chạy | BLOCKED | – | Chưa có IPA | – | Chưa |
