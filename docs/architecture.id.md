# Arsitektur

[English](architecture.md)

## Gambaran umum

```
 Aplikasi orang tua (android-parent)   Dashboard web (Filament, /admin)
            │  token Sanctum                  │  sesi
            └──────────────┬──────────────────┘
                           ▼
                 Backend (Laravel, /api)  ──── FCM HTTP v1 ────┐
                           ▲                                   │
                           │  token perangkat (Bearer)         ▼
                     Aplikasi anak (android, Device Owner) ◄── push pembangun
```

- **Backend** adalah sumber kebenaran untuk aturan: kebijakan aplikasi, batas waktu, jadwal, DNS dan filter situs, zona aman.
- **Aplikasi anak** menerapkan aturan tersebut secara lokal lewat `DevicePolicyManager` dan tetap menegakkannya saat offline.
- **FCM** hanya dipakai untuk membangunkan HP dan mengirim chat. Semua aturan juga diambil lewat HTTPS, jadi push yang terlewat akan tertangkap saat HP melapor berikutnya.

## Aplikasi anak (`android/`)

Paket `id.parentguard`, min SDK 26, target SDK 35.

| Bagian | Kelas utama |
|---|---|
| Kebijakan Device Owner | `AdminReceiver`, `PolicyManager`, `PolicyController`, `TamperDetector` |
| PIN dan panel umpan | `PinAuthManager`, `SecureStorage`, `DashboardActivity` |
| Perintah dari server | `CommandService` (FCM), `CommandParser`, `ApiClient.pollAndExecuteCommands` |
| Waktu layar | `TimeLimitManager`, `TimeLimitWorker` (tiap 15 menit) |
| School Time dan layar kunci | `SchoolTimeManager`, `SchoolTimeActivity`, `DeviceLockActivity` |
| Lokasi | `LocationService` (foreground, notifikasi terlihat), `LocationWorker` (tiap 15 menit) |
| Laporan | `ReportWorker` (tiap jam: pemakaian, baterai, kesehatan izin, lalu mengambil perintah tertunda) |
| OTA | `UpdateWorker` (tiap 6 jam), `OtaUpdater` |
| Chat | `ChatActivity` |

Pekerjaan latar belakang memakai WorkManager. Kebijakan diterapkan ulang saat boot (`BootReceiver`) dan setelah aplikasi diperbarui.

## Aplikasi orang tua (`android-parent/`)

Paket `id.parentguard.admin`, dibuat dengan Jetpack Compose. Aplikasi ini hanya memakai endpoint `/api/parent/*` dengan token Sanctum dan menerima push FCM untuk peringatan, chat, dan permintaan waktu. Peta memakai MapLibre dengan tile OpenStreetMap.

## Backend (`backend/`)

Laravel 13 dengan Filament 5 untuk dashboard web.

| Folder | Isi |
|---|---|
| `app/Http/Controllers` | `DeviceApiController` (API aplikasi anak), `ParentAuthController`, `ParentCommandController`, `ChatController` |
| `app/Services` | FCM, kode pairing, co-parent, chat, TOTP, email peringatan, ringkasan mingguan, kebijakan aplikasi |
| `app/Filament` | Halaman dan resource dashboard |
| `routes/api.php` | Semua rute API |
| `routes/console.php` | Tugas terjadwal |

## Model sinkronisasi

**State yang diinginkan dan yang diterapkan.** Setiap perangkat punya `desired_version`. Setiap perubahan aturan oleh orang tua menaikkan nilainya. HP melaporkan `applied_version` yang sudah ditegakkan. Jika keduanya sama, dashboard menampilkan perangkat sebagai tersinkron.

**Perintah.** Aksi sekali jalan (kunci HP, lacak sekarang, bunyikan, periksa pembaruan, uninstall aplikasi, dan lainnya) disimpan sebagai `device_commands`:

```
queued ──(HP mengambil)──► sent ──(HP konfirmasi)──► executed
                                                └──► failed (dengan alasan)
```

Saat orang tua membuat perintah, backend mengirim pesan data FCM agar HP langsung mengambilnya. Jika push tidak sampai, HP mengambil perintah itu saat melapor berikutnya.

**Perubahan dari HP.** Perubahan dari panel orang tua di HP dikirim dengan `source=device_local`. Server hanya menerimanya jika versi HP minimal sama dengan versi yang diinginkan. Jika tidak, state server yang berlaku dan HP menerimanya pada sinkronisasi berikutnya.

## Ringkasan API

Semua rute berada di bawah `/api`.

**Aplikasi anak** (`/api/device/*`, token perangkat di `Authorization: Bearer`, 60 permintaan per menit):
- `POST pair`: tukar kode pairing dengan token perangkat
- `POST report`, `battery`, `location`, `installed-apps`, `alert`: laporan dari HP
- `GET state`, `POST sync`: state yang diinginkan dan versi yang diterapkan
- `GET commands`, `POST commands/{id}/ack`: antrean perintah
- `GET time-limits`, `dns`, `geofences`, `downtimes`: aturan
- `GET/POST messages`, `POST time-extension-requests`: chat dan permintaan waktu
- `GET app/latest`, `GET app/download/{release}`, `POST app/status`: OTA

**Aplikasi orang tua** (`/api/parent/*`, token Sanctum):
- `POST auth/login`, `auth/verify-pin`, `auth/verify-totp`: login bertahap
- `GET devices`, `GET devices/{id}`: daftar dan detail perangkat
- `devices/{id}/apps`, `time-limits`, `bonus-time`, `school-time`, `downtimes`, `geofences`, `dns`, `web-filter`, `frp`: aturan
- `devices/{id}/command`, `commands`: perintah
- `devices/{id}/alerts`, `audit-logs`, `locations`, `reports`, `messages`, `time-extension-requests`: aktivitas

**CI** (`POST /api/deploy/app-release`, header `X-Deploy-Token`): unggah APK baru.

Daftar lengkap ada di `backend/routes/api.php`.
