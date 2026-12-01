# Architecture

[Bahasa Indonesia](architecture.id.md)

## Overview

```
 Parent app (android-parent)        Web dashboard (Filament, /admin)
            │  Sanctum token                  │  session
            └──────────────┬──────────────────┘
                           ▼
                 Backend (Laravel, /api)  ──── FCM HTTP v1 ────┐
                           ▲                                   │
                           │  device token (Bearer)            ▼
                     Child app (android, Device Owner) ◄── push wake-up
```

- The **backend** is the source of truth for rules: app policies, time limits, schedules, DNS and web filter, geofences.
- The **child app** applies those rules locally through `DevicePolicyManager` and keeps enforcing them offline.
- **FCM** is only used to wake the phone and deliver chat. Every rule is also fetched over HTTPS, so a missed push is caught at the next check-in.

## Child app (`android/`)

Package `id.parentguard`, min SDK 26, target SDK 35.

| Area | Main classes |
|---|---|
| Device Owner policies | `AdminReceiver`, `PolicyManager`, `PolicyController`, `TamperDetector` |
| PIN and decoy panel | `PinAuthManager`, `SecureStorage`, `DashboardActivity` |
| Commands from the server | `CommandService` (FCM), `CommandParser`, `ApiClient.pollAndExecuteCommands` |
| Screen time | `TimeLimitManager`, `TimeLimitWorker` (every 15 min) |
| School Time and lock screens | `SchoolTimeManager`, `SchoolTimeActivity`, `DeviceLockActivity` |
| Location | `LocationService` (foreground, visible notification), `LocationWorker` (every 15 min) |
| Reporting | `ReportWorker` (every hour: usage, battery, permission health, then pulls pending commands) |
| OTA | `UpdateWorker` (every 6 hours), `OtaUpdater` |
| Chat | `ChatActivity` |

Background work uses WorkManager. Policies are applied again at boot (`BootReceiver`) and after an app update.

## Parent app (`android-parent/`)

Package `id.parentguard.admin`, written in Jetpack Compose. It talks only to the `/api/parent/*` endpoints with a Sanctum token and receives FCM pushes for alerts, chat, and time requests. Maps use MapLibre with OpenStreetMap tiles.

## Backend (`backend/`)

Laravel 13 with Filament 5 for the web dashboard.

| Folder | Contents |
|---|---|
| `app/Http/Controllers` | `DeviceApiController` (child app API), `ParentAuthController`, `ParentCommandController`, `ChatController` |
| `app/Services` | FCM, pairing codes, co-parents, chat, TOTP, alert email, weekly digest, app policies |
| `app/Filament` | Dashboard pages and resources |
| `routes/api.php` | All API routes |
| `routes/console.php` | Scheduled jobs |

## Sync model

**Desired and applied state.** Each device has a `desired_version`. Every rule change made by a parent increases it. The phone reports the `applied_version` it has enforced. When the two match, the dashboard shows the device as in sync.

**Commands.** One-off actions (lock the phone, locate now, ring, check for update, uninstall an app, and so on) are stored as `device_commands`:

```
queued ──(phone fetches)──► sent ──(phone acks)──► executed
                                              └──► failed (with reason)
```

When a parent creates a command, the backend sends an FCM data message so the phone fetches it right away. If the push does not arrive, the phone picks the command up at its next check-in.

**Changes made on the phone.** Changes from the parent panel on the phone are sent with `source=device_local`. The server accepts them only if the phone's version is at least the desired version. Otherwise the server's state wins and the phone gets it at the next sync.

## API overview

All routes are under `/api`.

**Child app** (`/api/device/*`, device token in `Authorization: Bearer`, 60 requests per minute):
- `POST pair`: exchange a pairing code for a device token
- `POST report`, `battery`, `location`, `installed-apps`, `alert`: reports from the phone
- `GET state`, `POST sync`: desired state and applied version
- `GET commands`, `POST commands/{id}/ack`: command queue
- `GET time-limits`, `dns`, `geofences`, `downtimes`: rules
- `GET/POST messages`, `POST time-extension-requests`: chat and time requests
- `GET app/latest`, `GET app/download/{release}`, `POST app/status`: OTA

**Parent app** (`/api/parent/*`, Sanctum token):
- `POST auth/login`, `auth/verify-pin`, `auth/verify-totp`: login in steps
- `GET devices`, `GET devices/{id}`: device list and detail
- `devices/{id}/apps`, `time-limits`, `bonus-time`, `school-time`, `downtimes`, `geofences`, `dns`, `web-filter`, `frp`: rules
- `devices/{id}/command`, `commands`: commands
- `devices/{id}/alerts`, `audit-logs`, `locations`, `reports`, `messages`, `time-extension-requests`: activity

**CI** (`POST /api/deploy/app-release`, header `X-Deploy-Token`): upload a new APK.

See `backend/routes/api.php` for the full list.
