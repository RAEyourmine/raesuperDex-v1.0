# raesuperDex v2.1.0-stable (versionCode 4)

Custom Tactical Android DeX Desktop Launcher & Hardware Telemetry Suite, dioptimalkan khusus untuk **Samsung Galaxy Z Fold 5** (One UI 9 / Android 15+) pada setup monitor eksternal.

## Fitur Utama v2.1.0-stable
- **Lifecycle-Hardened Core (`MainActivity.kt`)**: Guard `isDestroyed` & `isFinishing` di seluruh callback asinkron & Shizuku listener untuk mencegah crash saat multitasking berat.
- **Shizuku Privileged Bridge (`ShizukuBridge.kt` & `RaeUserService.kt`)**:
  - Kontrol cepat Shizuku langsung dari status bar header.
  - **Physical Inner Screen-Off**: Mematikan panel layar dalam Fold 5 yang rusak/tidak dipakai sambil menjaga output monitor eksternal DeX tetap menyala penuh.
  - **Display Resolution & DPI Switcher**: Preset cepat (`1080p`, `1440p`, `Ultrawide 3440x1440`, `4K`, dan Reset Default).
  - **System Diagnostics (`IRaeService.getServiceInfo()`)**: Cek UID, PID, status Shizuku binder, dan profil display aktif.
- **Anti-Stuck Virtual Cursor & Mini Gaming HUD (`CursorOverlayService.kt`)**:
  - Kursor virtual floating dengan auto-clamp anti-nyangkut di sudut layar dan reset posisi instan.
  - Mini Gaming HUD ringkas (FPS pacing, suhu SoC/Baterai °C, daya Watt, sisa RAM) yang bisa digeser & dikunci tanpa mengganggu kontrol game.
- **Tactical Matte-Black UI & Power-Efficient Live Canvas (`RaeTheme.kt` & `LiveBgView.kt`)**:
  - Palet matte-black industrial dengan aksen tactical orange (`#FF6B00`) & telemetry emerald (`#00E5A0`).
  - Latar belakang kanvas hemat daya tanpa beban live wallpaper pihak ketiga.
- **Accurate Hardware Telemetry (`TelemetryHelper.kt`)**:
  - Pembacaan sensor thermal zone SoC/baterai, voltase/arus/wattage pengisian daya, frekuensi CPU, dan memori real-time.

## Struktur Proyek
```text
raesuperDex-v2.1/
├── .github/workflows/build.yml
├── app/
│   ├── build.gradle.kts
│   ├── proguard-rules.pro
│   └── src/main/
│       ├── AndroidManifest.xml
│       ├── aidl/id/rae/superdex/IRaeService.aidl
│       ├── java/id/rae/superdex/
│       │   ├── MainActivity.kt
│       │   ├── service/CursorOverlayService.kt
│       │   ├── shizuku/RaeUserService.kt
│       │   ├── shizuku/ShizukuBridge.kt
│       │   ├── ui/components/LiveBgView.kt
│       │   ├── ui/theme/RaeTheme.kt
│       │   └── util/TelemetryHelper.kt
│       └── res/...
├── build.gradle.kts
├── gradle.properties
├── settings.gradle.kts
└── gradle/wrapper/gradle-wrapper.properties
```

## Cara Build Otomatis di GitHub Actions
1. Ekstrak `raesuperDex-v2.1.0-stable.zip`, lalu upload seluruh isi folder `raesuperDex-v2.1/` ke root repository GitHub Anda.
2. *(Opsional)* Tambahkan GitHub Secrets jika ingin memakai keystore permanen:
   - `KEYSTORE_BASE64`
   - `KEYSTORE_PASSWORD`
   - `KEY_ALIAS`
   - `KEY_PASSWORD`
   *(Jika tidak diisi, workflow otomatis membuat keystore sementara dengan alias `raesuperdex` dan password `raesuperdex123`.)*
3. Jalankan workflow **Build & Release raesuperDex APK** via tab **Actions** (`workflow_dispatch`) atau push tag `v2.1.0-stable`.
