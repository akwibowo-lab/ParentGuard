# Security

[Bahasa Indonesia](SECURITY.id.md)

## Reporting a vulnerability

Please do not open a public issue for security problems. Use GitHub's private vulnerability reporting on this repository (Security tab, "Report a vulnerability"). Include the affected component (`android/`, `android-parent/`, or `backend/`), the version, and steps to reproduce.

## Design goals

ParentGuard is meant to be visible to the child. It enforces rules through the official Android Enterprise APIs (`DevicePolicyManager`) and does not hide itself. Contributions that hide the app, read message content, log keystrokes, or record the screen, camera, or microphone will not be accepted.

## What is protected, and how

### Device tokens
- When a phone pairs, the server creates a random 40-character token and stores only its SHA-256 hash (`devices.token_hash`).
- The phone keeps the token in `EncryptedSharedPreferences` (AES-256-GCM, key in Android Keystore).

### Pairing
- The QR code holds a one-time pairing code, not the device token.
- The code expires after 10 minutes, works once, is stored as a SHA-256 hash, and the exchange endpoint is rate limited (10 requests per minute).

### Network
- The child app blocks cleartext HTTP (`usesCleartextTraffic="false"`). The only exceptions are `localhost`, `127.0.0.1`, and `10.0.2.2` (the emulator host), kept for local development.
- Device endpoints are rate limited to 60 requests per minute.

### Parent PIN on the phone
- Real PIN: 7 digits. Decoy PIN: 6 digits. The different lengths are intentional so the two can never collide.
- Both are hashed with PBKDF2-HMAC-SHA256, 100,000 iterations, and a random 16-byte salt per PIN, then stored in `EncryptedSharedPreferences`.
- Both hashes are always computed and compared in constant time, so timing does not reveal which PIN was entered.
- After 5 wrong attempts the panel locks for 30 seconds, doubling with each further failure up to 1 hour.
- The decoy PIN opens a panel that looks the same but writes to a separate fake state. It does not lift any real restriction, and it sends a `decoy_login` alert to the parent.

### Parent accounts
- Web and parent app logins use a password plus a web PIN and optional TOTP.
- The parent app authenticates with Sanctum tokens.
- Changes made by parents and co-parents are written to an audit log.

### Device Owner restrictions
Applied at every boot: `setUninstallBlocked`, `DISALLOW_UNINSTALL_APPS`, `DISALLOW_APPS_CONTROL`, `DISALLOW_SAFE_BOOT`, `DISALLOW_FACTORY_RESET`, `DISALLOW_ADD_USER`, `DISALLOW_REMOVE_USER`, `DISALLOW_INSTALL_UNKNOWN_SOURCES`, `DISALLOW_CONFIG_DATE_TIME`, `DISALLOW_CONFIG_VPN`, `DISALLOW_MODIFY_ACCOUNTS`, and on release builds `DISALLOW_DEBUGGING_FEATURES` with developer options and ADB switched off. Debug builds leave USB debugging available so you can test.

### OTA updates
The phone installs an update only if the SHA-256 matches, the package name matches, the version code is higher (no downgrades), and the APK is signed with the same certificate as the installed app.

## Known limits

**Factory reset from recovery mode.** Android does not run in recovery mode, so no app can stop a wipe started with the hardware buttons. Mitigation: enable the FRP policy (Android 11+) from the device page in the dashboard. After a wipe, the phone will ask for the parent's Google account. FRP does not prevent the wipe itself. It is off by default so a phone is not locked out by mistake; make sure you can sign in to that Google account before you turn it on.

**Unlocked bootloader.** With an unlocked bootloader, someone can flash a custom recovery or root the phone and remove Device Owner. Use a phone with a locked bootloader. ParentGuard does not change the OEM unlocking setting.

**Safe mode on some firmware.** `DISALLOW_SAFE_BOOT` is honoured by firmware that follows the Android CDD. Some vendors may still allow a hardware safe-mode combination.

**Web filtering.** The domain filter is enforced through Chrome managed configuration. Other browsers must be blocked as apps. In-app browsers (WebView) and apps that use their own network stack are not filtered.

**Your server holds sensitive data.** The backend stores location history, chat messages, app usage, and parent accounts. Whoever controls the server controls every paired phone. Use HTTPS, keep the server updated, restrict access to `.env` and `storage/`, and back up the database. Location history and messages older than 30 days are deleted by scheduled jobs (`parentguard:prune-locations`, `parentguard:prune-messages`), so the scheduler must be running.

## Keeping secrets out of git

Never commit: `.env`, `google-services.json`, `firebase-service-account.json`, keystores (`*.jks`, `*.keystore`), or any token. The `.gitignore` already covers these. Signing credentials for release builds are read from environment variables (see [docs/setup.md](docs/setup.md)).
