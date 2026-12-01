<?php

namespace App\Models;

use Illuminate\Database\Eloquent\Builder;
use Illuminate\Database\Eloquent\Factories\HasFactory;
use Illuminate\Database\Eloquent\Model;
use Illuminate\Database\Eloquent\Relations\BelongsToMany;
use Illuminate\Support\Collection;

class Device extends Model
{
    use HasFactory;

    protected $fillable = [
        'user_id',
        'name',
        'token_hash',
        'fcm_token',
        'fcm_last_error',
        'fcm_checked_at',
        'locked_packages',
        'desired_state',
        'desired_version',
        'applied_state',
        'applied_version',
        'applied_at',
        'installed_apps',
        'dns_mode',
        'dns_host',
        'always_on_vpn_mode',
        'battery_level',
        'is_charging',
        'network_type',
        'network_detail',
        'permission_health',
        'permission_health_updated_at',
        'bonus_minutes_today',
        'bonus_date',
        'battery_updated_at',
        'last_seen_at',
        'app_version_code',
        'app_version_name',
        'ota_status',
        'ota_message',
        'ota_updated_at',
        'unpaired_at',
    ];
    protected $casts = [
        'fcm_checked_at' => 'datetime',
        'locked_packages' => 'array',
        'desired_state' => 'array',
        'desired_version' => 'integer',
        'applied_state' => 'array',
        'applied_version' => 'integer',
        'applied_at' => 'datetime',
        'installed_apps' => 'array',
        'permission_health' => 'array',
        'permission_health_updated_at' => 'datetime',
        'bonus_minutes_today' => 'integer',
        'bonus_date' => 'date',
        'battery_level' => 'integer',
        'is_charging' => 'boolean',
        'battery_updated_at' => 'datetime',
        'last_seen_at' => 'datetime',
        'app_version_code' => 'integer',
        'ota_updated_at' => 'datetime',
        'unpaired_at' => 'datetime',
    ];
    protected $hidden = ['token_hash', 'fcm_token'];

    public function networkLabel(): string
    {
        $detail = is_string($this->network_detail) && trim($this->network_detail) !== ''
            ? ' (' . trim($this->network_detail) . ')'
            : '';

        return match ($this->network_type) {
            'wifi' => 'Sinyal: Wifi' . $detail,
            'cellular' => 'Sinyal: Seluler' . $detail,
            'ethernet' => 'Sinyal: Kabel',
            'none' => 'Sinyal: Offline',
            default => 'Sinyal: —',
        };
    }

    /** Bonus menit aktif untuk hari ini (otomatis 0 bila tanggal berbeda). */
    public function effectiveBonusMinutesToday(): int
    {
        if (! $this->bonus_date || $this->bonus_date->toDateString() !== now()->toDateString()) {
            return 0;
        }

        return max(0, (int) $this->bonus_minutes_today);
    }

    public function user()
    {
        return $this->belongsTo(User::class);
    }

    public function coParents(): BelongsToMany
    {
        return $this->belongsToMany(User::class, 'device_user')
            ->withPivot(['role', 'invited_by'])
            ->withTimestamps();
    }

    /**
     * Scope perangkat yang dimiliki langsung atau dibagikan sebagai co-parent.
     */
    public function scopeAccessibleBy(Builder $query, User|int $user): Builder
    {
        $userId = $user instanceof User ? $user->id : $user;

        return $query->where(function (Builder $q) use ($userId): void {
            $q->where('devices.user_id', $userId)
                ->orWhereExists(function ($sub) use ($userId): void {
                    $sub->selectRaw('1')
                        ->from('device_user')
                        ->whereColumn('device_user.device_id', 'devices.id')
                        ->where('device_user.user_id', $userId);
                });
        });
    }

    public function isOwnedBy(User|int $user): bool
    {
        $userId = $user instanceof User ? $user->id : $user;

        return (int) $this->user_id === (int) $userId;
    }

    public function isAccessibleBy(User|int $user): bool
    {
        $userId = $user instanceof User ? $user->id : $user;

        if ((int) $this->user_id === (int) $userId) {
            return true;
        }

        return $this->coParents()->where('users.id', $userId)->exists();
    }

    /**
     * Pemilik utama dan seluruh co-parent perangkat ini (unik berdasarkan user ID).
     *
     * @return Collection<int, User>
     */
    public function allParents(): Collection
    {
        $parents = collect();
        if ($this->user) {
            $parents->push($this->user);
        }

        foreach ($this->coParents()->get() as $coParent) {
            if (! $parents->contains('id', $coParent->id)) {
                $parents->push($coParent);
            }
        }

        return $parents;
    }

    public function unreadChatCount(): int
    {
        return $this->messages()
            ->where('sender', 'child')
            ->where('created_at', '>=', now()->subDays(30))
            ->whereNull('read_at')
            ->count();
    }

    public function reports()
    {
        return $this->hasMany(UsageReport::class);
    }

    public function alerts()
    {
        return $this->hasMany(DeviceAlert::class);
    }

    public function auditLogs()
    {
        return $this->hasMany(ParentAuditLog::class)->latest('id');
    }

    public function timeLimits()
    {
        return $this->hasMany(DeviceTimeLimit::class);
    }

    public function timeExtensionRequests()
    {
        return $this->hasMany(TimeExtensionRequest::class);
    }

    public function messages()
    {
        return $this->hasMany(Message::class);
    }

    public function locations()
    {
        return $this->hasMany(DeviceLocation::class);
    }

    public function geofences()
    {
        return $this->hasMany(DeviceGeofence::class);
    }

    public function downtimes()
    {
        return $this->hasMany(DeviceDowntime::class);
    }

    public function commands()
    {
        return $this->hasMany(DeviceCommand::class);
    }

    public function pairingCodes()
    {
        return $this->hasMany(DevicePairingCode::class);
    }

    /**
     * Kembalikan desired_state terstruktur dengan fallback dari kolom legacy locked_packages.
     */
    public function effectiveDesiredState(): array
    {
        $state = is_array($this->desired_state) ? $this->desired_state : [];
        $locked = $state['locked_packages'] ?? ($this->locked_packages ?? []);
        $webFilter = is_array($state['web_filter'] ?? null) ? $state['web_filter'] : [];

        $webMode = $webFilter['mode'] ?? 'off';
        $lockedList = array_values(array_unique(array_filter(array_map('strval', $locked))));
        $schoolTime = is_array($state['school_time'] ?? null) ? $state['school_time'] : [];
        $stMode = ($schoolTime['mode'] ?? 'full_lock') === 'whitelist' ? 'whitelist' : 'full_lock';
        $stDays = array_values(array_unique(array_filter(
            array_map('intval', $schoolTime['days_of_week'] ?? [1, 2, 3, 4, 5]),
            fn (int $d): bool => $d >= 1 && $d <= 7
        )));
        sort($stDays);
        $stWhitelist = array_values(array_diff(
            array_unique(array_filter(array_map('strval', $schoolTime['whitelist_packages'] ?? []))),
            $lockedList
        ));
        $frp = is_array($state['frp'] ?? null) ? $state['frp'] : [];
        $frpAccounts = array_values(array_unique(array_filter(array_map(
            fn ($a) => strtolower(trim((string) $a)),
            $frp['accounts'] ?? []
        ))));

        $stSchedules = [];
        if (is_array($schoolTime['schedules'] ?? null)) {
            foreach ($schoolTime['schedules'] as $idx => $item) {
                if (! is_array($item)) {
                    continue;
                }
                $itemDays = array_values(array_unique(array_filter(
                    array_map('intval', $item['days_of_week'] ?? []),
                    fn (int $d): bool => $d >= 1 && $d <= 7
                )));
                sort($itemDays);
                $stSchedules[] = [
                    'id' => (string) ($item['id'] ?? ('st_' . ($idx + 1))),
                    'name' => (string) ($item['name'] ?? 'Jadwal ' . ($idx + 1)),
                    'start_time' => (string) ($item['start_time'] ?? '07:00'),
                    'end_time' => (string) ($item['end_time'] ?? '12:00'),
                    'days_of_week' => $itemDays ?: [1, 2, 3, 4, 5],
                ];
            }
        }
        if (empty($stSchedules) && (! empty($schoolTime['start_time']) || ! empty($schoolTime['end_time']))) {
            $stSchedules[] = [
                'id' => 'st_1',
                'name' => 'Jadwal Utama',
                'start_time' => (string) ($schoolTime['start_time'] ?? '07:00'),
                'end_time' => (string) ($schoolTime['end_time'] ?? '12:00'),
                'days_of_week' => $stDays ?: [1, 2, 3, 4, 5],
            ];
        }
        $firstSchedule = $stSchedules[0] ?? null;

        return [
            'locked_packages' => $lockedList,
            'device_locked' => (bool) ($state['device_locked'] ?? false),
            'web_filter' => [
                'mode' => in_array($webMode, ['off', 'block', 'allow'], true) ? $webMode : 'off',
                'domains' => array_values(array_unique(array_filter(array_map('strval', $webFilter['domains'] ?? [])))),
                'disable_incognito' => (bool) ($webFilter['disable_incognito'] ?? true),
                'disable_doh' => (bool) ($webFilter['disable_doh'] ?? true),
                'force_safe_search' => (bool) ($webFilter['force_safe_search'] ?? false),
                'suspend_other_browsers' => (bool) ($webFilter['suspend_other_browsers'] ?? false),
            ],
            'school_time' => [
                'enabled' => (bool) ($schoolTime['enabled'] ?? false),
                'start_time' => (string) ($firstSchedule['start_time'] ?? ($schoolTime['start_time'] ?? '07:00')),
                'end_time' => (string) ($firstSchedule['end_time'] ?? ($schoolTime['end_time'] ?? '12:00')),
                'days_of_week' => $firstSchedule['days_of_week'] ?? ($stDays ?: [1, 2, 3, 4, 5]),
                'schedules' => $stSchedules,
                'mode' => $stMode,
                'whitelist_packages' => $stWhitelist,
            ],
            'frp' => [
                'enabled' => (bool) ($frp['enabled'] ?? false) && ! empty($frpAccounts),
                'accounts' => $frpAccounts,
            ],
        ];
    }

    /**
     * Perbarui desired_state dan naikkan desired_version secara atomik.
     */
    public function bumpDesiredState(array $patch): int
    {
        $current = $this->effectiveDesiredState();
        if (array_key_exists('locked_packages', $patch)) {
            $current['locked_packages'] = array_values(array_unique(array_filter(array_map('strval', $patch['locked_packages']))));
        }
        if (array_key_exists('device_locked', $patch)) {
            $current['device_locked'] = (bool) $patch['device_locked'];
        }
        if (array_key_exists('web_filter', $patch) && is_array($patch['web_filter'])) {
            $current['web_filter'] = array_merge($current['web_filter'], $patch['web_filter']);
        }
        if (array_key_exists('school_time', $patch) && is_array($patch['school_time'])) {
            $current['school_time'] = array_merge($current['school_time'], $patch['school_time']);
        }
        if (array_key_exists('frp', $patch) && is_array($patch['frp'])) {
            $current['frp'] = array_merge($current['frp'], $patch['frp']);
        }

        $nextVersion = ((int) $this->desired_version) + 1;
        $this->update([
            'desired_state' => $current,
            'desired_version' => $nextVersion,
            'locked_packages' => $current['locked_packages'],
        ]);

        return $nextVersion;
    }

    /**
     * Rekonsiliasi state dari HP anak terhadap server (server = sumber kebenaran).
     */
    public function reconcileDeviceSync(
        array $appliedState,
        int $reportedVersion = 0,
        string $source = 'sync',
        ?array $localLocked = null
    ): array {
        $desired = $this->effectiveDesiredState();
        $desiredVersion = (int) $this->desired_version;

        $normalizedLocal = $localLocked !== null
            ? array_values(array_unique(array_filter(array_map('strval', $localLocked))))
            : null;

        // 1. Impor awal: server masih v0 dan kosong, HP mengirim daftar terkunci awal
        if ($desiredVersion === 0 && empty($desired['locked_packages']) && !empty($normalizedLocal)) {
            $desired['locked_packages'] = $normalizedLocal;
            $desiredVersion = 1;
            $reportedVersion = max($reportedVersion, 1);
            $this->update([
                'desired_state' => $desired,
                'desired_version' => $desiredVersion,
                'locked_packages' => $normalizedLocal,
            ]);
        } elseif ($source === 'device_local' && $reportedVersion >= $desiredVersion) {
            // 2. Perubahan lokal dari dashboard HP / PIN Orang Tua dengan versi >= server: terima & naikkan versi
            $changed = false;
            if ($normalizedLocal !== null) {
                $desired['locked_packages'] = $normalizedLocal;
                $changed = true;
            }
            if (array_key_exists('device_locked', $appliedState)) {
                $desired['device_locked'] = (bool) $appliedState['device_locked'];
                $changed = true;
            }
            if ($changed) {
                $desiredVersion = max($reportedVersion, $desiredVersion) + 1;
                $reportedVersion = $desiredVersion;
                $this->update([
                    'desired_state' => $desired,
                    'desired_version' => $desiredVersion,
                    'locked_packages' => $desired['locked_packages'],
                ]);
            }
        }

        $this->update([
            'applied_state' => $appliedState,
            'applied_version' => $reportedVersion,
            'applied_at' => now(),
            'last_seen_at' => now(),
        ]);

        return [
            'desired_version' => $desiredVersion,
            'desired_state' => $desired,
            'in_sync' => $reportedVersion >= $desiredVersion,
        ];
    }

    /**
     * Kembalikan opsi aplikasi terpasang [package => "Nama Aplikasi (package)"] urut abjad.
     */
    public function installedAppOptions(): array
    {
        $options = [];
        foreach ($this->installed_apps ?? [] as $app) {
            $pkg = $app['package'] ?? null;
            if (!is_string($pkg) || $pkg === '') {
                continue;
            }
            $label = trim((string) ($app['name'] ?? ''));
            $options[$pkg] = $label !== '' ? "{$label} ({$pkg})" : $pkg;
        }
        asort($options, SORT_NATURAL | SORT_FLAG_CASE);
        return $options;
    }
}
