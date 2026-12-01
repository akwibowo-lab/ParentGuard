<?php

namespace App\Services;

use App\Models\Device;
use App\Models\DeviceAlert;
use App\Models\Message;
use App\Models\ParentPushToken;
use App\Models\TimeExtensionRequest;
use App\Models\User;
use Illuminate\Support\Facades\Http;
use Illuminate\Support\Facades\Log;

/**
 * Mengirim push notification (FCM HTTP v1) ke HP orang tua yang menjalankan ParentGuard Admin.
 */
class ParentPushService
{
    public function __construct(
        private readonly FcmService $fcm,
    ) {}

    /**
     * Kirim payload FCM ke seluruh HP orang tua yang terdaftar pada akun ini.
     *
     * @param  array<string, scalar|null>  $data
     * @param  array{title: string, body: string}|null  $notification
     */
    public function sendToUser(User $user, array $data, ?array $notification = null): int
    {
        $tokens = $user->pushTokens()->get();
        if ($tokens->isEmpty()) {
            return 0;
        }

        $accessToken = $this->fcm->fetchAccessToken();
        if ($accessToken === '') {
            return 0;
        }

        $project = config('services.fcm.project_id', 'parentguard-mock');
        $stringData = [];
        foreach ($data as $k => $v) {
            $stringData[(string) $k] = (string) ($v ?? '');
        }

        $sentCount = 0;

        foreach ($tokens as $pushToken) {
            $message = [
                'token' => $pushToken->fcm_token,
                'data' => $stringData,
                'android' => array_filter([
                    'priority' => 'HIGH',
                    'collapse_key' => $stringData['collapse_key'] ?? null,
                ]),
            ];

            if ($notification !== null) {
                $message['notification'] = $notification;
            }

            try {
                $res = Http::withToken($accessToken)
                    ->timeout(5)
                    ->post("https://fcm.googleapis.com/v1/projects/{$project}/messages:send", [
                        'message' => $message,
                    ]);

                if ($res->successful()) {
                    $sentCount++;
                    $pushToken->update(['last_used_at' => now()]);
                } else {
                    $errorStatus = (string) ($res->json('error.status') ?? '');
                    $errorCode = (string) ($res->json('error.details.0.errorCode') ?? '');

                    if ($res->status() === 404 || $errorCode === 'UNREGISTERED' || $errorStatus === 'NOT_FOUND') {
                        $pushToken->delete();
                    } else {
                        Log::warning('Parent FCM push failed', [
                            'user_id' => $user->id,
                            'token_id' => $pushToken->id,
                            'status' => $res->status(),
                            'body' => mb_substr($res->body(), 0, 300),
                        ]);
                    }
                }
            } catch (\Throwable $e) {
                Log::warning('Parent FCM push exception', [
                    'user_id' => $user->id,
                    'token_id' => $pushToken->id,
                    'error' => $e->getMessage(),
                ]);
            }
        }

        return $sentCount;
    }

    public function sendAlert(DeviceAlert $alert): int
    {
        $device = $alert->device;
        if (! $device) {
            return 0;
        }
        $parents = $device->allParents();
        if ($parents->isEmpty()) {
            return 0;
        }

        $deviceName = $device->name ?? 'HP Anak';
        $title = match ($alert->type) {
            'geofence_breach' => "Keluar Zona Aman: {$deviceName}",
            'pin_lockout' => "PIN Lockout: {$deviceName}",
            'tamper_detected' => "Percobaan Tamper: {$deviceName}",
            'unpair_attempted' => "Upaya Putus Akun: {$deviceName}",
            'decoy_login' => "Login Mode Umpan: {$deviceName}",
            'low_battery' => "Baterai Kritis: {$deviceName}",
            default => "Peringatan {$deviceName}",
        };

        $channel = in_array($alert->type, ['geofence_breach', 'pin_lockout', 'tamper_detected', 'unpair_attempted', 'decoy_login'], true)
            ? 'pg_alerts_critical'
            : 'pg_status';

        $sent = 0;
        foreach ($parents as $parent) {
            $sent += $this->sendToUser(
                $parent,
                [
                    'type' => 'device_alert',
                    'alert_type' => $alert->type,
                    'alert_id' => $alert->id,
                    'device_id' => $device->id,
                    'device_name' => $deviceName,
                    'title' => $title,
                    'body' => $alert->message,
                    'channel' => $channel,
                ],
                [
                    'title' => $title,
                    'body' => $alert->message,
                ],
            );
        }

        return $sent;
    }

    /**
     * Kirim data-only FCM agar HP orang tua selalu menampilkan tombol aksi cepat Setujui / Tolak.
     */
    public function sendTimeExtensionRequest(TimeExtensionRequest $request): int
    {
        $device = $request->device;
        if (! $device) {
            return 0;
        }
        $parents = $device->allParents();
        if ($parents->isEmpty()) {
            return 0;
        }

        $deviceName = $device->name ?? 'HP Anak';
        $appName = $request->app_name ?: $request->package_name;

        $sent = 0;
        foreach ($parents as $parent) {
            $sent += $this->sendToUser(
                $parent,
                [
                    'type' => 'time_extension_request',
                    'request_id' => $request->id,
                    'device_id' => $device->id,
                    'device_name' => $deviceName,
                    'package_name' => $request->package_name,
                    'app_name' => $appName,
                    'requested_minutes' => $request->requested_minutes,
                    'title' => "Permintaan Tambah Waktu (+{$request->requested_minutes} mnt)",
                    'body' => "{$deviceName} meminta tambahan {$request->requested_minutes} menit untuk {$appName}.",
                    'channel' => 'pg_requests',
                ],
                null,
            );
        }

        return $sent;
    }

    /**
     * Kirim push pesan chat baru dari anak ke HP orang tua dengan collapse_key per percakapan.
     */
    public function sendChatMessage(Device $device, Message $message): int
    {
        $parents = $device->allParents();
        if ($parents->isEmpty()) {
            return 0;
        }

        $deviceName = $device->name ?? 'HP Anak';
        $title = $message->type === ChatService::TYPE_TIME_REQUEST
            ? "Minta tambah waktu · {$deviceName}"
            : "Pesan dari {$deviceName}";
        $preview = mb_substr((string) $message->body, 0, 120);

        $sent = 0;
        foreach ($parents as $parent) {
            $sent += $this->sendToUser(
                $parent,
                [
                    'type' => 'chat_message',
                    'device_id' => $device->id,
                    'device_name' => $deviceName,
                    'message_id' => $message->id,
                    'msg_type' => $message->type,
                    'title' => $title,
                    'body' => $preview,
                    'collapse_key' => "chat_device_{$device->id}",
                ],
                [
                    'title' => $title,
                    'body' => $preview,
                ],
            );
        }

        return $sent;
    }
}
