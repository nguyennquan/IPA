# Việc tiếp theo (theo thứ tự)

1. [ ] Liên hệ tác giả mod: có cho phép client iOS và cung cấp DLC/giao thức không? **Nếu không, dừng tại đây.**
2. [ ] Cho phép `mrur.duckdns.org` trong network policy nếu được tác giả đồng ý, chạy lại NET-01.
3. [ ] Trên Mac: ký `DespicableMe.dylib`, `dlopen` từ app trống trên iPhone. Kiểm chứng rủi ro số 6 trước khi viết shim.
4. [ ] Xử lý 12 lệnh `x18` và 77 chỗ canary còn lại.
5. [ ] Viết shim libc (variadic, pthread, stat, errno, socket, epoll), test từng hàm trên thiết bị.
6. [ ] `dl_iterate_phdr` và C++ exception; chạy được 639 hàm `init_array`.
7. [ ] Shim EGL → EAGL, OpenSL → AudioUnit, AAsset → bundle; ETC1 → ETC2.
8. [ ] JNI giả; mục tiêu đầu tiên là `JNI_OnLoad`, `NativeInit`, `NativeSurfaceChanged` và khung hình đầu.
9. [ ] Đóng gói IPA, chạy Phase 5–7.
