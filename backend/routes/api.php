<?php

use App\Http\Controllers\ChatController;
use App\Http\Controllers\DeviceApiController;
use App\Http\Controllers\ParentAuthController;
use App\Http\Controllers\ParentCommandController;
use App\Http\Middleware\EnsureParentFullAccess;
use Illuminate\Support\Facades\Route;

// Dari HP anak (auth: Bearer device token)
Route::prefix('device')->middleware('throttle:60,1')->group(function () {
    Route::get('ping', [DeviceApiController::class, 'ping']);
    Route::post('pair', [DeviceApiController::class, 'pair'])->middleware('throttle:10,1');
    Route::post('fcm', [DeviceApiController::class, 'fcm']);
    Route::post('report', [DeviceApiController::class, 'report']);
    Route::post('reports', [DeviceApiController::class, 'report']);
    Route::post('alert', [DeviceApiController::class, 'alert']);
    Route::post('battery', [DeviceApiController::class, 'battery']);
    Route::post('location', [DeviceApiController::class, 'location']);
    Route::get('time-limits', [DeviceApiController::class, 'timeLimits']);
    Route::post('time-limits/usage', [DeviceApiController::class, 'reportTimeLimitUsage']);
    Route::post('time-extension-requests', [DeviceApiController::class, 'requestTimeExtension']);
    Route::get('dns', [DeviceApiController::class, 'dns']);
    Route::get('geofences', [DeviceApiController::class, 'geofences']);
    Route::get('downtimes', [DeviceApiController::class, 'downtimes']);
    Route::post('installed-apps', [DeviceApiController::class, 'installedApps']);
    Route::get('state', [DeviceApiController::class, 'state']);
    Route::post('sync', [DeviceApiController::class, 'syncState']);
    Route::get('commands', [DeviceApiController::class, 'commands']);
    Route::post('commands/{command}/ack', [DeviceApiController::class, 'ackCommand']);
    Route::get('app/latest', [DeviceApiController::class, 'latestAppRelease']);
    Route::get('app/download/{release}', [DeviceApiController::class, 'downloadAppRelease']);
    Route::post('app/status', [DeviceApiController::class, 'reportAppStatus']);
    Route::get('messages', [ChatController::class, 'childIndex']);
    Route::post('messages', [ChatController::class, 'childStore']);
    Route::post('messages/read', [ChatController::class, 'childMarkRead']);
});

Route::post('deploy/app-release', [DeviceApiController::class, 'deployAppRelease'])
    ->middleware('throttle:10,1');

// Autentikasi Orang Tua (untuk ParentGuard Admin Android & klien API)
Route::prefix('parent/auth')->group(function () {
    Route::post('login', [ParentAuthController::class, 'login'])->middleware('throttle:15,1');

    Route::middleware('auth:sanctum')->group(function () {
        Route::post('verify-pin', [ParentAuthController::class, 'verifyPin']);
        Route::post('verify-totp', [ParentAuthController::class, 'verifyTotp']);
        Route::post('logout', [ParentAuthController::class, 'logout']);
        Route::get('me', [ParentAuthController::class, 'me'])->middleware(EnsureParentFullAccess::class);
    });
});

// Dari dashboard / aplikasi Android orang tua (auth: Sanctum + lolos 2FA)
Route::middleware(['auth:sanctum', EnsureParentFullAccess::class])->prefix('parent')->group(function () {
    // Push token FCM HP Orang Tua
    Route::post('push-tokens', [ParentAuthController::class, 'registerPushToken']);
    Route::delete('push-tokens', [ParentAuthController::class, 'unregisterPushToken']);

    // Ringkasan lintas perangkat
    Route::get('time-extension-requests', [ParentCommandController::class, 'allTimeExtensionRequests']);
    Route::get('ota/status', [ParentCommandController::class, 'otaStatus']);
    Route::post('ota/check-all', [ParentCommandController::class, 'checkAllUpdates']);
    Route::get('app/latest', [ParentCommandController::class, 'latestAdminAppRelease']);
    Route::get('app/download/{release}', [ParentCommandController::class, 'downloadAdminAppRelease']);

    // Perangkat anak
    Route::get('devices', [ParentCommandController::class, 'index']);
    Route::post('devices', [ParentCommandController::class, 'store']);
    Route::get('devices/{device}', [ParentCommandController::class, 'show']);
    Route::delete('devices/{device}', [ParentCommandController::class, 'destroy']);
    Route::post('devices/{device}/pairing-code', [ParentCommandController::class, 'generatePairingCode']);
    Route::post('devices/{device}/command', [ParentCommandController::class, 'send']);
    Route::get('devices/{device}/commands', [ParentCommandController::class, 'commands']);
    Route::post('devices/{device}/unpair', [ParentCommandController::class, 'unpair']);

    // Telemetri & laporan
    Route::get('devices/{device}/reports', [ParentCommandController::class, 'reports']);
    Route::get('devices/{device}/alerts', [ParentCommandController::class, 'alerts']);
    Route::post('devices/{device}/alerts/read-all', [ParentCommandController::class, 'markAllAlertsRead']);
    Route::get('devices/{device}/audit-logs', [ParentCommandController::class, 'auditLogs']);
    Route::get('devices/{device}/locations', [ParentCommandController::class, 'locations']);

    // Permintaan tambah waktu (+15 mnt)
    Route::get('devices/{device}/time-extension-requests', [ParentCommandController::class, 'deviceTimeExtensionRequests']);
    Route::post('devices/{device}/time-extension-requests/{timeExtensionRequest}/approve', [ParentCommandController::class, 'approveTimeExtension']);
    Route::post('devices/{device}/time-extension-requests/{timeExtensionRequest}/reject', [ParentCommandController::class, 'rejectTimeExtension']);

    // Kontrol aplikasi terpadu & uninstall
    Route::get('devices/{device}/apps', [ParentCommandController::class, 'apps']);
    Route::put('devices/{device}/apps/{package}/policy', [ParentCommandController::class, 'setAppPolicy'])
        ->where('package', '[A-Za-z0-9._-]+');
    Route::post('devices/{device}/apps/{package}/uninstall', [ParentCommandController::class, 'uninstallApp'])
        ->where('package', '[A-Za-z0-9._-]+');

    // Batas waktu layar (legacy & bulk sync)
    Route::get('devices/{device}/time-limits', [ParentCommandController::class, 'getTimeLimits']);
    Route::post('devices/{device}/time-limits', [ParentCommandController::class, 'syncTimeLimits']);
    Route::delete('devices/{device}/time-limits/{limit}', [ParentCommandController::class, 'deleteTimeLimit']);
    Route::post('devices/{device}/bonus-time', [ParentCommandController::class, 'grantBonusTime']);

    // DNS
    Route::get('devices/{device}/dns', [ParentCommandController::class, 'getDns']);
    Route::post('devices/{device}/dns', [ParentCommandController::class, 'setDns']);

    // Geofences (Zona Aman)
    Route::get('devices/{device}/geofences', [ParentCommandController::class, 'getGeofences']);
    Route::post('devices/{device}/geofences', [ParentCommandController::class, 'storeGeofence']);
    Route::patch('devices/{device}/geofences/{geofence}', [ParentCommandController::class, 'updateGeofence']);
    Route::delete('devices/{device}/geofences/{geofence}', [ParentCommandController::class, 'deleteGeofence']);

    // Downtimes (Jadwal Istirahat)
    Route::get('devices/{device}/downtimes', [ParentCommandController::class, 'getDowntimes']);
    Route::post('devices/{device}/downtimes', [ParentCommandController::class, 'storeDowntime']);
    Route::patch('devices/{device}/downtimes/{downtime}', [ParentCommandController::class, 'updateDowntime']);
    Route::delete('devices/{device}/downtimes/{downtime}', [ParentCommandController::class, 'deleteDowntime']);

    // School Time, Web Filter (Chrome), FRP
    Route::get('devices/{device}/school-time', [ParentCommandController::class, 'getSchoolTime']);
    Route::put('devices/{device}/school-time', [ParentCommandController::class, 'updateSchoolTime']);
    Route::post('devices/{device}/school-time/end-now', [ParentCommandController::class, 'endSchoolTimeNow']);

    Route::get('devices/{device}/web-filter', [ParentCommandController::class, 'getWebFilter']);
    Route::put('devices/{device}/web-filter', [ParentCommandController::class, 'updateWebFilter']);

    Route::get('devices/{device}/frp', [ParentCommandController::class, 'getFrp']);
    Route::put('devices/{device}/frp', [ParentCommandController::class, 'updateFrp']);

    // Chat orang tua <-> anak
    Route::get('devices/{device}/messages', [ChatController::class, 'parentIndex']);
    Route::post('devices/{device}/messages', [ChatController::class, 'parentStore']);
    Route::post('devices/{device}/messages/read', [ChatController::class, 'parentMarkRead']);
    Route::post('devices/{device}/messages/{message}/respond-time', [ChatController::class, 'respondTimeRequest']);
});
