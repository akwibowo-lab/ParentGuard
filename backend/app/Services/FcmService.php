<?php

namespace App\Services;

use App\Models\Device;
use App\Models\DeviceCommand;
use Illuminate\Support\Facades\Http;
use Illuminate\Support\Facades\Log;

class FcmService
{
    private string $lastChannel = 'none';
    private ?string $lastReason = null;

    public function lastDeliveryChannel(): string
    {
        return $this->lastChannel;
    }

    public function lastDeliveryReason(): ?string
    {
        return $this->lastReason;
    }

    /**
     * Status nyata FCM perangkat untuk ditampilkan di UI web.
     *
     * @return array{active: bool, label: string, detail: string}
     */
    public static function realStatus(Device $device): array
    {
        if (empty($device->fcm_token)) {
            return [
                'active' => false,
                'label' => 'Menunggu token HP',
                'detail' => 'HP belum mengirim token FCM. Buka aplikasi ParentGuard di HP anak.',
            ];
        }

        if (!empty($device->fcm_last_error)) {
            return [
                'active' => false,
                'label' => 'FCM bermasalah',
                'detail' => $device->fcm_last_error,
            ];
        }

        return [
            'active' => true,
            'label' => 'FCM aktif',
            'detail' => 'Token terdaftar, perintah dikirim instan.',
        ];
    }

    /**
     * Kirim data payload ke perangkat melalui FCM HTTP v1 dan/atau antrean HTTPS polling.
     */
    public function sendToDevice(Device $device, array $data): bool
    {
        $this->lastChannel = 'none';
        $this->lastReason = null;
        $stringData = array_map('strval', $data);
        $sentViaFcm = false;

        $command = null;
        if ($device->exists && !empty($stringData['cmd']) && is_null($device->unpaired_at)) {
            $command = DeviceCommand::create([
                'device_id' => $device->id,
                'command' => $stringData['cmd'],
                'payload' => $stringData,
                'dispatched_via_fcm' => false,
                'status' => 'queued',
                'executed_at' => null,
            ]);
            $stringData['command_id'] = (string) $command->id;
        }

        if (!empty($device->fcm_token)) {
            $project = config('services.fcm.project_id', 'parentguard-mock');
            $token = $this->accessToken();

            if ($token === '') {
                $this->lastReason = 'Gagal mengambil access token FCM (periksa service account)';
                if ($device->exists) {
                    $device->update(['fcm_last_error' => $this->lastReason, 'fcm_checked_at' => now()]);
                }
            } else {
                try {
                    $res = Http::withToken($token)
                        ->post("https://fcm.googleapis.com/v1/projects/{$project}/messages:send", [
                            'message' => [
                                'token' => $device->fcm_token,
                                'data' => $stringData,
                                'android' => ['priority' => 'HIGH'],
                            ],
                        ]);

                    $sentViaFcm = $res->successful();
                    if ($sentViaFcm) {
                        if ($device->exists) {
                            $device->update(['fcm_last_error' => null, 'fcm_checked_at' => now()]);
                        }
                        if ($command) {
                            $command->update([
                                'dispatched_via_fcm' => true,
                                'status' => 'sent',
                                'sent_at' => now(),
                            ]);
                        }
                    } else {
                        $errMsg = $res->json('error.message') ?? ("HTTP {$res->status()}");
                        $this->lastReason = "FCM ditolak ({$errMsg})";
                        Log::warning('FCM send failed', [
                            'device_id' => $device->id,
                            'status' => $res->status(),
                            'body' => mb_substr($res->body(), 0, 500),
                        ]);
                        if ($device->exists) {
                            $device->update([
                                'fcm_last_error' => mb_substr($this->lastReason, 0, 250),
                                'fcm_checked_at' => now(),
                            ]);
                        }
                    }
                } catch (\Throwable $e) {
                    $this->lastReason = 'Koneksi FCM gagal: ' . mb_substr($e->getMessage(), 0, 180);
                    Log::warning('FCM send exception', ['device_id' => $device->id, 'error' => $e->getMessage()]);
                    if ($device->exists) {
                        $device->update([
                            'fcm_last_error' => mb_substr($this->lastReason, 0, 250),
                            'fcm_checked_at' => now(),
                        ]);
                    }
                }
            }
        } else {
            $this->lastReason = 'Token FCM belum terdaftar di HP anak';
        }

        if ($sentViaFcm) {
            $this->lastChannel = 'fcm';
            return true;
        }

        if ($command !== null) {
            $this->lastChannel = 'queue';
            return true;
        }

        return false;
    }

    public function lockDevice(Device $device): bool
    {
        $device->bumpDesiredState(['device_locked' => true]);
        return $this->sendToDevice($device, ['cmd' => 'lock_device']);
    }

    public function unlockDevice(Device $device): bool
    {
        $device->bumpDesiredState(['device_locked' => false]);
        return $this->sendToDevice($device, ['cmd' => 'unlock_device']);
    }

    public function locateNow(Device $device): bool
    {
        return $this->sendToDevice($device, ['cmd' => 'locate_now']);
    }

    public function ringBeacon(Device $device): bool
    {
        return $this->sendToDevice($device, ['cmd' => 'ring_beacon']);
    }

    public function syncRules(Device $device): bool
    {
        return $this->sendToDevice($device, ['cmd' => 'sync_rules']);
    }

    public function setUsbDebugging(Device $device, bool $locked = true): bool
    {
        return $this->sendToDevice($device, [
            'cmd' => 'set_usb_debugging',
            'locked' => $locked ? '1' : '0',
        ]);
    }

    public function reportNow(Device $device): bool
    {
        return $this->sendToDevice($device, ['cmd' => 'report_now']);
    }

    public function lockApp(Device $device, string $package): bool
    {
        $locked = $device->effectiveDesiredState()['locked_packages'];
        if (!in_array($package, $locked, true)) {
            $locked[] = $package;
            $device->bumpDesiredState(['locked_packages' => $locked]);
        }

        return $this->sendToDevice($device, [
            'cmd' => 'lock_app',
            'package' => $package,
        ]);
    }

    public function unlockApp(Device $device, string $package): bool
    {
        $locked = $device->effectiveDesiredState()['locked_packages'];
        $locked = array_values(array_filter($locked, fn($p) => $p !== $package));
        $device->bumpDesiredState(['locked_packages' => $locked]);

        return $this->sendToDevice($device, [
            'cmd' => 'unlock_app',
            'package' => $package,
        ]);
    }

    public function hideApp(Device $device, string $package): bool
    {
        return $this->sendToDevice($device, [
            'cmd' => 'hide_app',
            'package' => $package,
        ]);
    }

    public function uninstallApp(Device $device, string $package): bool
    {
        $clean = trim($package);
        $protected = [
            'id.parentguard',
            'com.android.settings',
            'com.android.systemui',
            'com.android.phone',
            'com.android.server.telecom',
            'com.google.android.dialer',
            'com.samsung.android.dialer',
            'com.samsung.android.incallui',
        ];
        if ($clean === '' || in_array($clean, $protected, true)) {
            return false;
        }

        return $this->sendToDevice($device, [
            'cmd' => 'uninstall_app',
            'package' => $clean,
        ]);
    }

    public function setDns(Device $device, string $mode, ?string $host = null): bool
    {
        $device->update([
            'dns_mode' => $mode,
            'dns_host' => $host,
        ]);

        return $this->sendToDevice($device, [
            'cmd' => 'set_dns',
            'dns_mode' => $mode,
            'dns_host' => $host ?? '',
        ]);
    }

    public function endSchoolTime(Device $device): bool
    {
        return $this->sendToDevice($device, [
            'cmd' => 'end_school_time',
        ]);
    }

    /**
     * Kirim data message chat ke HP anak dengan collapse_key per percakapan (tanpa membuat DeviceCommand).
     */
    public function sendChatPush(Device $device, \App\Models\Message $message): bool
    {
        if (empty($device->fcm_token) || ! is_null($device->unpaired_at)) {
            return false;
        }

        $token = $this->accessToken();
        if ($token === '') {
            return false;
        }

        $project = config('services.fcm.project_id', 'parentguard-mock');

        try {
            $res = Http::withToken($token)
                ->timeout(5)
                ->post("https://fcm.googleapis.com/v1/projects/{$project}/messages:send", [
                    'message' => [
                        'token' => $device->fcm_token,
                        'data' => [
                            'cmd' => 'chat_message',
                            'message_id' => (string) $message->id,
                            'sender' => (string) $message->sender,
                            'msg_type' => (string) $message->type,
                            'preview' => mb_substr((string) $message->body, 0, 120),
                        ],
                        'android' => [
                            'priority' => 'HIGH',
                            'collapse_key' => "chat_device_{$device->id}",
                        ],
                    ],
                ]);

            return $res->successful();
        } catch (\Throwable $e) {
            Log::warning('FCM chat push failed', ['device_id' => $device->id, 'error' => $e->getMessage()]);
            return false;
        }
    }

    public function fetchAccessToken(): string
    {
        return $this->accessToken();
    }

    protected function accessToken(): string
    {
        if (app()->runningUnitTests()) {
            return 'mock-access-token';
        }

        $serviceAccountPath = (string) config('services.fcm.service_account_path', storage_path('app/firebase-service-account.json'));
        if (!file_exists($serviceAccountPath)) {
            if ($serviceAccountPath !== '' && file_exists(base_path($serviceAccountPath))) {
                $serviceAccountPath = base_path($serviceAccountPath);
            } elseif (file_exists(storage_path('app/firebase-service-account.json'))) {
                $serviceAccountPath = storage_path('app/firebase-service-account.json');
            } else {
                return app()->runningUnitTests() ? 'mock-access-token' : '';
            }
        }

        if (!class_exists(\Google\Client::class)) {
            return app()->runningUnitTests() ? 'mock-access-token' : '';
        }

        $client = new \Google\Client();
        $client->setAuthConfig($serviceAccountPath);
        $client->addScope('https://www.googleapis.com/auth/firebase.messaging');
        $token = $client->fetchAccessTokenWithAssertion();
        return $token['access_token'] ?? '';
    }
}

