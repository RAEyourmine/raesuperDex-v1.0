raesuperDex v3.0.0-win11 Update Pack
===================================
Cara pasang di Termux:
1. Extract file zip ini langsung ke dalam folder proyek:
   unzip -o ~/storage/downloads/raesuperDex-v3.0.0-win11-update.zip -d ~/storage/downloads/raesuperDex-v2.1.0-stable/raesuperDex-v2.1

2. Naikkan versi di app/build.gradle.kts:
   sed -i 's/versionCode = .*/versionCode = 5/' app/build.gradle.kts
   sed -i 's/versionName = .*/versionName = "3.0.0-win11"/' app/build.gradle.kts

3. Push ke GitHub Actions untuk build APK release.
