# Setup

[Bahasa Indonesia](setup.id.md)

This guide covers a full installation: backend, Firebase, both Android apps, provisioning the child's phone, and OTA updates.

## 1. Backend

Requirements: PHP 8.3 with `pdo_sqlite` or `pdo_mysql`, `mbstring`, `bcmath`, `curl`, and Composer 2. A public HTTPS domain is needed for real phones.

```bash
cd backend
composer install --no-dev --optimize-autoloader
cp .env.example .env
php artisan key:generate
php artisan migrate --force
php artisan make:filament-user
```

The dashboard is at `https://<your-domain>/admin`. The API is at `https://<your-domain>/api`.

Settings in `.env` you will likely change:

| Variable | Purpose |
|---|---|
| `APP_URL` | Public URL of the backend |
| `DB_CONNECTION` and `DB_*` | SQLite works for one family; MySQL for anything larger |
| `MAIL_*` | Needed for password reset, alerts, and the weekly digest |
| `MAIL_REPLY_TO_ADDRESS` | Optional Reply-To for all outgoing mail |
| `FCM_PROJECT_ID`, `FCM_SERVICE_ACCOUNT_PATH` | Push messages to the phones (see section 2) |
| `ALERT_EMAIL_ENABLED` | Email the parent on important alerts |
| `PARENTGUARD_DEPLOY_TOKEN` | Lets CI upload new APKs (section 6). Leave empty to disable |
| `APP_SOURCE_URL` | The "Open source" link in the dashboard footer |

**Scheduler.** Add one cron entry. It sends the weekly digest and deletes location history and chat messages older than 30 days.

```
* * * * * php /path/to/backend/artisan schedule:run >> /dev/null 2>&1
```

**Queue.** `.env.example` uses `QUEUE_CONNECTION=sync`, so no queue worker is needed. This suits shared hosting.

**Shared hosting (Apache or LiteSpeed).** Point the domain at `backend/public`. If you cannot, the `backend/.htaccess` file forwards requests to `public/`. Both `.htaccess` files pass the `Authorization` header to PHP, which some hosts strip by default.

**Updating.** After uploading new code:

```bash
composer install --no-dev --optimize-autoloader --no-interaction
php artisan migrate --force
php artisan optimize:clear
```

## 2. Firebase (push messages)

ParentGuard uses Firebase Cloud Messaging to wake the phones when a parent changes something. Without it, phones only pick up changes when they check in, which happens about once an hour or when the parent panel on the phone is opened.

1. Create a Firebase project.
2. Add two Android apps to it: `id.parentguard` and `id.parentguard.admin`. Download each `google-services.json` into `android/app/` and `android-parent/app/`.
3. In Project settings, Service accounts, generate a private key. Save it on the server as `backend/storage/app/firebase-service-account.json` (or set `FCM_SERVICE_ACCOUNT_PATH`).
4. Set `FCM_PROJECT_ID` in `.env` to your Firebase project ID.

None of these files belong in git.

## 3. Building the Android apps

Requirements: JDK 17 and the Android SDK (compile SDK 35).

```bash
cd android
./gradlew testDebugUnitTest lintDebug assembleDebug

cd ../android-parent
./gradlew testDebugUnitTest lintDebug assembleDebug
```

**Backend URL.** Set `PARENTGUARD_BASE_URL` (for example `https://parentguard.example.com/api`) before building to give the apps a default server. The child app also takes the server from the pairing QR code, and the parent app lets you change it on the login screen. Note that this URL ends up inside the APK.

**Release signing.** Release builds are signed when these variables are set. Without them the build is unsigned.

| Child app | Parent app |
|---|---|
| `PARENTGUARD_KEYSTORE_PATH` | `PARENTGUARD_ADMIN_KEYSTORE_PATH` |
| `PARENTGUARD_KEYSTORE_PASSWORD` | `PARENTGUARD_ADMIN_KEYSTORE_PASSWORD` |
| `PARENTGUARD_KEY_ALIAS` | `PARENTGUARD_ADMIN_KEY_ALIAS` |
| `PARENTGUARD_KEY_PASSWORD` | `PARENTGUARD_ADMIN_KEY_PASSWORD` |

Create a keystore once and keep it outside the repository, with a backup:

```bash
keytool -genkeypair -v -keystore parentguard-release.jks -alias parentguard-release \
  -keyalg RSA -keysize 4096 -validity 9125
```

Every update must be signed with the same key. If the key changes, the child app has to be uninstalled, which removes Device Owner, and the phone must be provisioned again.

## 4. Provisioning the child's phone

Device Owner can only be set when the phone has no accounts. Use a new phone or factory-reset it first.

1. Start the phone and skip setup without adding a Google account.
2. Enable Developer options (tap Build number 7 times) and turn on USB debugging.
3. Install the app and set Device Owner:

   ```bash
   adb install -r app-release.apk
   adb shell dpm set-device-owner id.parentguard/.AdminReceiver
   ```

   Expected output: `Success: Device owner set to package ...`
4. Unplug the cable. A release build switches off USB debugging and developer options from now on.
5. Open ParentGuard on the phone and set the 7-digit real PIN and the 6-digit decoy PIN.
6. Grant the permissions it asks for: notifications, usage access, and location ("Allow all the time").
7. Pair the phone (next section).
8. Check that uninstall, force stop, and changing the date and time are blocked.

## 5. Pairing

1. In the dashboard, add a device and open "Hubungkan HP" (connect phone). A QR code appears.
2. On the phone, open the ParentGuard Cloud card and tap "Pindai QR" (scan QR).
3. The phone exchanges the one-time code for its own device token. The QR code expires after 10 minutes.

A short code is shown as text next to the QR code in case the camera cannot be used.

## 6. OTA updates

The child phone checks for updates every 6 hours, and when the parent sends a `check_update` command. Updates are served by your backend, not by an app store.

**Manual upload.** In the dashboard, open the app updates page and upload a signed APK with its version. The parent app is updated the same way.

**From CI.** The workflows in `.github/workflows/` build signed APKs on tags and upload them to your backend:

- `release.yml`: tag `v*`, child app
- `release-admin.yml`: tag `admin-v*`, parent app

They read these repository secrets:

| Secret | Value |
|---|---|
| `PARENTGUARD_KEYSTORE_BASE64`, `PARENTGUARD_ADMIN_KEYSTORE_BASE64` | Keystore file, base64 on one line |
| `PARENTGUARD_KEYSTORE_PASSWORD`, `PARENTGUARD_KEY_PASSWORD`, `PARENTGUARD_KEYSTORE_ALIAS` | Child app signing |
| `PARENTGUARD_ADMIN_KEYSTORE_PASSWORD`, `PARENTGUARD_ADMIN_KEY_PASSWORD`, `PARENTGUARD_ADMIN_KEYSTORE_ALIAS` | Parent app signing |
| `PARENTGUARD_GOOGLE_SERVICES_JSON_BASE64`, `PARENTGUARD_ADMIN_GOOGLE_SERVICES_JSON_BASE64` | `google-services.json`, base64 |
| `PARENTGUARD_BASE_URL` | Backend API URL, ending in `/api` |
| `PARENTGUARD_DEPLOY_TOKEN` | Same value as in the backend `.env` |

If you fork this repository publicly, remember that release APKs contain your backend URL.
