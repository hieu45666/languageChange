# App Language Changer (Android 13+)

Ứng dụng Android gọn nhẹ sử dụng **API Android 13+ (API 33+)** để đổi ngôn ngữ ứng dụng, không dùng thư viện bên thứ ba.

- **Package**: `com.hieudm.languagechange`
- **Min SDK**: 33 (Android 13) · **Target SDK**: 35 (Android 15)

## Tính năng
1. **Đổi ngôn ngữ trực tiếp cho ứng dụng (`LocaleManager`)**: Hỗ trợ Hệ thống, Tiếng Việt, English, 日本語, 한국어, 中文 (简体), Français.
2. **Đổi ngôn ngữ cho ứng dụng khác (`Settings.ACTION_APP_LOCALE_SETTINGS`)**: Liệt kê các ứng dụng có launcher trên thiết bị, tìm kiếm nhanh và mở thẳng trang cài đặt ngôn ngữ riêng của Android 13+.

## Cấu trúc thư mục
- `app/src/main/` — Mã nguồn Java (`MainActivity.java`), `AndroidManifest.xml` và tài nguyên đa ngôn ngữ (`res/`).
- `build.ps1` — Script build `.apk` và `.aab` trực tiếp bằng `aapt2`, `javac`, `d8`, `zipalign`, `apksigner` và `bundletool`.
- `play_store_icon_512.png` — Icon 512×512 PNG cho Google Play Console.
- `feature_graphic_1024x500.png` — Ảnh Feature Graphic 1024×500 PNG cho Google Play Console.
- `privacy_policy.html` — Trang Chính sách Quyền riêng tư (có thể bật GitHub Pages để lấy link HTTPS).

## Cách build
Yêu cầu JDK 17+ và Android SDK (API 35 + build-tools 35.0.0). Để xuất file `.aab`, đặt `bundletool-all.jar` vào thư mục `tools/`.

**Build Debug (APK + AAB):**
```powershell
powershell -ExecutionPolicy Bypass -File .\build.ps1
```

**Build Release (APK + AAB để upload CH Play / GitHub Releases):**
```powershell
powershell -ExecutionPolicy Bypass -File .\build.ps1 -Release -StorePass "MAT_KHAU" -KeyAlias "release"
```
*(Đặt file `release.keystore` ở thư mục gốc project)*
