# CHECKPOINT - DocTruyenApp (v2.1.0)

**Thời điểm:** 03/12/2026  
**Trạng thái phiên:** Hoàn thành nâng cấp v2.1.0 xử lý triệt để 4 vấn đề người dùng phản hồi.  
**Phiên bản hiện tại:** `v2.1.0` (VersionCode: `21`)  
**Tập tin APK:** `D:\VibeCode\DocTruyenApp\bin\DocTruyen-v2.1.0.apk`

---

## 1. Các Vấn Đề Đã Khắc Phục Trong v2.1.0
1. **Chặn Quảng Cáo Triệt Để (`AdBlocker.kt`, `WebBrowseActivity.kt`, `ExtensionEngine.kt`):**
   - Chặn request mạng từ các domain quảng cáo/tracker/popunder qua `shouldInterceptRequest` + đếm số quảng cáo đã chặn (`🛡`).
   - Chặn redirect scheme lạ (`intent://`, `market://`...) và chặn mở cửa sổ popup (`onCreateWindow = false`, `window.open` disabled).
   - Tiêm CSS/JS ẩn banner, sticky ads, `.quangcao`, `ins.adsbygoogle` và làm sạch HTML khi bóc tách Đọc Sạch.
   - Sửa lỗi `unescapeJsString` bằng `JSONTokener` để giải mã đúng `\u003C` / `\u003E` / `\u0026` và chuẩn hóa URL chương Trước/Sau tương đối.
2. **Quét Thư Mục Download & Quyền Lưu Trữ (`AndroidManifest.xml`, `BookScanner.kt`, `MainActivity.kt`):**
   - Bổ sung `MANAGE_EXTERNAL_STORAGE` và luồng xin quyền All Files Access trên Android 11+ (hoặc `READ_EXTERNAL_STORAGE` trên Android <= 10).
   - Quét cả `Download`, `Documents` và `MediaStore` fallback, hỗ trợ `.epub`, `.txt`, `.pdf`, `.zip`, `.html`, `.htm`, `.fb2`.
   - Sửa `handlePickedFile` dùng `takePersistableUriPermission` và `OpenableColumns.DISPLAY_NAME`.
3. **Đọc Truyện Offline Toàn Diện (`LocalBookParser.kt`, `ReaderActivity.kt`, `MainActivity.kt`):**
   - Xây dựng `LocalBookParser` đọc trực tiếp EPUB (container/OPF/NCX/spine), TXT (tự nhận diện bảng mã & tách chương), PDF (`PdfRenderer`), ZIP, HTML.
   - Gắn sự kiện click mở sách offline/online cho cả item Tủ Sách lẫn Hero Resume Card.
   - Bổ sung Mục lục chương (`📑`), chạm màn hình ẩn/hiện thanh điều khiển (`GestureDetector`), điều chỉnh tốc độ TTS (`1.0x`–`2.0x`), thanh tìm kiếm tủ sách và lưu tiến độ chương chính xác.
4. **Biên Dịch & Ký Số:**
   - Biên dịch thành công `assembleRelease` với Gradle 8.5 + OpenJDK 17, ký bằng `release.keystore` (V1 + V2 Scheme).
