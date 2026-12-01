<?php

namespace App\Services;

use App\Mail\PinLockoutAlertMail;
use App\Models\DeviceAlert;
use Illuminate\Support\Facades\Log;
use Illuminate\Support\Facades\Mail;
use Throwable;

class ExternalAlertService
{
    /**
     * Dispatch notifikasi eksternal (Email & FCM) untuk alert penting.
     *
     * @return array{email_sent: bool, parent_push_sent: bool}
     */
    public function dispatchAlert(DeviceAlert $alert): array
    {
        $result = [
            'email_sent' => false,
            'parent_push_sent' => false,
        ];

        $device = $alert->device;
        $parents = $device ? $device->allParents() : collect();

        if (config('services.external_alerts.email_enabled', true)) {
            foreach ($parents as $parent) {
                if (empty($parent->email)) {
                    continue;
                }
                try {
                    Mail::to($parent->email)->send(new PinLockoutAlertMail($alert));
                    $result['email_sent'] = true;
                } catch (Throwable $e) {
                    Log::error('Gagal mengirim email alert lockout: ' . $e->getMessage(), [
                        'alert_id' => $alert->id,
                        'user_id' => $parent->id,
                    ]);
                }
            }
        }

        $hasAnyPushToken = $parents->contains(fn ($p) => $p->pushTokens()->exists());
        if ($hasAnyPushToken) {
            try {
                $sent = app(ParentPushService::class)->sendAlert($alert);
                $result['parent_push_sent'] = $sent > 0;
            } catch (Throwable $e) {
                Log::error('Gagal mengirim FCM alert ke HP orang tua: ' . $e->getMessage(), [
                    'alert_id' => $alert->id,
                    'device_id' => $device?->id,
                ]);
            }
        }

        return $result;
    }
}
