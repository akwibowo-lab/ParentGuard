# Instalasi

[English](setup.md)

Panduan ini mencakup instalasi lengkap: backend, Firebase, kedua aplikasi Android, provisioning HP anak, dan pembaruan OTA.

## 1. Backend

Kebutuhan: PHP 8.3 dengan `pdo_sqlite` atau `pdo_mysql`, `mbstring`, `bcmath`, `curl`, dan Composer 2. Untuk HP sungguhan dibutuhkan domain publik dengan HTTPS.

```bash
cd backend
composer install --no-dev --optimize-autoloader
cp .env.example .env
php artisan key:generate
php artisan migrate --force
php artisan make:filament-user
```

Dashboard ada di `https://<domain-anda>/admin`. API ada di `https://<domain-anda>/api`.

Pengaturan `.env` yang kemungkinan perlu diubah:

| Variabel | Fungsi |
|---|---|
| `APP_URL` | URL publik backend |
| `DB_CONNECTION` dan `DB_*` | SQLite cukup untuk satu keluarga; MySQL untuk skala lebih besar |
| `MAIL_*` | Dibutuhkan untuk reset kata sandi, peringatan, dan ringkasan mingguan |
| `MAIL_REPLY_TO_ADDRESS` | Alamat Reply-To opsional untuk semua email keluar |
| `FCM_PROJECT_ID`, `FCM_SERVICE_ACCOUNT_PATH` | Pesan push ke HP (lihat bagian 2) |
| `ALERT_EMAIL_ENABLED` | Kirim email ke orang tua saat ada peringatan penting |
| `PARENTGUARD_DEPLOY_TOKEN` | Mengizinkan CI mengunggah APK baru (bagian 6). Kosongkan untuk menonaktifkan |
| `APP_SOURCE_URL` | Link "Open source" di footer dashboard |

**Scheduler.** Tambahkan satu entri cron. Scheduler mengirim ringkasan mingguan dan menghapus riwayat lokasi serta pesan chat yang lebih tua dari 30 hari.

```
* * * * * php /path/ke/backend/artisan schedule:run >> /dev/null 2>&1
```

**Queue.** `.env.example` memakai `QUEUE_CONNECTION=sync`, jadi tidak perlu worker antrean. Cocok untuk shared hosting.

**Shared hosting (Apache atau LiteSpeed).** Arahkan domain ke `backend/public`. Jika tidak bisa, file `backend/.htaccess` meneruskan permintaan ke `public/`. Kedua file `.htaccess` meneruskan header `Authorization` ke PHP, karena sebagian hosting membuangnya secara bawaan.

**Memperbarui.** Setelah mengunggah kode baru:

```bash
composer install --no-dev --optimize-autoloader --no-interaction
php artisan migrate --force
php artisan optimize:clear
```

## 2. Firebase (pesan push)

ParentGuard memakai Firebase Cloud Messaging untuk membangunkan HP saat orang tua mengubah sesuatu. Tanpa FCM, HP baru mengambil perubahan saat melapor ke server, yaitu sekitar sekali per jam atau saat panel orang tua di HP dibuka.

1. Buat proyek Firebase.
2. Tambahkan dua aplikasi Android: `id.parentguard` dan `id.parentguard.admin`. Unduh masing-masing `google-services.json` ke `android/app/` dan `android-parent/app/`.
3. Di Project settings, Service accounts, buat private key. Simpan di server sebagai `backend/storage/app/firebase-service-account.json` (atau atur `FCM_SERVICE_ACCOUNT_PATH`).
4. Isi `FCM_PROJECT_ID` di `.env` dengan ID proyek Firebase Anda.

Tidak satu pun file ini boleh masuk git.

## 3. Build aplikasi Android

Kebutuhan: JDK 17 dan Android SDK (compile SDK 35).

```bash
cd android
./gradlew testDebugUnitTest lintDebug assembleDebug

cd ../android-parent
./gradlew testDebugUnitTest lintDebug assembleDebug
```

**URL backend.** Atur `PARENTGUARD_BASE_URL` (misalnya `https://parentguard.example.com/api`) sebelum build untuk memberi server bawaan. Aplikasi anak juga mengambil alamat server dari QR pairing, dan aplikasi orang tua bisa mengubahnya di layar login. URL ini ikut tertanam di dalam APK.

**Tanda tangan release.** Build release ditandatangani jika variabel berikut diisi. Tanpa variabel ini, hasil build tidak bertanda tangan.

| Aplikasi anak | Aplikasi orang tua |
|---|---|
| `PARENTGUARD_KEYSTORE_PATH` | `PARENTGUARD_ADMIN_KEYSTORE_PATH` |
| `PARENTGUARD_KEYSTORE_PASSWORD` | `PARENTGUARD_ADMIN_KEYSTORE_PASSWORD` |
| `PARENTGUARD_KEY_ALIAS` | `PARENTGUARD_ADMIN_KEY_ALIAS` |
| `PARENTGUARD_KEY_PASSWORD` | `PARENTGUARD_ADMIN_KEY_PASSWORD` |

Buat keystore sekali saja, simpan di luar repo, dan buat cadangannya:

```bash
keytool -genkeypair -v -keystore parentguard-release.jks -alias parentguard-release \
  -keyalg RSA -keysize 4096 -validity 9125
```

Setiap pembaruan wajib ditandatangani dengan kunci yang sama. Jika kunci berganti, aplikasi anak harus di-uninstall (Device Owner ikut hilang) dan HP harus di-provisioning ulang.

## 4. Provisioning HP anak

Device Owner hanya bisa dipasang saat HP belum punya akun. Pakai HP baru atau lakukan factory reset terlebih dahulu.

1. Nyalakan HP dan lewati setup tanpa menambahkan akun Google.
2. Aktifkan Opsi pengembang (ketuk Nomor build 7 kali) lalu nyalakan USB debugging.
3. Pasang aplikasi dan jadikan Device Owner:

   ```bash
   adb install -r app-release.apk
   adb shell dpm set-device-owner id.parentguard/.AdminReceiver
   ```

   Hasil yang diharapkan: `Success: Device owner set to package ...`
4. Cabut kabel. Build release akan mematikan USB debugging dan opsi pengembang mulai saat ini.
5. Buka ParentGuard di HP, lalu buat PIN asli 7 digit dan PIN umpan 6 digit.
6. Berikan izin yang diminta: notifikasi, akses penggunaan, dan lokasi ("Izinkan sepanjang waktu").
7. Pairing HP (bagian berikutnya).
8. Pastikan uninstall, force stop, dan mengubah tanggal serta jam sudah terblokir.

## 5. Pairing

1. Di dashboard, tambahkan perangkat lalu buka "Hubungkan HP". QR akan muncul.
2. Di HP, buka kartu ParentGuard Cloud lalu ketuk "Pindai QR".
3. HP menukar kode sekali pakai dengan token perangkatnya sendiri. QR kedaluwarsa setelah 10 menit.

Kode pendek juga ditampilkan sebagai teks di samping QR, untuk berjaga-jaga jika kamera tidak bisa dipakai.

## 6. Pembaruan OTA

HP anak memeriksa pembaruan setiap 6 jam, dan saat orang tua mengirim perintah `check_update`. Pembaruan disediakan oleh backend Anda, bukan toko aplikasi.

**Unggah manual.** Di dashboard, buka halaman pembaruan aplikasi lalu unggah APK bertanda tangan beserta versinya. Aplikasi orang tua diperbarui dengan cara yang sama.

**Dari CI.** Workflow di `.github/workflows/` membuat APK bertanda tangan saat ada tag lalu mengunggahnya ke backend Anda:

- `release.yml`: tag `v*`, aplikasi anak
- `release-admin.yml`: tag `admin-v*`, aplikasi orang tua

Workflow membaca secret repo berikut:

| Secret | Isi |
|---|---|
| `PARENTGUARD_KEYSTORE_BASE64`, `PARENTGUARD_ADMIN_KEYSTORE_BASE64` | File keystore, base64 satu baris |
| `PARENTGUARD_KEYSTORE_PASSWORD`, `PARENTGUARD_KEY_PASSWORD`, `PARENTGUARD_KEYSTORE_ALIAS` | Tanda tangan aplikasi anak |
| `PARENTGUARD_ADMIN_KEYSTORE_PASSWORD`, `PARENTGUARD_ADMIN_KEY_PASSWORD`, `PARENTGUARD_ADMIN_KEYSTORE_ALIAS` | Tanda tangan aplikasi orang tua |
| `PARENTGUARD_GOOGLE_SERVICES_JSON_BASE64`, `PARENTGUARD_ADMIN_GOOGLE_SERVICES_JSON_BASE64` | `google-services.json`, base64 |
| `PARENTGUARD_BASE_URL` | URL API backend, diakhiri `/api` |
| `PARENTGUARD_DEPLOY_TOKEN` | Nilai yang sama dengan di `.env` backend |

Jika Anda mem-fork repo ini secara publik, ingat bahwa APK release berisi URL backend Anda.
