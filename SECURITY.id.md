# Keamanan

[English](SECURITY.md)

## Melaporkan celah keamanan

Mohon jangan membuka issue publik untuk masalah keamanan. Gunakan fitur private vulnerability reporting GitHub di repo ini (tab Security, "Report a vulnerability"). Sertakan komponen yang terdampak (`android/`, `android-parent/`, atau `backend/`), versinya, dan langkah untuk mereproduksi.

## Prinsip desain

ParentGuard dibuat agar terlihat oleh anak. Aturan ditegakkan lewat API resmi Android Enterprise (`DevicePolicyManager`), dan aplikasi tidak menyembunyikan diri. Kontribusi yang menyembunyikan aplikasi, membaca isi pesan, merekam ketikan, atau merekam layar, kamera, atau mikrofon tidak akan diterima.

## Apa yang dilindungi, dan caranya

### Token perangkat
- Saat HP di-pairing, server membuat token acak 40 karakter dan hanya menyimpan hash SHA-256-nya (`devices.token_hash`).
- HP menyimpan token di `EncryptedSharedPreferences` (AES-256-GCM, kunci di Android Keystore).

### Pairing
- QR berisi kode pairing sekali pakai, bukan token perangkat.
- Kode kedaluwarsa setelah 10 menit, hanya bisa dipakai sekali, disimpan sebagai hash SHA-256, dan endpoint penukarannya dibatasi (10 permintaan per menit).

### Jaringan
- Aplikasi anak memblokir HTTP tanpa enkripsi (`usesCleartextTraffic="false"`). Pengecualiannya hanya `localhost`, `127.0.0.1`, dan `10.0.2.2` (host emulator) untuk pengembangan lokal.
- Endpoint perangkat dibatasi 60 permintaan per menit.

### PIN orang tua di HP
- PIN asli: 7 digit. PIN umpan: 6 digit. Panjangnya sengaja dibedakan agar keduanya tidak pernah sama.
- Keduanya di-hash dengan PBKDF2-HMAC-SHA256, 100.000 iterasi, dan salt acak 16 byte per PIN, lalu disimpan di `EncryptedSharedPreferences`.
- Kedua hash selalu dihitung dan dibandingkan dalam waktu konstan, sehingga lama proses tidak membocorkan PIN mana yang dimasukkan.
- Setelah 5 kali salah, panel terkunci 30 detik, lalu waktunya berlipat dua setiap gagal berikutnya hingga maksimal 1 jam.
- PIN umpan membuka panel yang tampak sama tetapi menulis ke state palsu terpisah. PIN ini tidak mencabut pembatasan apa pun, dan mengirim peringatan `decoy_login` ke orang tua.

### Akun orang tua
- Login web dan aplikasi orang tua memakai kata sandi, PIN web, dan TOTP opsional.
- Aplikasi orang tua memakai token Sanctum.
- Perubahan oleh orang tua dan co-parent dicatat di log audit.

### Pembatasan Device Owner
Diterapkan setiap boot: `setUninstallBlocked`, `DISALLOW_UNINSTALL_APPS`, `DISALLOW_APPS_CONTROL`, `DISALLOW_SAFE_BOOT`, `DISALLOW_FACTORY_RESET`, `DISALLOW_ADD_USER`, `DISALLOW_REMOVE_USER`, `DISALLOW_INSTALL_UNKNOWN_SOURCES`, `DISALLOW_CONFIG_DATE_TIME`, `DISALLOW_CONFIG_VPN`, `DISALLOW_MODIFY_ACCOUNTS`, dan pada build release juga `DISALLOW_DEBUGGING_FEATURES` dengan opsi pengembang dan ADB dimatikan. Build debug tetap membiarkan USB debugging aktif agar bisa diuji.

### Pembaruan OTA
HP hanya memasang pembaruan jika SHA-256 cocok, nama paket cocok, version code lebih tinggi (tidak bisa downgrade), dan APK ditandatangani sertifikat yang sama dengan aplikasi terpasang.

## Batasan yang diketahui

**Factory reset dari recovery mode.** Android tidak berjalan di recovery mode, jadi tidak ada aplikasi yang bisa mencegah penghapusan yang dimulai lewat tombol fisik. Mitigasi: aktifkan kebijakan FRP (Android 11+) dari halaman perangkat di dashboard. Setelah dihapus, HP akan meminta akun Google orang tua. FRP tidak mencegah penghapusannya. Fitur ini mati secara bawaan agar HP tidak terkunci tanpa sengaja; pastikan Anda bisa masuk ke akun Google tersebut sebelum menyalakannya.

**Bootloader tidak terkunci.** Dengan bootloader terbuka, seseorang bisa memasang recovery kustom atau me-root HP lalu menghapus Device Owner. Gunakan HP dengan bootloader terkunci. ParentGuard tidak mengubah pengaturan OEM unlocking.

**Safe mode di sebagian firmware.** `DISALLOW_SAFE_BOOT` dipatuhi firmware yang mengikuti Android CDD. Sebagian vendor mungkin masih mengizinkan kombinasi tombol untuk masuk safe mode.

**Filter situs.** Filter domain ditegakkan lewat konfigurasi terkelola Chrome. Browser lain harus diblokir sebagai aplikasi. Browser di dalam aplikasi (WebView) dan aplikasi dengan jalur jaringan sendiri tidak tersaring.

**Server Anda menyimpan data sensitif.** Backend menyimpan riwayat lokasi, pesan chat, pemakaian aplikasi, dan akun orang tua. Siapa pun yang menguasai server menguasai semua HP yang terhubung. Gunakan HTTPS, perbarui server secara rutin, batasi akses ke `.env` dan `storage/`, dan cadangkan database. Riwayat lokasi dan pesan yang lebih tua dari 30 hari dihapus oleh tugas terjadwal (`parentguard:prune-locations`, `parentguard:prune-messages`), jadi scheduler harus berjalan.

## Menjaga rahasia tetap di luar git

Jangan pernah commit: `.env`, `google-services.json`, `firebase-service-account.json`, keystore (`*.jks`, `*.keystore`), atau token apa pun. `.gitignore` sudah mencakup semuanya. Kredensial penanda tangan untuk build release dibaca dari variabel lingkungan (lihat [docs/setup.id.md](docs/setup.id.md)).
