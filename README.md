# ParentGuard

<p align="center"><img src="docs/images/parentguard-featured.png" alt="ParentGuard: parental control for Android, on your own server" width="100%"></p>

[Bahasa Indonesia](README.id.md)

ParentGuard is a self-hosted parental control system for Android. It runs on the child's phone as a **Device Owner** (Android Enterprise), so the child cannot uninstall it or switch it off from Settings. Parents manage the phone from a web dashboard or a separate Android app.

The app stays visible on the child's phone. Its icon is always in the launcher, and it shows a status screen saying the device is managed by a parent. Location tracking always shows a notification. ParentGuard does not read messages, log keystrokes, or record the screen, camera, or microphone.

## Screenshots

<p align="center"><img src="docs/images/parentguard-screens.png" alt="ParentGuard screens: parent app home, app time limit, School Time, safe zones, child device status, and parent PIN" width="100%"></p>

## Components

| Folder | What it is | Stack |
|---|---|---|
| `android/` | Child app (`id.parentguard`), runs as Device Owner | Kotlin, WorkManager, FCM, CameraX + ML Kit (QR) |
| `android-parent/` | Parent app (`id.parentguard.admin`) | Kotlin, Jetpack Compose, MapLibre |
| `backend/` | API server and web dashboard | Laravel 13, Filament 5, Sanctum, FCM HTTP v1 |

You host the backend yourself. Both apps talk to it over HTTPS. There is no central ParentGuard server.

Most of the user interface is in Indonesian.

## Features

**On the child's phone**
- Blocks uninstall, force stop, clearing app data, safe mode, adding users, factory reset from Settings, changing date and time, and USB debugging.
- Daily screen time limits per app, with a separate weekend limit and one-tap bonus time (+15, +30, +60 minutes) that resets at midnight.
- School Time and scheduled downtime: the phone is locked to calls and an allowlist of learning apps.
- Family DNS filter (Private DNS over TLS) and a per-domain block list or allow list enforced through Chrome managed configuration.
- Periodic and on-demand location with a visible notification, plus geofences that alert the parent when the child is outside every safe zone.
- Text chat with the parent, reachable even from the lock and School Time screens. The child can request more time from the chat.
- A parent panel protected by a 7-digit PIN. A separate 6-digit decoy PIN opens an identical-looking panel that changes nothing and alerts the parent.
- Over-the-air updates from your own server, checked by SHA-256 and signing certificate.

**For the parent**
- Web dashboard (installable as a PWA) and Android app.
- Login with password and web PIN, plus optional TOTP two-factor authentication.
- App policies, schedules, map and geofences, alerts, approval of time requests, and a permission health report from each phone.
- Co-parents: share a device with another parent account. An audit log records which parent changed what.
- Weekly email digest and email alerts for important events (optional).

## Quick start

Full instructions are in [docs/setup.md](docs/setup.md). In short:

```bash
cd backend
composer install
cp .env.example .env
php artisan key:generate
php artisan migrate
php artisan make:filament-user
php artisan serve
```

Then open `http://localhost:8000/admin`.

The Android apps need JDK 17, the Android SDK (compile SDK 35, min SDK 26), and a Firebase project. Put your `google-services.json` in `android/app/` and `android-parent/app/` (both are git-ignored).

```bash
cd android && ./gradlew testDebugUnitTest lintDebug assembleDebug
cd ../android-parent && ./gradlew testDebugUnitTest lintDebug assembleDebug
```

Device Owner can only be set on a phone that has no accounts on it, which usually means a new or factory-reset phone:

```bash
adb install -r android/app/build/outputs/apk/debug/app-debug.apk
adb shell dpm set-device-owner id.parentguard/.AdminReceiver
```

## Documentation

- [docs/setup.md](docs/setup.md): backend deployment, Firebase, building the apps, provisioning a phone, OTA updates
- [docs/architecture.md](docs/architecture.md): how the parts talk to each other, sync model, API overview
- [SECURITY.md](SECURITY.md): threat model, known limits, and how to report a vulnerability
- [CONTRIBUTING.md](CONTRIBUTING.md)

## Limits

- Device Owner works on Android 8.0 (API 26) and later. Some features need newer versions: FRP policy needs Android 11, Private DNS needs Android 10.
- Anyone with physical access to recovery mode can wipe the phone. FRP makes the phone ask for the parent's Google account afterwards, but it does not stop the wipe. See [SECURITY.md](SECURITY.md).
- The web filter only covers Chrome. Other browsers must be blocked as apps, and in-app browsers (WebView) are not filtered.

## License

[MIT](LICENSE)
