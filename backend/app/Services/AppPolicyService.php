<?php

namespace App\Services;

use App\Models\Device;
use App\Models\DeviceTimeLimit;
use Illuminate\Support\Facades\DB;

/**
 * Satu sumber kebijakan eksklusif per aplikasi (W3):
 * Bebas ('free') | Batas waktu ('limit') | Diblokir ('blocked').
 */
class AppPolicyService
{
    public const STATUS_FREE = 'free';
    public const STATUS_LIMIT = 'limit';
    public const STATUS_BLOCKED = 'blocked';

    /**
     * Terapkan perubahan daftar aplikasi diblokir sekaligus menjaga eksklusivitas batas waktu:
     * - Aplikasi yang baru diblokir: batas waktu aktif dinonaktifkan (paused_by_block = true).
     * - Aplikasi yang dibuka blokirnya: batas waktu yang sebelumnya paused_by_block dipulihkan.
     *
     * @param  array<int, string>  $newLockedPackages
     * @return array{newly_blocked: array<int, string>, newly_unblocked: array<int, string>, paused_limits: array<int, string>, restored_limits: array<int, string>}
     */
    public function syncBlockedPackages(Device $device, array $newLockedPackages): array
    {
        $old = $device->effectiveDesiredState()['locked_packages'];
        $new = array_values(array_unique(array_filter(array_map('trim', $newLockedPackages))));

        $newlyBlocked = array_values(array_diff($new, $old));
        $newlyUnblocked = array_values(array_diff($old, $new));

        $pausedLimits = [];
        $restoredLimits = [];

        DB::transaction(function () use ($device, $new, $newlyBlocked, $newlyUnblocked, &$pausedLimits, &$restoredLimits) {
            $device->bumpDesiredState(['locked_packages' => $new]);

            if (! empty($newlyBlocked)) {
                $toPause = $device->timeLimits()
                    ->whereIn('package_name', $newlyBlocked)
                    ->where('is_active', true)
                    ->get();

                foreach ($toPause as $limit) {
                    $limit->update([
                        'is_active' => false,
                        'paused_by_block' => true,
                    ]);
                    $pausedLimits[] = $limit->package_name;
                }
            }

            if (! empty($newlyUnblocked)) {
                $toRestore = $device->timeLimits()
                    ->whereIn('package_name', $newlyUnblocked)
                    ->where('paused_by_block', true)
                    ->get();

                foreach ($toRestore as $limit) {
                    $limit->update([
                        'is_active' => true,
                        'paused_by_block' => false,
                    ]);
                    $restoredLimits[] = $limit->package_name;
                }
            }
        });

        return [
            'newly_blocked' => $newlyBlocked,
            'newly_unblocked' => $newlyUnblocked,
            'paused_limits' => $pausedLimits,
            'restored_limits' => $restoredLimits,
        ];
    }

    /**
     * Atur kebijakan eksklusif untuk satu aplikasi.
     *
     * @return array{status: string, paused_limit_minutes: ?int, restored_limit_minutes: ?int}
     */
    public function setSingleAppPolicy(
        Device $device,
        string $package,
        string $status,
        ?int $dailyLimitMinutes = null,
        ?int $weekendLimitMinutes = null,
        bool $updateWeekendLimit = false,
    ): array {
        $pkg = trim($package);
        $locked = $device->effectiveDesiredState()['locked_packages'];
        $pausedMinutes = null;
        $restoredMinutes = null;

        DB::transaction(function () use ($device, $pkg, $status, $dailyLimitMinutes, $weekendLimitMinutes, $updateWeekendLimit, $locked, &$pausedMinutes, &$restoredMinutes) {
            if ($status === self::STATUS_BLOCKED) {
                $newLocked = array_values(array_unique(array_merge($locked, [$pkg])));
                $device->bumpDesiredState(['locked_packages' => $newLocked]);

                $activeLimit = $device->timeLimits()
                    ->where('package_name', $pkg)
                    ->where('is_active', true)
                    ->first();

                if ($activeLimit) {
                    $pausedMinutes = $activeLimit->daily_limit_minutes;
                    $activeLimit->update([
                        'is_active' => false,
                        'paused_by_block' => true,
                    ]);
                }

                return;
            }

            // Status 'limit' atau 'free' -> pastikan tidak diblokir
            $wasBlocked = in_array($pkg, $locked, true);
            if ($wasBlocked) {
                $newLocked = array_values(array_filter($locked, fn (string $p): bool => $p !== $pkg));
                $device->bumpDesiredState(['locked_packages' => $newLocked]);
            }

            if ($status === self::STATUS_LIMIT) {
                $existing = $device->timeLimits()->where('package_name', $pkg)->first();
                $minutes = $dailyLimitMinutes ?? ($existing?->daily_limit_minutes ?: 60);
                $weekend = $updateWeekendLimit
                    ? ($weekendLimitMinutes !== null ? max(1, min(1440, $weekendLimitMinutes)) : null)
                    : $existing?->weekend_limit_minutes;

                $device->timeLimits()->updateOrCreate(
                    ['package_name' => $pkg],
                    [
                        'daily_limit_minutes' => max(1, min(1440, $minutes)),
                        'weekend_limit_minutes' => $weekend,
                        'is_active' => true,
                        'paused_by_block' => false,
                    ],
                );
            } else {
                // STATUS_FREE: nonaktifkan batas waktu
                $device->timeLimits()
                    ->where('package_name', $pkg)
                    ->update([
                        'is_active' => false,
                        'paused_by_block' => false,
                    ]);
            }
        });

        return [
            'status' => $status,
            'paused_limit_minutes' => $pausedMinutes,
            'restored_limit_minutes' => $restoredMinutes,
        ];
    }

    /**
     * Buka blokir satu aplikasi dan pulihkan batas waktu yang sebelumnya paused_by_block.
     */
    public function unblockApp(Device $device, string $package): ?DeviceTimeLimit
    {
        $pkg = trim($package);
        $locked = $device->effectiveDesiredState()['locked_packages'];
        $newLocked = array_values(array_filter($locked, fn (string $p): bool => $p !== $pkg));

        $restored = null;

        DB::transaction(function () use ($device, $pkg, $newLocked, &$restored) {
            $device->bumpDesiredState(['locked_packages' => $newLocked]);

            $paused = $device->timeLimits()
                ->where('package_name', $pkg)
                ->where('paused_by_block', true)
                ->first();

            if ($paused) {
                $paused->update([
                    'is_active' => true,
                    'paused_by_block' => false,
                ]);
                $restored = $paused->fresh();
            }
        });

        return $restored;
    }

    /**
     * Daftar aplikasi yang boleh dipilih di pemilih Batas Waktu Layar (tidak termasuk yang diblokir).
     *
     * @return array<string, string>
     */
    public function availableAppsForTimeLimit(Device $device): array
    {
        $locked = array_flip($device->effectiveDesiredState()['locked_packages']);
        $options = $device->installedAppOptions();

        return array_filter(
            $options,
            fn (string $label, string $pkg): bool => ! isset($locked[$pkg]),
            ARRAY_FILTER_USE_BOTH,
        );
    }

    public function isBlocked(Device $device, string $package): bool
    {
        return in_array(trim($package), $device->effectiveDesiredState()['locked_packages'], true);
    }
}
