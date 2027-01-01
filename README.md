# raesuperDex v1.1.0

Launcher Android super ringan untuk gaming mode monitor eksternal (HDMI / USB-C) pada Samsung Galaxy Z Fold 5 (One UI 9 / Android 17). Dibangun dengan Kotlin + Android Views murni tanpa Compose.

## Pembaruan Utama v1.1.0
- **Perbaikan `RaeUserService.kt`:** Parser multi-pola `type INTERNAL` agar aman dari mematikan monitor HDMI, batas buffer output 256 KB, cek exit code, plus fitur **Diagnostik Display** (`getDisplayReport()`).
- **Perbaikan `ShizukuBridge.kt`:** Simpan & pulihkan kecerahan + auto-brightness asli saat keluar dari fallback *dim*, proteksi `DeadObjectException` + retry bind otomatis, dan state tersimpan di `RaePrefs` (`SharedPreferences`).
- **Kontrol Gamepad & Keyboard Penuh:** Navigasi **Left Analog Stick**, scroll **Right Analog Stick**, **Filter tab (`GAMES` / `FAV` / `ALL`)**, **Pencarian (`F1` / `Select`)**, **Favorit & tanda GAME manual** (`Tahan A/Enter` atau `L3`), serta **Notifikasi Darurat (`SCREEN ON` & `RESET RES`)**.
- **Preset Resolusi:** `1080p 16:9` (DPI 240), `1440p 16:9` (DPI 320), `720p FPS` (DPI 180), dan `RESET`, dengan opsi auto-apply & auto-reset saat HDMI dicabut.
- **Kursor Virtual Anti-Nyangkut (`Select+Start` / `F8`):** Chord 600ms, akselerasi kursor + kecepatan `FINE`/`MED`/`FAST` (`X`/`Shift`), scroll `LB`/`RB` (`PgUp`/`PgDn`), Back (`Y`), ikon panah presisi.
- **Mini Gaming HUD (`L3+R3` / `F9`):** Overlay ringan 0% beban saat mati (`Suhu °C • % • Watt BYP/CHG/BAT • Hz • Free RAM`).
- **Live Wallpaper Hemat GPU:** `TACTICAL` 30fps *delta-time* (tanpa alokasi di `onDraw`) + auto-fallback sinkron untuk `VIDEO` MP4.

## Shortcut Kontrol

### Di Dashboard
| Aksi | Gamepad | Keyboard |
|---|---|---|
| Navigasi grid | D-pad / Analog Kiri | Panah |
| Scroll grid | Analog Kanan | — |
| Buka game/app | `A` | `Enter` |
| Menu app (Fav / Game / Info) | Tahan `A` / `L3` | Tahan `Enter` / `Menu` |
| Ganti Resolusi (`1080p`/`1440p`/`720p`/Reset) | `X` | `F2` |
| Screen Off / On fisik | `LB` (`L1`) | `F3` |
| Ganti mode Wallpaper | `Y` | `F4` |
| Refresh daftar aplikasi | (di Menu) | `F5` |
| Ganti Filter (`GAMES`/`FAV`/`ALL`) | — | `F7` |
| Toggle Kursor Virtual | `RB` (`R1`) | `F8` |
| Toggle Mini Gaming HUD | `L3 + R3` | `F9` |
| Cari aplikasi | `Select` | `F1` / `/` |
| Pengaturan & Diagnostik | `Start` | `F10` |

### Saat Kursor Virtual Aktif (Di Dalam Game)
| Aksi | Gamepad | Keyboard |
|---|---|---|
| Toggle ON / OFF | `Select + Start` | `F8` |
| Gerak kursor (dengan akselerasi) | D-pad | Panah |
| Klik kiri (tap) | `A` | `Enter` |
| Scroll atas / bawah | `LB` / `RB` | `PgUp` / `PgDn` |
| Ganti kecepatan (`FINE`/`MED`/`FAST`) | `X` | `Shift` |
| Back Android | `Y` | — |
| Tutup kursor | `B` | `Esc` |

## Perintah Darurat (jika resolusi nyangkut)
```bash
adb shell wm size reset && adb shell wm density reset
```
