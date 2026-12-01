<?php

namespace App\Http\Controllers;

use App\Models\AccountAuditLog;
use App\Models\AppRelease;
use App\Models\Device;
use App\Models\DeviceCommand;
use App\Models\DevicePairingCode;
use App\Models\TimeExtensionRequest;
use App\Services\AppReleaseNotificationService;
use App\Services\PairingCodeService;
use Filament\Actions\Action;
use Filament\Notifications\Notification;
use Illuminate\Http\Request;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Facades\Storage;

/** Endpoint yang dipanggil aplikasi di HP anak (auth: Bearer device token). */
class DeviceApiController extends Controller
{
    private function device(Request $r): Device
    {
        $token = $r->bearerToken();
        if (empty($token)) {
            $rawAuth = $r->server('HTTP_AUTHORIZATION') ?: $r->server('REDIRECT_HTTP_AUTHORIZATION') ?: '';
            if (stripos($rawAuth, 'Bearer ') === 0) {
                $token = substr($rawAuth, 7);
            }
        }
        if (empty($token)) {
            $token = $r->header('X-Device-Token');
        }
        $token = is_string($token) ? trim($token) : '';
        abort_if($token === '', 401, 'Device token diperlukan');

        $device = Device::where('token_hash', hash('sha256', $token))->first();
        abort_if(! $device, 401, 'Device token tidak valid');

        return $device;
    }

    public function ping(Request $r)
    {
        $d = $this->device($r);
        $update = ['last_seen_at' => now()];
        if ($r->filled('app_version_code') && is_numeric($r->input('app_version_code'))) {
            $update['app_version_code'] = (int) $r->input('app_version_code');
        }
        if ($r->filled('app_version_name') && is_string($r->input('app_version_name'))) {
            $update['app_version_name'] = substr(trim($r->input('app_version_name')), 0, 64);
        }
        $d->update($update);

        return response()->json([
            'status' => 'ok',
            'device_id' => $d->id,
            'device_name' => $d->name,
            'server_time' => now()->toIso8601String(),
            'last_seen_at' => $d->last_seen_at?->toIso8601String(),
        ]);
    }

    public function fcm(Request $r)
    {
        $d = $this->device($r);
        $d->update([
            'fcm_token' => $r->validate(['fcm_token' => 'required|string'])['fcm_token'],
            'fcm_last_error' => null,
            'fcm_checked_at' => now(),
            'last_seen_at' => now(),
        ]);
        return response()->noContent();
    }

    public function report(Request $r)
    {
        $d = $this->device($r);
        $data = $r->validate([
            'from' => 'required|integer',
            'to' => 'required|integer',
            'apps' => 'required|array',
            'locked' => 'array',
        ]);

        $d->reports()->create([
            'period_start' => now()->setTimestamp((int) ($data['from'] / 1000)),
            'period_end' => now()->setTimestamp((int) ($data['to'] / 1000)),
            'apps' => $data['apps'],
        ]);

        $reportedLocked = array_values(array_unique(array_filter(array_map('strval', $data['locked'] ?? []))));
        if ((int) $d->desired_version === 0 && empty($d->locked_packages) && !empty($reportedLocked)) {
            $d->bumpDesiredState(['locked_packages' => $reportedLocked]);
        } else {
            $d->update(['last_seen_at' => now()]);
        }

        return response()->noContent();
    }

    public function pair(Request $r)
    {
        if ($r->has('code')) {
            return $this->pairWithCode($r);
        }

        $d = $this->device($r);
        $data = $r->validate([
            'fcm_token' => 'nullable|string',
            'device_model' => 'nullable|string|max:100',
            'os_version' => 'nullable|string|max:50',
        ]);

        $updateData = ['last_seen_at' => now(), 'unpaired_at' => null];
        if (!empty($data['fcm_token'])) {
            $updateData['fcm_token'] = $data['fcm_token'];
            $updateData['fcm_last_error'] = null;
            $updateData['fcm_checked_at'] = now();
        }

        $d->update($updateData);
        $this->notifyDevicePaired($d);

        return response()->json([
            'status' => 'paired',
            'device_id' => $d->id,
            'device_name' => $d->name,
            'server_time' => now()->toIso8601String(),
        ]);
    }

    private function pairWithCode(Request $r)
    {
        $data = $r->validate([
            'code' => 'required|string|min:8|max:32',
            'fcm_token' => 'nullable|string',
            'device_model' => 'nullable|string|max:100',
            'os_version' => 'nullable|string|max:50',
            'device_info' => 'nullable|array',
        ]);

        $normalized = PairingCodeService::normalizeCode($data['code']);
        if (strlen($normalized) < 10) {
            return response()->json(['message' => 'Kode pairing tidak valid.'], 422);
        }

        $codeHash = hash('sha256', $normalized);

        $result = DB::transaction(function () use ($codeHash, $data) {
            $pairingCode = DevicePairingCode::where('code_hash', $codeHash)
                ->lockForUpdate()
                ->first();

            if (! $pairingCode) {
                return ['error' => 'Kode pairing tidak valid.', 'status' => 422];
            }

            if ($pairingCode->used_at !== null || $pairingCode->revoked_at !== null) {
                return ['error' => 'Kode pairing sudah digunakan atau dibatalkan.', 'status' => 422];
            }

            if ($pairingCode->expires_at->isPast()) {
                return ['error' => 'Kode pairing sudah kadaluarsa. Buat kode baru di web.', 'status' => 422];
            }

            $device = $pairingCode->device()->lockForUpdate()->first();
            if (! $device) {
                return ['error' => 'Perangkat tidak ditemukan.', 'status' => 404];
            }

            $plainToken = bin2hex(random_bytes(32));

            $pairingCode->update(['used_at' => now()]);

            $updateData = [
                'token_hash' => hash('sha256', $plainToken),
                'last_seen_at' => now(),
                'unpaired_at' => null,
            ];

            if (!empty($data['fcm_token'])) {
                $updateData['fcm_token'] = $data['fcm_token'];
                $updateData['fcm_last_error'] = null;
                $updateData['fcm_checked_at'] = now();
            }

            $device->update($updateData);

            return [
                'device' => $device,
                'token' => $plainToken,
            ];
        });

        if (isset($result['error'])) {
            return response()->json(['message' => $result['error']], $result['status']);
        }

        /** @var Device $d */
        $d = $result['device'];
        $this->notifyDevicePaired($d);

        return response()->json([
            'status' => 'paired',
            'device_id' => $d->id,
            'device_name' => $d->name,
            'device_token' => $result['token'],
            'server_time' => now()->toIso8601String(),
        ]);
    }

    private function notifyDevicePaired(Device $d): void
    {
        $parents = $d->allParents();
        if ($parents->isNotEmpty()) {
            Notification::make()
                ->title('HP Anak Berhasil Terhubung!')
                ->body("HP '{$d->name}' telah berhasil dipasangkan dan aktif terhubung ke ParentGuard.")
                ->success()
                ->icon('heroicon-o-check-badge')
                ->actions([
                    Action::make('view')
                        ->button()
                        ->label('Buka Dashboard')
                        ->url(url("/admin/devices/{$d->id}")),
                ])
                ->sendToDatabase($parents);
        }
    }

    public function alert(Request $r)
    {
        $d = $this->device($r);
        $data = $r->validate([
            'type' => 'required|string|max:50',
            'message' => 'required|string|max:255',
            'details' => 'nullable|array',
        ]);

        $alert = $d->alerts()->create([
            'type' => $data['type'],
            'message' => $data['message'],
            'details' => $data['details'] ?? null,
        ]);
        $d->update(['last_seen_at' => now()]);

        $parents = $d->allParents();
        if ($parents->isNotEmpty()) {
            $isLockout = ($alert->type === 'pin_lockout');
            $isTamper = in_array($alert->type, ['tamper_detected', 'unpair_attempted', 'decoy_login']);
            $isCritical = $isLockout || $isTamper;

            $title = match ($alert->type) {
                'pin_lockout' => 'Peringatan Keamanan: PIN Lockout!',
                'tamper_detected' => 'Peringatan Keamanan: Percobaan Tamper/Perusakan!',
                'unpair_attempted' => 'Peringatan Keamanan: Upaya Pemutusan Akun Tanpa Izin!',
                'decoy_login' => 'Peringatan Keamanan: Login Mode Umpan (Decoy)!',
                default => 'Peringatan HP Anak: ' . ucfirst(str_replace('_', ' ', $alert->type)),
            };

            Notification::make()
                ->title($title)
                ->body("HP Anak '{$d->name}': {$alert->message}")
                ->color($isCritical ? 'danger' : 'warning')
                ->icon($isCritical ? 'heroicon-o-shield-exclamation' : 'heroicon-o-bell-alert')
                ->actions([
                    Action::make('view')
                        ->button()
                        ->label('Lihat Detail HP')
                        ->url(url("/admin/devices/{$d->id}")),
                ])
                ->sendToDatabase($parents);

            if ($isCritical) {
                app(\App\Services\ExternalAlertService::class)->dispatchAlert($alert);
            }
        }

        return response()->json([
            'id' => $alert->id,
            'status' => 'alert_logged',
        ], 201);
    }

    public function battery(Request $r)
    {
        $d = $this->device($r);
        $data = $r->validate([
            'battery_level' => 'required|integer|between:0,100',
            'is_charging' => 'required|boolean',
            'network_type' => 'nullable|string|max:32',
            'network_detail' => 'nullable|string|max:100',
            'permission_health' => 'nullable|array',
            'permission_health.device_owner' => 'boolean',
            'permission_health.usage_stats' => 'boolean',
            'permission_health.location' => 'boolean',
            'permission_health.battery_optimization' => 'boolean',
            'permission_health.always_on_vpn' => 'boolean',
        ]);

        $update = [
            'battery_level' => $data['battery_level'],
            'is_charging' => $data['is_charging'],
            'battery_updated_at' => now(),
            'last_seen_at' => now(),
        ];
        if (! empty($data['network_type'])) {
            $update['network_type'] = $data['network_type'];
        }
        if (array_key_exists('network_detail', $data)) {
            $update['network_detail'] = $data['network_detail'] ? substr(trim((string) $data['network_detail']), 0, 100) : null;
        }
        if (isset($data['permission_health']) && is_array($data['permission_health'])) {
            $ph = $data['permission_health'];
            $update['permission_health'] = [
                'device_owner' => (bool) ($ph['device_owner'] ?? false),
                'usage_stats' => (bool) ($ph['usage_stats'] ?? false),
                'location' => (bool) ($ph['location'] ?? false),
                'battery_optimization' => (bool) ($ph['battery_optimization'] ?? false),
                'always_on_vpn' => (bool) ($ph['always_on_vpn'] ?? false),
            ];
            $update['permission_health_updated_at'] = now();
        }
        $d->update($update);

        $alertTriggered = false;
        // Baterai kritis (<15%) dan tidak sedang diisi daya
        if ($data['battery_level'] <= 15 && !$data['is_charging']) {
            $recentAlert = $d->alerts()
                ->where('type', 'low_battery')
                ->where('created_at', '>=', now()->subMinutes(30))
                ->latest()
                ->first();

            if (!$recentAlert) {
                $alertMsg = "Baterai HP anak kritis ({$data['battery_level']}%) dan tidak sedang diisi daya.";
                $alert = $d->alerts()->create([
                    'type' => 'low_battery',
                    'message' => $alertMsg,
                    'details' => [
                        'battery_level' => $data['battery_level'],
                        'is_charging' => false,
                    ],
                ]);

                $parents = $d->allParents();
                if ($parents->isNotEmpty()) {
                    Notification::make()
                        ->title('Peringatan Baterai Kritis!')
                        ->body("HP Anak '{$d->name}': {$alertMsg}")
                        ->color('danger')
                        ->icon('heroicon-o-battery-0')
                        ->actions([
                            Action::make('view')
                                ->button()
                                ->label('Lihat Detail HP')
                                ->url(url("/admin/devices/{$d->id}")),
                        ])
                        ->sendToDatabase($parents);

                    app(\App\Services\ExternalAlertService::class)->dispatchAlert($alert);
                }
                $alertTriggered = true;
            }
        }

        return response()->json([
            'status' => 'battery_recorded',
            'battery_level' => $data['battery_level'],
            'is_charging' => $data['is_charging'],
            'alert_triggered' => $alertTriggered,
        ]);
    }

    public function location(Request $r)
    {
        $d = $this->device($r);
        $data = $r->validate([
            'latitude' => 'required|numeric|between:-90,90',
            'longitude' => 'required|numeric|between:-180,180',
            'accuracy' => 'nullable|numeric|min:0',
            'provider' => 'nullable|string|max:50',
            'recorded_at' => 'nullable|integer',
        ]);

        $recordedAt = !empty($data['recorded_at'])
            ? now()->setTimestamp((int) ($data['recorded_at'] / 1000))
            : now();

        $loc = $d->locations()->create([
            'latitude' => $data['latitude'],
            'longitude' => $data['longitude'],
            'accuracy' => $data['accuracy'] ?? null,
            'provider' => $data['provider'] ?? null,
            'recorded_at' => $recordedAt,
        ]);

        $d->update(['last_seen_at' => now()]);

        // Evaluasi Geofencing jika ada geofence aktif
        $activeGeofences = $d->geofences()->where('is_active', true)->get();
        $isInside = true;
        if ($activeGeofences->isNotEmpty()) {
            $isInside = false;
            $closest = null;
            $minDist = PHP_FLOAT_MAX;

            foreach ($activeGeofences as $gf) {
                $dist = $gf->distanceTo($loc->latitude, $loc->longitude);
                if ($dist <= $gf->radius_meters) {
                    $isInside = true;
                    break;
                }
                if ($dist < $minDist) {
                    $minDist = $dist;
                    $closest = $gf;
                }
            }

            if (!$isInside && $closest) {
                // Throttling 30 menit agar tidak spamming alert berulang
                $hasRecentAlert = $d->alerts()
                    ->where('type', 'geofence_breach')
                    ->where('created_at', '>=', now()->subMinutes(30))
                    ->exists();

                if (!$hasRecentAlert) {
                    $distMeters = round($minDist);
                    $alertMsg = "HP Anak di luar perimeter zona aman! Jarak terdekat: {$distMeters}m dari {$closest->name} (radius {$closest->radius_meters}m).";
                    $alert = $d->alerts()->create([
                        'type' => 'geofence_breach',
                        'message' => $alertMsg,
                        'details' => [
                            'latitude' => $loc->latitude,
                            'longitude' => $loc->longitude,
                            'closest_geofence' => $closest->name,
                            'distance_meters' => $distMeters,
                        ],
                    ]);

                    $parents = $d->allParents();
                    if ($parents->isNotEmpty()) {
                        Notification::make()
                            ->title('Peringatan Geofencing: Keluar Zona Aman!')
                            ->body("HP Anak '{$d->name}': {$alertMsg}")
                            ->color('danger')
                            ->icon('heroicon-o-map-pin')
                            ->actions([
                                Action::make('view')
                                    ->button()
                                    ->label('Lihat Peta')
                                    ->url(url("/admin/devices/{$d->id}")),
                            ])
                            ->sendToDatabase($parents);

                        app(\App\Services\ExternalAlertService::class)->dispatchAlert($alert);
                    }
                }
            }
        }

        return response()->json([
            'status' => 'location_recorded',
            'id' => $loc->id,
            'in_geofence' => $isInside,
        ], 201);
    }

    public function geofences(Request $r)
    {
        $d = $this->device($r);
        $geofences = $d->geofences()
            ->where('is_active', true)
            ->get(['id', 'name', 'latitude', 'longitude', 'radius_meters']);

        $d->update(['last_seen_at' => now()]);

        return response()->json([
            'geofences' => $geofences,
        ]);
    }

    public function downtimes(Request $r)
    {
        $d = $this->device($r);
        $downtimes = $d->downtimes()
            ->where('is_active', true)
            ->get(['id', 'name', 'start_time', 'end_time', 'days_of_week', 'blocked_packages']);

        $d->update(['last_seen_at' => now()]);

        return response()->json([
            'downtimes' => $downtimes,
        ]);
    }

    public function timeLimits(Request $r)
    {
        $d = $this->device($r);
        $locked = $d->effectiveDesiredState()['locked_packages'];
        $limits = $d->timeLimits()
            ->where('is_active', true)
            ->when(! empty($locked), fn ($q) => $q->whereNotIn('package_name', $locked))
            ->get(['package_name', 'daily_limit_minutes', 'weekend_limit_minutes']);

        $d->update(['last_seen_at' => now()]);

        $bonusMinutes = $d->effectiveBonusMinutesToday();

        return response()->json([
            'rules' => $limits,
            'bonus_minutes_today' => $bonusMinutes,
            'bonus_date' => $bonusMinutes > 0 ? now()->toDateString() : null,
        ]);
    }

    public function reportTimeLimitUsage(Request $r)
    {
        $d = $this->device($r);
        $data = $r->validate([
            'usage' => 'required|array',
            'usage.*.package_name' => 'required|string|max:255',
            'usage.*.used_seconds' => 'required|integer|min:0',
        ]);

        $now = now();
        foreach ($data['usage'] as $entry) {
            $d->timeLimits()
                ->where('package_name', $entry['package_name'])
                ->update([
                    'used_seconds_today' => (int) $entry['used_seconds'],
                    'usage_updated_at' => $now,
                ]);
        }
        $d->update(['last_seen_at' => $now]);

        return response()->noContent();
    }

    public function dns(Request $r)
    {
        $d = $this->device($r);
        $d->update(['last_seen_at' => now()]);

        return response()->json([
            'dns_mode' => $d->dns_mode ?? 'opportunistic',
            'dns_host' => $d->dns_host,
        ]);
    }

    public function installedApps(Request $r)
    {
        $d = $this->device($r);
        $data = $r->validate([
            'apps' => 'required|array',
            'apps.*.package' => 'required|string|max:255',
            'apps.*.name' => 'required|string|max:255',
        ]);

        $d->update([
            'installed_apps' => $data['apps'],
            'last_seen_at' => now(),
        ]);

        return response()->noContent();
    }

    public function state(Request $r)
    {
        $d = $this->device($r);
        $d->update(['last_seen_at' => now()]);

        return response()->json([
            'desired_version' => (int) $d->desired_version,
            'desired_state' => $d->effectiveDesiredState(),
        ]);
    }

    public function syncState(Request $r)
    {
        $d = $this->device($r);
        $data = $r->validate([
            'applied_version' => 'nullable|integer|min:0',
            'source' => 'nullable|in:sync,device_local,initial_import',
            'applied_state' => 'required|array',
            'applied_state.locked_packages' => 'nullable|array',
            'applied_state.usb_debugging_locked' => 'nullable|boolean',
            'applied_state.web_filter' => 'nullable|array',
            'local_locked_packages' => 'nullable|array',
            'app_version_code' => 'nullable|integer|min:1',
            'app_version_name' => 'nullable|string|max:64',
        ]);

        if (!empty($data['app_version_code']) || !empty($data['app_version_name'])) {
            $incomingCode = !empty($data['app_version_code']) ? (int) $data['app_version_code'] : null;
            $fill = array_filter([
                'app_version_code' => $incomingCode,
                'app_version_name' => $data['app_version_name'] ?? null,
            ], fn ($v) => $v !== null);

            if ($incomingCode !== null && in_array($d->ota_status, ['downloading', 'downloaded', 'installing'], true)) {
                $latestStableCode = (int) (AppRelease::where('channel', 'stable')->max('version_code') ?? 0);
                if ($incomingCode > (int) $d->app_version_code || ($latestStableCode > 0 && $incomingCode >= $latestStableCode)) {
                    $fill['ota_status'] = 'installed';
                    $fill['ota_message'] = 'Pembaruan selesai';
                    $fill['ota_updated_at'] = now();
                }
            }

            $d->forceFill($fill)->save();
        }

        $appliedState = $data['applied_state'];
        $localLocked = $data['local_locked_packages']
            ?? ($appliedState['locked_packages'] ?? null);

        $result = $d->reconcileDeviceSync(
            $appliedState,
            (int) ($data['applied_version'] ?? 0),
            $data['source'] ?? 'sync',
            $localLocked
        );

        return response()->json($result);
    }

    public function commands(Request $r)
    {
        $d = $this->device($r);
        $d->update(['last_seen_at' => now()]);

        $pending = $d->commands()
            ->whereNull('executed_at')
            ->whereNull('failed_at')
            ->orderBy('id')
            ->limit(20)
            ->get();

        $now = now();
        $queuedIds = $pending->where('status', 'queued')->pluck('id');
        if ($queuedIds->isNotEmpty()) {
            DeviceCommand::whereIn('id', $queuedIds)->update([
                'status' => 'sent',
                'sent_at' => $now,
            ]);
        }

        $commands = $pending->map(function (DeviceCommand $cmd) {
            return array_merge(
                ['id' => $cmd->id, 'cmd' => $cmd->command],
                $cmd->payload ?? []
            );
        })->values();

        return response()->json([
            'commands' => $commands,
        ]);
    }

    public function ackCommand(Request $r, DeviceCommand $command)
    {
        $d = $this->device($r);
        abort_if($command->device_id !== $d->id, 403, 'Perintah bukan milik perangkat ini');

        $data = $r->validate([
            'status' => 'nullable|in:executed,failed',
            'error_message' => 'nullable|string|max:255',
        ]);

        $status = $data['status'] ?? 'executed';
        $now = now();

        if ($status === 'failed') {
            $command->update([
                'status' => 'failed',
                'sent_at' => $command->sent_at ?? $now,
                'failed_at' => $now,
                'error_message' => $data['error_message'] ?? 'Eksekusi perintah gagal di perangkat',
            ]);
        } else {
            $command->update([
                'status' => 'executed',
                'sent_at' => $command->sent_at ?? $now,
                'executed_at' => $command->executed_at ?? $now,
                'error_message' => null,
            ]);
        }

        $d->update(['last_seen_at' => $now]);

        if ($command->command === 'uninstall_app' && $d->user_id) {
            AccountAuditLog::create([
                'user_id' => $d->user_id,
                'action' => 'remote_uninstall_result',
                'metadata' => [
                    'device_id' => $d->id,
                    'command_id' => $command->id,
                    'package' => $command->payload['package'] ?? null,
                    'status' => $status,
                    'error_message' => $status === 'failed' ? ($data['error_message'] ?? 'Gagal uninstall') : null,
                ],
                'created_at' => $now,
            ]);
        }

        return response()->noContent();
    }

    public function latestAppRelease(Request $r)
    {
        $d = $this->device($r);
        $channel = in_array($r->query('channel'), ['stable', 'beta'], true)
            ? (string) $r->query('channel')
            : 'stable';

        $update = ['last_seen_at' => now()];
        if ($r->filled('current_version_code') && is_numeric($r->query('current_version_code'))) {
            $update['app_version_code'] = (int) $r->query('current_version_code');
        }
        if ($r->filled('current_version_name') && is_string($r->query('current_version_name'))) {
            $update['app_version_name'] = substr(trim((string) $r->query('current_version_name')), 0, 64);
        }
        $d->update($update);

        $release = AppRelease::where('app_type', 'child')
            ->where('channel', $channel)
            ->orderByDesc('version_code')
            ->first();

        if (! $release) {
            return response()->json([
                'available' => false,
                'latest' => null,
            ]);
        }

        return response()->json([
            'available' => true,
            'id' => $release->id,
            'version_code' => $release->version_code,
            'version_name' => $release->version_name,
            'sha256' => $release->sha256,
            'size' => $release->size,
            'channel' => $release->channel,
            'mandatory' => $release->mandatory,
            'notes' => $release->notes,
            'download_url' => url('/api/device/app/download/' . $release->id),
            'created_at' => $release->created_at?->toIso8601String(),
        ]);
    }

    public function downloadAppRelease(Request $r, AppRelease $release)
    {
        $d = $this->device($r);
        $d->update(['last_seen_at' => now()]);

        abort_if(! Storage::disk('local')->exists($release->file_path), 404, 'File rilis tidak ditemukan');

        return Storage::disk('local')->download(
            $release->file_path,
            "parentguard-{$release->version_name}.apk",
            ['Content-Type' => 'application/vnd.android.package-archive']
        );
    }

    public function reportAppStatus(Request $r)
    {
        $d = $this->device($r);
        $data = $r->validate([
            'status' => 'required|in:up_to_date,downloading,downloaded,installing,installed,failed',
            'version_code' => 'nullable|integer|min:1',
            'version_name' => 'nullable|string|max:64',
            'message' => 'nullable|string|max:255',
        ]);

        $now = now();
        $update = [
            'ota_status' => $data['status'],
            'ota_message' => $data['message'] ?? null,
            'ota_updated_at' => $now,
            'last_seen_at' => $now,
        ];

        if (in_array($data['status'], ['installed', 'up_to_date'], true)) {
            if (! empty($data['version_code'])) {
                $update['app_version_code'] = (int) $data['version_code'];
            }
            if (! empty($data['version_name'])) {
                $update['app_version_name'] = $data['version_name'];
            }
        }

        $d->update($update);

        return response()->noContent();
    }

    public function deployAppRelease(Request $r)
    {
        $configuredToken = (string) config('services.deploy.token', '');
        $providedToken = (string) ($r->header('X-Deploy-Token') ?: $r->bearerToken() ?: '');
        abort_if($configuredToken === '' || ! hash_equals($configuredToken, $providedToken), 403, 'Deploy token tidak valid');

        $data = $r->validate([
            'apk' => 'required|file|max:102400',
            'app_type' => 'nullable|in:child,admin',
            'version_code' => 'required|integer|min:1',
            'version_name' => 'required|string|max:64',
            'sha256' => 'nullable|string|size:64',
            'notes' => 'nullable|string|max:5000',
            'channel' => 'nullable|in:stable,beta',
            'mandatory' => 'nullable|boolean',
        ]);

        $file = $r->file('apk');
        $actualSha = strtolower(hash_file('sha256', $file->getRealPath()));
        if (! empty($data['sha256']) && strtolower($data['sha256']) !== $actualSha) {
            abort(422, 'SHA-256 APK tidak cocok');
        }

        $appType = $data['app_type'] ?? 'child';
        $channel = $data['channel'] ?? 'stable';
        $prefix = $appType === 'admin' ? 'parentguard-admin' : 'parentguard';
        $filename = sprintf('%s-v%s-%d-%s.apk', $prefix, preg_replace('/[^A-Za-z0-9._-]/', '_', $data['version_name']), (int) $data['version_code'], substr($actualSha, 0, 8));
        $path = $file->storeAs('app-releases', $filename, 'local');

        $release = AppRelease::create([
            'app_type' => $appType,
            'version_code' => (int) $data['version_code'],
            'version_name' => $data['version_name'],
            'sha256' => $actualSha,
            'size' => $file->getSize(),
            'file_path' => $path,
            'notes' => $data['notes'] ?? null,
            'channel' => $channel,
            'mandatory' => (bool) ($data['mandatory'] ?? false),
        ]);

        if ($appType === 'child') {
            $notified = app(AppReleaseNotificationService::class)->notifyParents($release);
        } else {
            $push = app(\App\Services\ParentPushService::class);
            $notified = 0;
            foreach (\App\Models\User::whereHas('pushTokens')->get() as $user) {
                $notified += $push->sendToUser(
                    $user,
                    [
                        'type' => 'admin_app_update',
                        'version_code' => (string) $release->version_code,
                        'version_name' => (string) $release->version_name,
                        'title' => "Update ParentGuard Admin v{$release->version_name}",
                        'body' => 'Ketuk untuk mengunduh dan memasang pembaruan aplikasi.',
                    ],
                    [
                        'title' => "Update ParentGuard Admin v{$release->version_name}",
                        'body' => 'Ketuk untuk mengunduh dan memasang pembaruan aplikasi.',
                    ],
                );
            }
        }

        return response()->json([
            'id' => $release->id,
            'version_code' => $release->version_code,
            'version_name' => $release->version_name,
            'sha256' => $release->sha256,
            'size' => $release->size,
            'channel' => $release->channel,
            'notified' => $notified,
        ], 201);
    }

    public function requestTimeExtension(Request $r)
    {
        $d = $this->device($r);
        $data = $r->validate([
            'package_name' => 'required|string|max:255',
            'app_name' => 'nullable|string|max:255',
            'requested_minutes' => 'nullable|integer|min:5|max:120',
        ]);

        $pkg = trim($data['package_name']);
        $minutes = (int) ($data['requested_minutes'] ?? 15);
        $appName = trim((string) ($data['app_name'] ?? '')) ?: $pkg;

        $existing = $d->timeExtensionRequests()
            ->where('package_name', $pkg)
            ->where('status', 'pending')
            ->where('created_at', '>=', now()->subMinutes(10))
            ->latest('id')
            ->first();

        if ($existing) {
            return response()->json([
                'id' => $existing->id,
                'status' => $existing->status,
                'duplicate' => true,
            ], 200);
        }

        $req = $d->timeExtensionRequests()->create([
            'package_name' => $pkg,
            'app_name' => $appName,
            'requested_minutes' => $minutes,
            'status' => 'pending',
        ]);

        $parents = $d->allParents();
        if ($parents->isNotEmpty()) {
            Notification::make()
                ->title("Permintaan Tambah Waktu (+{$minutes} mnt)")
                ->body("{$d->name} meminta tambahan {$minutes} menit untuk {$appName}.")
                ->info()
                ->icon('heroicon-o-clock')
                ->actions([
                    Action::make('review')
                        ->button()
                        ->label('Tinjau')
                        ->url(url("/admin/devices/{$d->id}")),
                ])
                ->sendToDatabase($parents);

            app(\App\Services\ParentPushService::class)->sendTimeExtensionRequest($req);
        }

        return response()->json([
            'id' => $req->id,
            'status' => $req->status,
        ], 201);
    }
}
