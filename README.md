# raesuperDex v1.0

Launcher Android super ringan untuk gaming mode layar eksternal (HDMI / USB-C mirroring) di Samsung Galaxy Z Fold 5 (One UI 9 / Android 17). Dibangun dengan Kotlin + Android Views murni tanpa Compose agar beban RAM/GPU minimal saat bermain.

## Fitur Utama
- **Fokus Gaming & Performa:** Tanpa bloat, animasi & video wallpaper otomatis berhenti total (`pauseRender()`) saat game dibuka sehingga beban GPU 0% ketika bermain.
- **Gamepad & Keyboard Full Support:** Navigasi grid penuh D-pad/panah + shortcut tombol.
- **Kursor Virtual Dalam Game:** `CursorOverlayService` (AccessibilityService) dengan toggle **`Select + Start`** (gamepad) atau **`F8`** (keyboard) untuk klik menu login/tutorial Monster Hunter Outlanders.
- **Mode 16:9 & Screen-Off Fisik (via Shizuku):** Paksa resolusi `1080x1920` (landscape 1920×1080, DPI 240) dengan auto-reset saat kabel HDMI dicabut, serta matikan panel layar fisik HP (`INTERNAL`) agar tetap adem.
- **4 Mode Live Wallpaper:** `TACTICAL` (bawaan), `VIDEO` (MP4/WebM looping hardware decode), `SYSTEM` (Wallpaper Engine/KLWP), dan `OFF`.
- **Telemetri Mini:** Suhu baterai, persentase, dan status pengisian (`CHG` / `BAT`).

## Cara Upload ke GitHub lewat Browser
1. Ekstrak file `raesuperDex-v1.0.zip` terlebih dahulu.
2. Buat repositori baru kosong di GitHub (branch utama: `main`).
3. Upload **isi di dalam folder `raesuperDex/`** (bukan file `.zip`-nya, dan bukan folder pembungkusnya) ke root repositori melalui **Add file → Upload files**.
4. **Penting soal file tersembunyi (`.github/workflows/build.yml`):**
   - Browser HP kadang menyembunyikan atau melewatkan folder berawalan titik (`.github`).
   - Setelah upload, pastikan file `.github/workflows/build.yml` terlihat di repositori.
   - Jika belum ada, klik **Add file → Create new file**, ketik nama `.github/workflows/build.yml`, lalu tempel isi file `build.yml` dari hasil ekstrak dan klik **Commit changes**.
5. Buka tab **Actions** di GitHub → tunggu build selesai → unduh artifact **`raesuperDex-debug-apk`** → ekstrak & instal `app-debug.apk`.

## Setup Pertama di Galaxy Z Fold 5
1. Jalankan **Shizuku** (Wireless ADB) dan ubah pengaturan baterai Shizuku & `raesuperDex` menjadi **Unrestricted**.
2. Buka `raesuperDex`, pilih badge **IZINKAN SHIZUKU**, lalu izinkan.
3. (Opsional untuk kursor dalam game) Aktifkan **`raesuperDex`** di **Pengaturan → Aksesibilitas → Aplikasi Terinstal**.
4. Gunakan gamepad mode **X-Input (Xbox)** atau **DS4/DualSense** (hindari mode Nintendo Switch Pro di One UI 9).

## Shortcut Kontrol
| Aksi | Gamepad | Keyboard |
|---|---|---|
| Navigasi grid | D-pad | Panah |
| Buka game/app | `A` | `Enter` |
| Mode 16:9 / Reset | `X` | `X` |
| Screen Off / On fisik | `LB` (`L1`) | `B` |
| Ganti mode Wallpaper | `Y` | `Y` |
| Toggle Kursor (di dashboard) | `RB` (`R1`) | `C` |
| Toggle Kursor (di dalam game) | `Select + Start` | `F8` |
| Klik kursor / Keluar kursor | `A` / `B` | `Enter` / `Esc` |
| Refresh daftar aplikasi | `Select` | `R` |
| Pengaturan Android | `Start` | `M` |

## Perintah Darurat (jika resolusi nyangkut)
```bash
adb shell wm size reset && adb shell wm density reset
```
