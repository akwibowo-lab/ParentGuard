# ParentGuard

<p align="center"><img src="docs/images/parentguard-featured.png" alt="ParentGuard: kontrol orang tua untuk Android, di server sendiri" width="100%"></p>

[English](README.md)

ParentGuard adalah sistem kontrol orang tua untuk Android yang Anda pasang di server sendiri. Aplikasi di HP anak berjalan sebagai **Device Owner** (Android Enterprise), sehingga anak tidak bisa menghapus atau mematikannya dari Pengaturan. Orang tua mengelola HP lewat dashboard web atau aplikasi Android terpisah.

Aplikasi ini tetap terlihat di HP anak. Ikonnya selalu ada di launcher, dan ada layar status yang memberi tahu bahwa perangkat dikelola orang tua. Pelacakan lokasi selalu menampilkan notifikasi. ParentGuard tidak membaca pesan, tidak merekam ketikan, dan tidak merekam layar, kamera, atau mikrofon.

## Tampilan

<p align="center"><img src="docs/images/parentguard-screens.png" alt="Tampilan ParentGuard: beranda orang tua, batas waktu aplikasi, School Time, zona aman, status HP anak, dan PIN orang tua" width="100%"></p>

## Komponen

| Folder | Isi | Teknologi |
|---|---|---|
| `android/` | Aplikasi anak (`id.parentguard`), berjalan sebagai Device Owner | Kotlin, WorkManager, FCM, CameraX + ML Kit (QR) |
| `android-parent/` | Aplikasi orang tua (`id.parentguard.admin`) | Kotlin, Jetpack Compose, MapLibre |
| `backend/` | Server API dan dashboard web | Laravel 13, Filament 5, Sanctum, FCM HTTP v1 |

Backend dipasang sendiri. Kedua aplikasi terhubung ke backend lewat HTTPS. Tidak ada server ParentGuard pusat.

## Fitur

**Di HP anak**
- Memblokir uninstall, force stop, hapus data aplikasi, safe mode, tambah pengguna, factory reset dari Pengaturan, ubah tanggal dan jam, serta USB debugging.
- Batas waktu layar harian per aplikasi, dengan batas akhir pekan terpisah dan bonus waktu sekali ketuk (+15, +30, +60 menit) yang kembali normal tengah malam.
- School Time dan jadwal istirahat (downtime): HP hanya bisa dipakai untuk telepon dan aplikasi belajar yang diizinkan.
- Filter DNS keluarga (Private DNS lewat TLS) dan daftar blokir atau daftar izin per domain yang ditegakkan lewat konfigurasi terkelola Chrome.
- Lokasi berkala dan sesuai permintaan dengan notifikasi yang terlihat, serta zona aman (geofence) yang memberi peringatan saat anak berada di luar semua zona aman.
- Chat teks dengan orang tua, bisa dibuka dari layar kunci dan layar School Time. Anak bisa meminta tambahan waktu dari chat.
- Panel orang tua dilindungi PIN 7 digit. PIN umpan 6 digit membuka panel yang tampak sama, tetapi tidak mengubah apa pun dan mengirim peringatan ke orang tua.
- Pembaruan aplikasi (OTA) dari server Anda sendiri, diperiksa dengan SHA-256 dan sertifikat penanda tangan.

**Untuk orang tua**
- Dashboard web (bisa dipasang sebagai PWA) dan aplikasi Android.
- Login dengan kata sandi dan PIN web, ditambah autentikasi dua langkah TOTP (opsional).
- Kebijakan aplikasi, jadwal, peta dan zona aman, peringatan, persetujuan permintaan waktu, dan laporan kesehatan izin dari tiap HP.
- Co-parent: bagikan perangkat ke akun orang tua lain. Log audit mencatat siapa yang mengubah apa.
- Ringkasan mingguan lewat email dan peringatan email untuk kejadian penting (opsional).

## Mulai cepat

Panduan lengkap ada di [docs/setup.id.md](docs/setup.id.md). Ringkasnya:

```bash
cd backend
composer install
cp .env.example .env
php artisan key:generate
php artisan migrate
php artisan make:filament-user
php artisan serve
```

Lalu buka `http://localhost:8000/admin`.

Aplikasi Android butuh JDK 17, Android SDK (compile SDK 35, min SDK 26), dan proyek Firebase. Letakkan `google-services.json` Anda di `android/app/` dan `android-parent/app/` (keduanya diabaikan git).

```bash
cd android && ./gradlew testDebugUnitTest lintDebug assembleDebug
cd ../android-parent && ./gradlew testDebugUnitTest lintDebug assembleDebug
```

Device Owner hanya bisa dipasang di HP yang belum punya akun apa pun, biasanya HP baru atau yang baru di-factory reset:

```bash
adb install -r android/app/build/outputs/apk/debug/app-debug.apk
adb shell dpm set-device-owner id.parentguard/.AdminReceiver
```

## Dokumentasi

- [docs/setup.id.md](docs/setup.id.md): deploy backend, Firebase, build aplikasi, provisioning HP, pembaruan OTA
- [docs/architecture.id.md](docs/architecture.id.md): cara komponen saling terhubung, model sinkronisasi, ringkasan API
- [SECURITY.id.md](SECURITY.id.md): model ancaman, batasan yang diketahui, dan cara melaporkan celah keamanan
- [CONTRIBUTING.md](CONTRIBUTING.md)

## Batasan

- Device Owner berjalan di Android 8.0 (API 26) ke atas. Beberapa fitur butuh versi lebih baru: kebijakan FRP butuh Android 11, Private DNS butuh Android 10.
- Siapa pun yang bisa masuk ke recovery mode secara fisik bisa menghapus isi HP. FRP membuat HP meminta akun Google orang tua setelahnya, tetapi tidak mencegah penghapusan. Lihat [SECURITY.id.md](SECURITY.id.md).
- Filter situs hanya berlaku di Chrome. Browser lain harus diblokir sebagai aplikasi, dan browser di dalam aplikasi lain (WebView) tidak tersaring.

## Lisensi

[MIT](LICENSE)
