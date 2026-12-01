<?php

namespace App\Http\Controllers;

use App\Filament\Resources\Devices\Pages\ManageWebFilter;
use App\Models\AccountAuditLog;
use App\Models\AppRelease;
use Illuminate\Support\Facades\Storage;
use App\Models\Device;
use App\Models\DeviceDowntime;
use App\Models\DeviceGeofence;
use App\Models\DeviceTimeLimit;
use App\Models\ParentAuditLog;
use App\Models\TimeExtensionRequest;
use App\Services\AppPolicyService;
use App\Services\FcmService;
use App\Services\PairingCodeService;
use Illuminate\Http\Request;
use Illuminate\Support\Str;

/** Endpoint untuk dashboard & aplikasi Android orang tua (auth: sanctum + lolos 2FA). */
class ParentCommandController extends Controller
{
    public function __construct(
        private readonly FcmService $fcm,
    ) {}

    /** Daftar perangkat milik orang tua atau yang dibagikan sebagai co-parent. */
    public function index(Request $r)
    {
        $user = $r->user();
        $devices = $user
            ->accessibleDevices()
            ->withCount([
                'timeExtensionRequests as pending_extensions_count' => fn ($q) => $q->where('status', 'pending'),
                'alerts as recent_alerts_count' => fn ($q) => $q
                    ->where('created_at', '>=', now()->subDays(7))
                    ->whereNull('read_at'),
                'messages as unread_chat_count' => fn ($q) => $q
                    ->where('sender', 'child')
                    ->where('created_at', '>=', now()->subDays(30))
                    ->whereNull('read_at'),
            ])
            ->latest()
            ->get();

        return $devices->map(function (Device $device) use ($user) {
            $arr = $device->toArray();
            $arr['is_owner'] = $device->isOwnedBy($user);
            $arr['network_label'] = $device->networkLabel();
            $arr['fcm_status'] = FcmService::realStatus($device);
            $arr['device_locked'] = (bool) ($device->effectiveDesiredState()['device_locked'] ?? false);
            $arr['in_sync'] = (int) $device->applied_version >= (int) $device->desired_version;
            return $arr;
        });
    }

    /** Detail lengkap satu perangkat anak. */
    public function show(Request $r, Device $device)
    {
        abort_unless($device->isAccessibleBy($r->user()), 403);

        $latestLocation = $device->locations()->latest('recorded_at')->first();
        $recentCommands = $device->commands()->latest('id')->limit(5)->get();
        $pendingExtensions = $device->timeExtensionRequests()
            ->where('status', 'pending')
            ->latest('id')
            ->get();

        return response()->json([
            'device' => array_merge($device->toArray(), [
                'is_owner' => $device->isOwnedBy($r->user()),
                'network_label' => $device->networkLabel(),
                'fcm_status' => FcmService::realStatus($device),
                'desired_state' => $device->effectiveDesiredState(),
                'in_sync' => (int) $device->applied_version >= (int) $device->desired_version,
                'bonus_minutes_today' => $device->effectiveBonusMinutesToday(),
                'bonus_date' => $device->effectiveBonusMinutesToday() > 0 ? now()->toDateString() : null,
            ]),
            'counts' => [
                'time_limits_active' => $device->timeLimits()->where('is_active', true)->count(),
                'downtimes_active' => $device->downtimes()->where('is_active', true)->count(),
                'locked_packages' => count($device->effectiveDesiredState()['locked_packages']),
                'geofences_active' => $device->geofences()->where('is_active', true)->count(),
                'alerts_7d' => $device->alerts()
                    ->where('created_at', '>=', now()->subDays(7))
                    ->whereNull('read_at')
                    ->count(),
                'pending_extensions' => $pendingExtensions->count(),
                'unread_chat' => $device->messages()
                    ->where('sender', 'child')
                    ->where('created_at', '>=', now()->subDays(30))
                    ->whereNull('read_at')
                    ->count(),
            ],
            'latest_location' => $latestLocation,
            'recent_commands' => $recentCommands,
            'pending_extensions' => $pendingExtensions,
        ]);
    }

    /** Daftarkan perangkat anak baru, hasilkan token acak, simpan sha256 ke DB. */
    public function store(Request $r)
    {
        $data = $r->validate([
            'name' => 'required|string|max:255',
        ]);

        $plainToken = Str::random(40);
        $tokenHash = hash('sha256', $plainToken);

        $device = $r->user()->devices()->create([
            'name' => $data['name'],
            'token_hash' => $tokenHash,
            'locked_packages' => [],
        ]);

        return response()->json([
            'id' => $device->id,
            'name' => $device->name,
            'device_token' => $plainToken,
            'created_at' => $device->created_at,
        ], 201);
    }

    /** Hapus perangkat anak beserta data terkait secara permanen (khusus pemilik utama). */
    public function destroy(Request $r, Device $device)
    {
        abort_unless($device->isOwnedBy($r->user()), 403);
        $device->delete();

        return response()->json(['status' => 'deleted']);
    }

    /** Generate kode pairing 10 menit + payload QR via PairingCodeService. */
    public function generatePairingCode(Request $r, Device $device, PairingCodeService $pairing)
    {
        abort_unless($device->isAccessibleBy($r->user()), 403);

        $generated = $pairing->generate($device, url('/'));

        return response()->json([
            'device_id' => $device->id,
            'formatted_code' => $generated['formatted_code'],
            'qr_payload' => $generated['payload'],
            'expires_at' => $generated['record']->expires_at->toIso8601String(),
        ], 201);
    }

    /** Kirim perintah remote melalui FcmService (antrean HTTPS + FCM HTTP v1). */
    public function send(Request $r, Device $device)
    {
        abort_unless($device->isAccessibleBy($r->user()), 403);

        $data = $r->validate([
            'cmd' => 'required|in:lock_app,unlock_app,lock_device,unlock_device,report_now,sync_rules,hide_app,unhide_app,uninstall_app,locate_now,ring_beacon,set_dns,set_usb_debugging,lock_usb_debugging,unlock_usb_debugging,end_school_time,check_update,unpair',
            'package' => 'required_if:cmd,lock_app,unlock_app,hide_app,unhide_app,uninstall_app|string|max:255',
            'dns_host' => 'nullable|string|max:255',
            'dns_mode' => 'nullable|in:specified,opportunistic,off',
            'locked' => 'nullable|boolean',
        ]);

        $cmd = $data['cmd'];
        $sent = match ($cmd) {
            'lock_device' => $this->fcm->lockDevice($device),
            'unlock_device' => $this->fcm->unlockDevice($device),
            'locate_now' => $this->fcm->locateNow($device),
            'ring_beacon' => $this->fcm->ringBeacon($device),
            'sync_rules' => $this->fcm->syncRules($device),
            'report_now' => $this->fcm->reportNow($device),
            'lock_app' => $this->fcm->lockApp($device, (string) $data['package']),
            'unlock_app' => $this->fcm->unlockApp($device, (string) $data['package']),
            'hide_app' => $this->fcm->hideApp($device, (string) $data['package']),
            'uninstall_app' => $this->fcm->uninstallApp($device, (string) $data['package']),
            'set_dns' => $this->fcm->setDns(
                $device,
                (string) ($data['dns_mode'] ?? (! empty($data['dns_host']) ? 'specified' : 'opportunistic')),
                $data['dns_host'] ?? null,
            ),
            'set_usb_debugging' => $this->fcm->setUsbDebugging($device, (bool) ($data['locked'] ?? true)),
            'lock_usb_debugging' => $this->fcm->setUsbDebugging($device, true),
            'unlock_usb_debugging' => $this->fcm->setUsbDebugging($device, false),
            'end_school_time' => $this->fcm->endSchoolTime($device),
            default => $this->fcm->sendToDevice($device, $data),
        };

        ParentAuditLog::record($device, $r->user(), $cmd, $this->describeRemoteCommand($cmd, $data['package'] ?? null), $data);

        return response()->json([
            'sent' => $sent,
            'delivery_channel' => $this->fcm->lastDeliveryChannel(),
            'reason' => $this->fcm->lastDeliveryReason(),
        ], $sent ? 200 : 502);
    }

    /** Riwayat perintah perangkat beserta status eksekusi. */
    public function commands(Request $r, Device $device)
    {
        abort_unless($device->isAccessibleBy($r->user()), 403);
        $limit = min(max((int) $r->query('limit', 20), 1), 100);

        return $device->commands()->latest('id')->limit($limit)->get();
    }

    public function reports(Request $r, Device $device)
    {
        abort_unless($device->isAccessibleBy($r->user()), 403);
        return $device->reports()->latest()->limit(30)->get();
    }

    public function alerts(Request $r, Device $device)
    {
        abort_unless($device->isAccessibleBy($r->user()), 403);
        return $device->alerts()->latest()->limit(50)->get();
    }

    public function markAllAlertsRead(Request $r, Device $device)
    {
        abort_unless($device->isAccessibleBy($r->user()), 403);
        $marked = $device->alerts()->whereNull('read_at')->update(['read_at' => now()]);

        return response()->json(['marked' => $marked]);
    }

    public function auditLogs(Request $r, Device $device)
    {
        abort_unless($device->isAccessibleBy($r->user()), 403);

        return $device->auditLogs()
            ->with('user:id,name,email')
            ->limit(50)
            ->get()
            ->map(fn (ParentAuditLog $log) => [
                'id' => $log->id,
                'action' => $log->action,
                'summary' => $log->summary,
                'user_id' => $log->user_id,
                'user_name' => $log->user?->name ?? 'Orang tua',
                'user_email' => $log->user?->email,
                'created_at' => $log->created_at?->toIso8601String(),
            ]);
    }

    private function describeRemoteCommand(string $cmd, ?string $package = null): string
    {
        return match ($cmd) {
            'lock_device' => 'Mengunci layar perangkat',
            'unlock_device' => 'Membuka kunci layar perangkat',
            'locate_now' => 'Meminta lokasi perangkat',
            'ring_beacon' => 'Membunyikan alarm pencari HP',
            'sync_rules' => 'Menyinkronkan aturan ke perangkat',
            'end_school_time' => 'Mengakhiri School Time lebih awal',
            'lock_usb_debugging' => 'Mengunci USB Debugging',
            'unlock_usb_debugging' => 'Membuka USB Debugging',
            'uninstall_app' => 'Menghapus aplikasi ' . ($package ?: ''),
            default => "Mengirim perintah {$cmd}" . ($package ? " ({$package})" : ''),
        };
    }

    /**
     * Riwayat lokasi perangkat.
     * Dukung ?hours=24 (otomatis urut naik untuk menggambar rute) dan ?limit=100.
     */
    public function locations(Request $r, Device $device)
    {
        abort_unless($device->isAccessibleBy($r->user()), 403);

        $limit = min(max((int) ($r->query('limit', 50)), 1), 200);
        $hours = $r->query('hours');
        $order = strtolower((string) $r->query('order', $hours ? 'asc' : 'desc')) === 'asc' ? 'asc' : 'desc';

        $query = $device->locations();
        if ($hours !== null && is_numeric($hours) && (int) $hours > 0) {
            $query->where('recorded_at', '>=', now()->subHours(min((int) $hours, 168)));
        }

        return $query->orderBy('recorded_at', $order)->limit($limit)->get();
    }

    /** Daftar permintaan tambah waktu (+15 mnt) lintas semua perangkat milik orang tua. */
    public function allTimeExtensionRequests(Request $r)
    {
        $status = $r->query('status');
        $deviceIds = $r->user()->accessibleDevices()->pluck('id');

        $query = TimeExtensionRequest::query()
            ->with('device:id,name')
            ->whereIn('device_id', $deviceIds)
            ->latest('id');

        if (in_array($status, ['pending', 'approved', 'rejected'], true)) {
            $query->where('status', $status);
        }

        return $query->limit(50)->get();
    }

    public function deviceTimeExtensionRequests(Request $r, Device $device)
    {
        abort_unless($device->isAccessibleBy($r->user()), 403);

        $status = $r->query('status');
        $query = $device->timeExtensionRequests()->latest('id');
        if (in_array($status, ['pending', 'approved', 'rejected'], true)) {
            $query->where('status', $status);
        }

        return $query->limit(30)->get();
    }

    public function approveTimeExtension(Request $r, Device $device, TimeExtensionRequest $timeExtensionRequest)
    {
        abort_unless(
            $device->isAccessibleBy($r->user()) && $timeExtensionRequest->device_id === $device->id,
            403
        );

        if ($timeExtensionRequest->status !== 'pending') {
            return response()->json([
                'message' => 'Permintaan sudah diproses sebelumnya.',
                'request' => $timeExtensionRequest,
            ], 409);
        }

        $limit = $device->timeLimits()->where('package_name', $timeExtensionRequest->package_name)->first();
        if ($limit) {
            $limit->update([
                'daily_limit_minutes' => min(1440, $limit->daily_limit_minutes + $timeExtensionRequest->requested_minutes),
                'is_active' => true,
                'paused_by_block' => false,
            ]);
        }

        $timeExtensionRequest->update([
            'status' => 'approved',
            'responded_at' => now(),
        ]);

        $sent = $this->fcm->syncRules($device);

        ParentAuditLog::record(
            $device,
            $r->user(),
            'approve_time_extension',
            "Menyetujui +{$timeExtensionRequest->requested_minutes} mnt untuk {$timeExtensionRequest->package_name}",
        );

        return response()->json([
            'status' => 'approved',
            'request' => $timeExtensionRequest->fresh(),
            'new_daily_limit_minutes' => $limit?->fresh()?->daily_limit_minutes,
            'sent' => $sent,
            'delivery_channel' => $this->fcm->lastDeliveryChannel(),
        ]);
    }

    /** Beri atau reset bonus waktu layar sementara khusus hari ini tanpa mengubah batas permanen. */
    public function grantBonusTime(Request $r, Device $device)
    {
        abort_unless($device->isAccessibleBy($r->user()), 403);

        $data = $r->validate([
            'minutes' => 'required|integer|in:0,15,30,60',
        ]);

        $minutes = (int) $data['minutes'];
        $today = now()->toDateString();

        if ($minutes === 0) {
            $device->update([
                'bonus_minutes_today' => 0,
                'bonus_date' => null,
            ]);
        } else {
            $current = $device->effectiveBonusMinutesToday();
            $device->update([
                'bonus_minutes_today' => min(240, $current + $minutes),
                'bonus_date' => $today,
            ]);
        }

        $device->refresh();
        $sent = $this->fcm->syncRules($device);

        $bonusSummary = $minutes === 0
            ? 'Mereset bonus waktu hari ini'
            : "Memberikan bonus waktu +{$minutes} mnt (total +{$device->effectiveBonusMinutesToday()} mnt)";
        ParentAuditLog::record($device, $r->user(), 'grant_bonus_time', $bonusSummary);

        return response()->json([
            'status' => $minutes === 0 ? 'bonus_reset' : 'bonus_granted',
            'bonus_minutes_today' => $device->effectiveBonusMinutesToday(),
            'bonus_date' => $device->effectiveBonusMinutesToday() > 0 ? $today : null,
            'sent' => $sent,
            'delivery_channel' => $this->fcm->lastDeliveryChannel(),
        ]);
    }

    public function rejectTimeExtension(Request $r, Device $device, TimeExtensionRequest $timeExtensionRequest)
    {
        abort_unless(
            $device->isAccessibleBy($r->user()) && $timeExtensionRequest->device_id === $device->id,
            403
        );

        if ($timeExtensionRequest->status !== 'pending') {
            return response()->json([
                'message' => 'Permintaan sudah diproses sebelumnya.',
                'request' => $timeExtensionRequest,
            ], 409);
        }

        $timeExtensionRequest->update([
            'status' => 'rejected',
            'responded_at' => now(),
        ]);

        ParentAuditLog::record(
            $device,
            $r->user(),
            'reject_time_extension',
            "Menolak permintaan waktu {$timeExtensionRequest->package_name}",
        );

        return response()->json([
            'status' => 'rejected',
            'request' => $timeExtensionRequest->fresh(),
        ]);
    }

    /** Daftar aplikasi terpasang digabung dengan status eksklusif (free | limit | blocked). */
    public function apps(Request $r, Device $device)
    {
        abort_unless($device->isAccessibleBy($r->user()), 403);

        $lockedSet = array_flip($device->effectiveDesiredState()['locked_packages']);
        $limitsByPkg = $device->timeLimits()->get()->keyBy('package_name');

        $apps = [];
        foreach ($device->installed_apps ?? [] as $item) {
            $pkg = trim((string) ($item['package'] ?? ''));
            if ($pkg === '') {
                continue;
            }
            $limit = $limitsByPkg->get($pkg);
            $isBlocked = isset($lockedSet[$pkg]);
            $isLimited = ! $isBlocked && $limit && $limit->is_active;

            $apps[] = [
                'package' => $pkg,
                'name' => trim((string) ($item['name'] ?? '')) ?: $pkg,
                'is_system' => (bool) ($item['is_system'] ?? false),
                'status' => $isBlocked
                    ? AppPolicyService::STATUS_BLOCKED
                    : ($isLimited ? AppPolicyService::STATUS_LIMIT : AppPolicyService::STATUS_FREE),
                'daily_limit_minutes' => $limit?->daily_limit_minutes,
                'weekend_limit_minutes' => $limit?->weekend_limit_minutes,
                'used_seconds_today' => (int) ($limit?->used_seconds_today ?? 0),
                'paused_by_block' => (bool) ($limit?->paused_by_block ?? false),
            ];
        }

        usort($apps, fn (array $a, array $b) => strcasecmp($a['name'], $b['name']));

        return response()->json(['apps' => $apps]);
    }

    /** Atur kebijakan eksklusif satu aplikasi (free | limit | blocked) via AppPolicyService. */
    public function setAppPolicy(Request $r, Device $device, string $package, AppPolicyService $policy)
    {
        abort_unless($device->isAccessibleBy($r->user()), 403);

        $data = $r->validate([
            'status' => 'required|in:free,limit,blocked',
            'daily_limit_minutes' => 'nullable|integer|min:1|max:1440',
            'weekend_limit_minutes' => 'nullable|integer|min:1|max:1440',
        ]);

        $hasWeekend = array_key_exists('weekend_limit_minutes', $data);
        $result = $policy->setSingleAppPolicy(
            $device,
            $package,
            $data['status'],
            isset($data['daily_limit_minutes']) ? (int) $data['daily_limit_minutes'] : null,
            $hasWeekend && $data['weekend_limit_minutes'] !== null ? (int) $data['weekend_limit_minutes'] : null,
            $hasWeekend,
        );

        $sent = $this->fcm->syncRules($device);

        $policyLabel = match ($data['status']) {
            'blocked' => "Memblokir {$package}",
            'limit' => "Membatasi {$package} (" . ($data['daily_limit_minutes'] ?? 60) . ' mnt)',
            default => "Membebaskan {$package}",
        };
        ParentAuditLog::record($device, $r->user(), 'set_app_policy', $policyLabel);

        return response()->json([
            'package' => $package,
            'policy' => $result,
            'sent' => $sent,
            'delivery_channel' => $this->fcm->lastDeliveryChannel(),
        ]);
    }

    /** Uninstall aplikasi pihak ketiga jarak jauh dengan audit log. */
    public function uninstallApp(Request $r, Device $device, string $package)
    {
        abort_unless($device->isAccessibleBy($r->user()), 403);

        $pkg = trim($package);
        $appMeta = collect($device->installed_apps ?? [])->firstWhere('package', $pkg);
        if (! empty($appMeta['is_system'])) {
            return response()->json([
                'message' => 'Aplikasi sistem tidak dapat di-uninstall. Gunakan opsi Blokir.',
            ], 422);
        }

        $sent = $this->fcm->uninstallApp($device, $pkg);

        AccountAuditLog::create([
            'user_id' => $r->user()->id,
            'action' => 'remote_uninstall_requested',
            'ip_address' => $r->ip(),
            'user_agent' => $r->userAgent(),
            'metadata' => [
                'device_id' => $device->id,
                'package' => $pkg,
                'dispatched' => $sent,
                'via' => 'parent_api',
            ],
            'created_at' => now(),
        ]);

        if (! $sent) {
            return response()->json([
                'message' => 'Aplikasi dilindungi dan tidak dapat di-uninstall.',
            ], 422);
        }

        return response()->json([
            'status' => 'uninstall_requested',
            'package' => $pkg,
            'sent' => $sent,
            'delivery_channel' => $this->fcm->lastDeliveryChannel(),
        ]);
    }

    public function getTimeLimits(Request $r, Device $device)
    {
        abort_unless($device->isAccessibleBy($r->user()), 403);
        return $device->timeLimits()->get();
    }

    public function syncTimeLimits(Request $r, Device $device)
    {
        abort_unless($device->isAccessibleBy($r->user()), 403);

        $data = $r->validate([
            'limits' => 'required|array',
            'limits.*.package_name' => 'required|string|max:255',
            'limits.*.daily_limit_minutes' => 'required|integer|min:0|max:1440',
            'limits.*.weekend_limit_minutes' => 'nullable|integer|min:1|max:1440',
            'limits.*.is_active' => 'nullable|boolean',
        ]);

        $results = [];
        foreach ($data['limits'] as $item) {
            $record = $device->timeLimits()->updateOrCreate(
                ['package_name' => $item['package_name']],
                [
                    'daily_limit_minutes' => $item['daily_limit_minutes'],
                    'weekend_limit_minutes' => $item['weekend_limit_minutes'] ?? null,
                    'is_active' => $item['is_active'] ?? true,
                ]
            );
            $results[] = $record;
        }

        $this->fcm->syncRules($device);

        return response()->json([
            'status' => 'rules_synced',
            'rules' => $results,
        ], 200);
    }

    public function deleteTimeLimit(Request $r, Device $device, DeviceTimeLimit $limit)
    {
        abort_unless($device->isAccessibleBy($r->user()) && $limit->device_id === $device->id, 403);
        $limit->delete();
        $this->fcm->syncRules($device);
        return response()->noContent();
    }

    public function getDns(Request $r, Device $device)
    {
        abort_unless($device->isAccessibleBy($r->user()), 403);
        return response()->json([
            'dns_mode' => $device->dns_mode ?? 'opportunistic',
            'dns_host' => $device->dns_host,
        ]);
    }

    public function setDns(Request $r, Device $device)
    {
        abort_unless($device->isAccessibleBy($r->user()), 403);

        $data = $r->validate([
            'preset' => 'nullable|in:cloudflare_family,cloudflare_security,cleanbrowsing_family,adguard_family,adguard_default,quad9,custom,off',
            'dns_mode' => 'nullable|in:specified,opportunistic,off',
            'dns_host' => 'nullable|string|max:255',
        ]);

        $preset = $data['preset'] ?? null;
        $host = $data['dns_host'] ?? null;
        $mode = $data['dns_mode'] ?? null;

        $presets = [
            'cloudflare_family' => 'family.cloudflare-dns.com',
            'cloudflare_security' => 'security.cloudflare-dns.com',
            'cleanbrowsing_family' => 'family-filter-dns.cleanbrowsing.org',
            'adguard_family' => 'family.adguard-dns.com',
            'adguard_default' => 'dns.adguard-dns.com',
            'quad9' => 'dns.quad9.net',
        ];

        if ($preset === 'off') {
            $mode = 'opportunistic';
            $host = null;
        } elseif (isset($presets[$preset])) {
            $mode = 'specified';
            $host = $presets[$preset];
        } else {
            if (empty($mode)) {
                $mode = empty($host) ? 'opportunistic' : 'specified';
            }
        }

        $sent = $this->fcm->setDns($device, (string) $mode, $host);

        return response()->json([
            'status' => 'dns_configured',
            'dns_mode' => $mode,
            'dns_host' => $host,
            'sent' => $sent,
            'delivery_channel' => $this->fcm->lastDeliveryChannel(),
        ], 200);
    }

    public function getGeofences(Request $r, Device $device)
    {
        abort_unless($device->isAccessibleBy($r->user()), 403);
        return response()->json($device->geofences()->latest()->get());
    }

    public function storeGeofence(Request $r, Device $device)
    {
        abort_unless($device->isAccessibleBy($r->user()), 403);

        $data = $r->validate([
            'name' => 'required|string|max:100',
            'latitude' => 'required|numeric|between:-90,90',
            'longitude' => 'required|numeric|between:-180,180',
            'radius_meters' => 'nullable|integer|min:20|max:50000',
            'is_active' => 'nullable|boolean',
        ]);

        $geofence = $device->geofences()->create([
            'name' => $data['name'],
            'latitude' => $data['latitude'],
            'longitude' => $data['longitude'],
            'radius_meters' => $data['radius_meters'] ?? 200,
            'is_active' => $data['is_active'] ?? true,
        ]);

        return response()->json($geofence, 201);
    }

    public function updateGeofence(Request $r, Device $device, DeviceGeofence $geofence)
    {
        abort_unless($device->isAccessibleBy($r->user()) && $geofence->device_id === $device->id, 403);

        $data = $r->validate([
            'name' => 'sometimes|string|max:100',
            'latitude' => 'sometimes|numeric|between:-90,90',
            'longitude' => 'sometimes|numeric|between:-180,180',
            'radius_meters' => 'sometimes|integer|min:20|max:50000',
            'is_active' => 'sometimes|boolean',
        ]);

        $geofence->update($data);

        return response()->json($geofence->fresh());
    }

    public function deleteGeofence(Request $r, Device $device, DeviceGeofence $geofence)
    {
        abort_unless($device->isAccessibleBy($r->user()) && $geofence->device_id === $device->id, 403);
        $geofence->delete();
        return response()->json(['status' => 'geofence_deleted']);
    }

    public function getDowntimes(Request $r, Device $device)
    {
        abort_unless($device->isAccessibleBy($r->user()), 403);
        return response()->json($device->downtimes()->latest()->get());
    }

    public function storeDowntime(Request $r, Device $device)
    {
        abort_unless($device->isAccessibleBy($r->user()), 403);

        $data = $r->validate([
            'name' => 'required|string|max:100',
            'start_time' => 'required|date_format:H:i',
            'end_time' => 'required|date_format:H:i',
            'days_of_week' => 'nullable|array',
            'days_of_week.*' => 'integer|between:1,7',
            'blocked_packages' => 'nullable|array',
            'blocked_packages.*' => 'string',
            'is_active' => 'nullable|boolean',
        ]);

        $downtime = $device->downtimes()->create([
            'name' => $data['name'],
            'start_time' => $data['start_time'],
            'end_time' => $data['end_time'],
            'days_of_week' => $data['days_of_week'] ?? [1, 2, 3, 4, 5, 6, 7],
            'blocked_packages' => $data['blocked_packages'] ?? [],
            'is_active' => $data['is_active'] ?? true,
        ]);

        $this->fcm->syncRules($device);

        return response()->json($downtime, 201);
    }

    public function updateDowntime(Request $r, Device $device, DeviceDowntime $downtime)
    {
        abort_unless($device->isAccessibleBy($r->user()) && $downtime->device_id === $device->id, 403);

        $data = $r->validate([
            'name' => 'sometimes|string|max:100',
            'start_time' => 'sometimes|date_format:H:i',
            'end_time' => 'sometimes|date_format:H:i',
            'days_of_week' => 'sometimes|array|min:1',
            'days_of_week.*' => 'integer|between:1,7',
            'blocked_packages' => 'sometimes|array',
            'blocked_packages.*' => 'string',
            'is_active' => 'sometimes|boolean',
        ]);

        $downtime->update($data);
        $this->fcm->syncRules($device);

        return response()->json($downtime->fresh());
    }

    public function deleteDowntime(Request $r, Device $device, DeviceDowntime $downtime)
    {
        abort_unless($device->isAccessibleBy($r->user()) && $downtime->device_id === $device->id, 403);
        $downtime->delete();
        $this->fcm->syncRules($device);

        return response()->json(['status' => 'downtime_deleted']);
    }

    public function getSchoolTime(Request $r, Device $device)
    {
        abort_unless($device->isAccessibleBy($r->user()), 403);

        return response()->json([
            'school_time' => $device->effectiveDesiredState()['school_time'],
            'active_now' => (bool) ($device->applied_state['school_time_active'] ?? false),
        ]);
    }

    public function updateSchoolTime(Request $r, Device $device)
    {
        abort_unless($device->isAccessibleBy($r->user()), 403);

        $data = $r->validate([
            'enabled' => 'required|boolean',
            'mode' => 'required|in:full_lock,whitelist',
            'schedules' => 'nullable|array',
            'schedules.*.id' => 'nullable|string|max:64',
            'schedules.*.name' => 'nullable|string|max:100',
            'schedules.*.start_time' => ['required', 'regex:/^\d{2}:\d{2}$/'],
            'schedules.*.end_time' => ['required', 'regex:/^\d{2}:\d{2}$/'],
            'schedules.*.days_of_week' => 'required|array|min:1',
            'schedules.*.days_of_week.*' => 'integer|between:1,7',
            'whitelist_packages' => 'nullable|array',
            'whitelist_packages.*' => 'string|max:255',
        ]);

        $locked = $device->effectiveDesiredState()['locked_packages'];
        $whitelist = array_values(array_diff(
            array_unique(array_filter(array_map('strval', $data['whitelist_packages'] ?? []))),
            $locked,
        ));

        $schedules = [];
        foreach ($data['schedules'] ?? [] as $idx => $item) {
            $days = array_values(array_unique(array_map('intval', $item['days_of_week'])));
            sort($days);
            $schedules[] = [
                'id' => ! empty($item['id']) ? (string) $item['id'] : ('st_' . ($idx + 1)),
                'name' => trim((string) ($item['name'] ?? '')) ?: ('Jadwal ' . ($idx + 1)),
                'start_time' => (string) $item['start_time'],
                'end_time' => (string) $item['end_time'],
                'days_of_week' => $days,
            ];
        }

        $first = $schedules[0] ?? null;

        $device->bumpDesiredState([
            'school_time' => [
                'enabled' => (bool) $data['enabled'],
                'start_time' => (string) ($first['start_time'] ?? '07:00'),
                'end_time' => (string) ($first['end_time'] ?? '12:00'),
                'days_of_week' => $first['days_of_week'] ?? [1, 2, 3, 4, 5],
                'schedules' => $schedules,
                'mode' => $data['mode'],
                'whitelist_packages' => $whitelist,
            ],
        ]);

        $sent = $this->fcm->syncRules($device);

        ParentAuditLog::record($device, $r->user(), 'update_school_time', 'Memperbarui jadwal School Time');

        return response()->json([
            'school_time' => $device->fresh()->effectiveDesiredState()['school_time'],
            'sent' => $sent,
            'delivery_channel' => $this->fcm->lastDeliveryChannel(),
        ]);
    }

    public function endSchoolTimeNow(Request $r, Device $device)
    {
        abort_unless($device->isAccessibleBy($r->user()), 403);

        $sent = $this->fcm->endSchoolTime($device);

        return response()->json([
            'sent' => $sent,
            'delivery_channel' => $this->fcm->lastDeliveryChannel(),
        ]);
    }

    public function getWebFilter(Request $r, Device $device)
    {
        abort_unless($device->isAccessibleBy($r->user()), 403);

        return response()->json([
            'web_filter' => $device->effectiveDesiredState()['web_filter'],
        ]);
    }

    public function updateWebFilter(Request $r, Device $device)
    {
        abort_unless($device->isAccessibleBy($r->user()), 403);

        $data = $r->validate([
            'mode' => 'required|in:off,block,allow',
            'domains' => 'nullable|array',
            'domains.*' => 'string|max:255',
            'disable_incognito' => 'nullable|boolean',
            'disable_doh' => 'nullable|boolean',
            'force_safe_search' => 'nullable|boolean',
            'suspend_other_browsers' => 'nullable|boolean',
        ]);

        $cleanDomains = [];
        foreach ($data['domains'] ?? [] as $raw) {
            $norm = ManageWebFilter::normalizeDomain((string) $raw);
            if ($norm !== null && ! in_array($norm, $cleanDomains, true)) {
                $cleanDomains[] = $norm;
            }
        }

        $device->bumpDesiredState([
            'web_filter' => [
                'mode' => $data['mode'],
                'domains' => $cleanDomains,
                'disable_incognito' => (bool) ($data['disable_incognito'] ?? true),
                'disable_doh' => (bool) ($data['disable_doh'] ?? true),
                'force_safe_search' => (bool) ($data['force_safe_search'] ?? false),
                'suspend_other_browsers' => (bool) ($data['suspend_other_browsers'] ?? false),
            ],
        ]);

        $sent = $this->fcm->syncRules($device);

        ParentAuditLog::record($device, $r->user(), 'update_web_filter', 'Memperbarui filter web');

        return response()->json([
            'web_filter' => $device->fresh()->effectiveDesiredState()['web_filter'],
            'sent' => $sent,
            'delivery_channel' => $this->fcm->lastDeliveryChannel(),
        ]);
    }

    public function getFrp(Request $r, Device $device)
    {
        abort_unless($device->isAccessibleBy($r->user()), 403);

        return response()->json([
            'frp' => $device->effectiveDesiredState()['frp'],
        ]);
    }

    public function updateFrp(Request $r, Device $device)
    {
        abort_unless($device->isAccessibleBy($r->user()), 403);

        $data = $r->validate([
            'enabled' => 'required|boolean',
            'accounts' => 'nullable|array',
            'accounts.*' => 'string|max:255',
        ]);

        $accounts = array_values(array_unique(array_filter(array_map(
            fn ($a) => strtolower(trim((string) $a)),
            $data['accounts'] ?? [],
        ))));

        if ($data['enabled'] && empty($accounts)) {
            return response()->json([
                'message' => 'Akun Google orang tua wajib diisi untuk mengaktifkan FRP.',
            ], 422);
        }

        $device->bumpDesiredState([
            'frp' => [
                'enabled' => (bool) $data['enabled'],
                'accounts' => $accounts,
            ],
        ]);

        $sent = $this->fcm->syncRules($device);

        ParentAuditLog::record($device, $r->user(), 'update_frp', 'Memperbarui konfigurasi FRP');

        return response()->json([
            'frp' => $device->fresh()->effectiveDesiredState()['frp'],
            'sent' => $sent,
            'delivery_channel' => $this->fcm->lastDeliveryChannel(),
        ]);
    }

    /** Status rilis OTA terbaru dan versi aplikasi pada setiap HP anak milik user. */
    public function otaStatus(Request $r)
    {
        $latestRelease = AppRelease::query()
            ->where('channel', 'stable')
            ->orderByDesc('version_code')
            ->orderByDesc('id')
            ->first();

        $devices = $r->user()->accessibleDevices()
            ->orderBy('name')
            ->get([
                'id',
                'name',
                'app_version_code',
                'app_version_name',
                'ota_status',
                'ota_message',
                'ota_updated_at',
                'last_seen_at',
                'unpaired_at',
            ]);

        return response()->json([
            'latest_release' => $latestRelease ? [
                'id' => $latestRelease->id,
                'version_code' => $latestRelease->version_code,
                'version_name' => $latestRelease->version_name,
                'channel' => $latestRelease->channel,
                'mandatory' => (bool) $latestRelease->mandatory,
                'notes' => $latestRelease->notes,
                'created_at' => $latestRelease->created_at?->toIso8601String(),
            ] : null,
            'devices' => $devices,
        ]);
    }

    public function checkAllUpdates(Request $r)
    {
        $devices = $r->user()->accessibleDevices()->whereNull('unpaired_at')->get();
        $dispatched = 0;

        foreach ($devices as $device) {
            if ($this->fcm->sendToDevice($device, ['cmd' => 'check_update'])) {
                $dispatched++;
            }
        }

        return response()->json([
            'status' => 'check_update_dispatched',
            'total_devices' => $devices->count(),
            'dispatched' => $dispatched,
        ]);
    }

    public function latestAdminAppRelease(Request $r)
    {
        $channel = in_array($r->query('channel'), ['stable', 'beta'], true)
            ? (string) $r->query('channel')
            : 'stable';

        $release = AppRelease::where('app_type', 'admin')
            ->where('channel', $channel)
            ->orderByDesc('version_code')
            ->first();

        if (! $release) {
            return response()->json(['available' => false]);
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
            'download_url' => url('/api/parent/app/download/' . $release->id),
            'created_at' => $release->created_at?->toIso8601String(),
        ]);
    }

    public function downloadAdminAppRelease(AppRelease $release)
    {
        abort_unless($release->app_type === 'admin', 404);
        abort_if(! Storage::disk('local')->exists($release->file_path), 404, 'File rilis tidak ditemukan');

        return Storage::disk('local')->download(
            $release->file_path,
            "parentguard-admin-{$release->version_name}.apk",
            ['Content-Type' => 'application/vnd.android.package-archive']
        );
    }

    /** Putus hubungan perangkat anak secara remote & cabut token pairing. */
    public function unpair(Request $r, Device $device)
    {
        abort_unless($device->isAccessibleBy($r->user()), 403);

        if ($device->fcm_token) {
            $this->fcm->sendToDevice($device, ['cmd' => 'unpair']);
        }

        $device->update([
            'token_hash' => hash('sha256', 'unpaired_' . Str::random(40)),
            'fcm_token' => null,
            'unpaired_at' => now(),
        ]);
        $device->messages()->delete();

        $device->alerts()->create([
            'type' => 'unpair_completed',
            'message' => 'Perangkat telah diputuskan hubungannya oleh orang tua.',
        ]);

        return response()->json([
            'status' => 'unpaired',
            'message' => 'Perangkat berhasil diputuskan hubungannya.',
        ]);
    }
}
