# KelasX APK

Wrapper Android sederhana untuk https://kelasx.my.id. Aplikasi membuka
KelasX fullscreen di WebView, jadi isi dan fiturnya selalu sama dengan
website, tidak perlu update APK tiap website berubah.

## Download

Scan QR di file `qr-download-kelasx.png`, atau buka langsung:

https://github.com/Iksantamfan/kelasx-apk/releases/download/latest/kelasx.apk

## Install di HP Android

1. Download `kelasx.apk`.
2. Buka file-nya, izinkan install dari browser kalau diminta.
3. Kalau muncul peringatan Play Protect, pilih **Detail** lalu
   **Tetap install**. Itu normal untuk APK di luar Play Store.
4. Buka aplikasi KelasX, login seperti biasa.

## Build

Push ke branch `main` memicu GitHub Actions
(`.github/workflows/build-apk.yml`) yang build debug APK lalu
menerbitkannya ke GitHub Release tag `latest`, jadi link download
di atas tidak pernah berubah.

Package id: `id.my.kelasx.app`. Min Android 7.0 (API 24).
