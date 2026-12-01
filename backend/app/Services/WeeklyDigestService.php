<?php

namespace App\Services;

use App\Mail\WeeklyDigestMail;
use App\Models\Device;
use App\Models\User;
use Carbon\Carbon;
use Illuminate\Support\Collection;
use Illuminate\Support\Facades\Log;
use Illuminate\Support\Facades\Mail;
use Throwable;

class WeeklyDigestService
{
    /**
     * Kirim email ringkasan mingguan ke satu atau semua orang tua.
     *
     * @return array{sent: int, failed: int, skipped: int}
     */
    public function sendWeeklyDigests(?int $userId = null): array
    {
        $stats = ['sent' => 0, 'failed' => 0, 'skipped' => 0];

        $usersQuery = User::query();
        if ($userId) {
            $usersQuery->where('id', $userId);
        } else {
            $usersQuery->where(function ($q): void {
                $q->has('devices')->orHas('sharedDevices');
            });
        }

        /** @var Collection<int, User> $users */
        $users = $usersQuery->get();

        foreach ($users as $user) {
            if (empty($user->email)) {
                $stats['skipped']++;
                continue;
            }

            $digest = $this->buildDigestForUser($user);
            if (empty($digest['devices'])) {
                $stats['skipped']++;
                continue;
            }

            try {
                Mail::to($user->email)->send(new WeeklyDigestMail($digest));
                $stats['sent']++;
            } catch (Throwable $e) {
                Log::error("Gagal mengirim weekly digest ke user #{$user->id}: " . $e->getMessage());
                $stats['failed']++;
            }
        }

        return $stats;
    }

    /**
     * Bentuk data agregasi mingguan untuk satu user.
     *
     * @return array{
     *     user: User,
     *     start_date: Carbon,
     *     end_date: Carbon,
     *     devices: array<int, array<string, mixed>>
     * }
     */
    public function buildDigestForUser(User $user, ?Carbon $startDate = null, ?Carbon $endDate = null): array
    {
        $endDate = $endDate ?: now();
        $startDate = $startDate ?: $endDate->copy()->subDays(7);

        $devicesData = [];
        $devices = $user->accessibleDevices()->get();

        foreach ($devices as $device) {
            $devicesData[] = $this->aggregateDeviceMetrics($device, $startDate, $endDate);
        }

        return [
            'user' => $user,
            'start_date' => $startDate,
            'end_date' => $endDate,
            'devices' => $devicesData,
        ];
    }

    /**
     * Agregasi metriks pemakaian aplikasi, alert, lokasi & baterai per perangkat.
     *
     * @return array<string, mixed>
     */
    public function aggregateDeviceMetrics(Device $device, Carbon $startDate, Carbon $endDate): array
    {
        // 1. Agregasi pemakaian aplikasi dari UsageReport
        $reports = $device->reports()
            ->where('period_start', '>=', $startDate)
            ->where('period_start', '<=', $endDate)
            ->get();

        $appUsageMap = [];
        foreach ($reports as $report) {
            $apps = is_array($report->apps) ? $report->apps : [];
            foreach ($apps as $app) {
                $pkg = $app['package'] ?? 'unknown';
                $sec = (int) ($app['seconds'] ?? 0);
                $appUsageMap[$pkg] = ($appUsageMap[$pkg] ?? 0) + $sec;
            }
        }

        arsort($appUsageMap);

        $totalScreenTimeSeconds = array_sum($appUsageMap);
        $topApps = [];
        foreach (array_slice($appUsageMap, 0, 5, true) as $pkg => $seconds) {
            $topApps[] = [
                'package' => $pkg,
                'seconds' => $seconds,
                'formatted' => $this->formatDuration($seconds),
            ];
        }

        // 2. Agregasi alert & deviasi lokasi
        $alerts = $device->alerts()
            ->where('created_at', '>=', $startDate)
            ->where('created_at', '<=', $endDate)
            ->latest('created_at')
            ->get();

        $alertCounts = [
            'total' => $alerts->count(),
            'pin_lockout' => $alerts->where('type', 'pin_lockout')->count(),
            'geofence_breach' => $alerts->where('type', 'geofence_breach')->count(),
            'low_battery' => $alerts->where('type', 'low_battery')->count(),
        ];

        $recentAlerts = $alerts->take(3)->map(fn ($a) => [
            'type' => $a->type,
            'message' => $a->message,
            'time' => $a->created_at?->format('d M H:i'),
        ])->all();

        // 3. Status lokasi terkini
        $lastLocation = $device->locations()->latest('recorded_at')->first();

        return [
            'id' => $device->id,
            'name' => $device->name,
            'battery_level' => $device->battery_level,
            'is_charging' => (bool) $device->is_charging,
            'last_seen_at' => $device->last_seen_at?->format('d M Y H:i'),
            'total_screen_time_seconds' => $totalScreenTimeSeconds,
            'total_screen_time_formatted' => $this->formatDuration($totalScreenTimeSeconds),
            'top_apps' => $topApps,
            'alert_counts' => $alertCounts,
            'recent_alerts' => $recentAlerts,
            'last_location' => $lastLocation ? [
                'latitude' => $lastLocation->latitude,
                'longitude' => $lastLocation->longitude,
                'time' => $lastLocation->recorded_at?->format('d M Y H:i'),
            ] : null,
        ];
    }

    /**
     * Format detik ke teks yang mudah dibaca (jam dan menit).
     */
    public function formatDuration(int $seconds): string
    {
        if ($seconds < 60) {
            return "{$seconds} dtk";
        }

        $minutes = (int) round($seconds / 60);
        if ($minutes < 60) {
            return "{$minutes} mnt";
        }

        $hours = floor($minutes / 60);
        $remMinutes = $minutes % 60;

        return $remMinutes > 0 ? "{$hours} jam {$remMinutes} mnt" : "{$hours} jam";
    }
}

