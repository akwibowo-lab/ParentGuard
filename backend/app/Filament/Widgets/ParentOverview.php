<?php

namespace App\Filament\Widgets;

use App\Filament\Resources\Devices\DeviceResource;
use App\Models\DeviceAlert;
use Filament\Widgets\StatsOverviewWidget;
use Filament\Widgets\StatsOverviewWidget\Stat;
use Illuminate\Support\Facades\Auth;

class ParentOverview extends StatsOverviewWidget
{
    protected function getStats(): array
    {
        $user = Auth::user();
        if (!$user) {
            return [];
        }

        $deviceCount = $user->accessibleDevices()->count();
        $onlineCount = $user->accessibleDevices()->where('last_seen_at', '>=', now()->subHour())->count();
        $dnsProtectedCount = $user->accessibleDevices()->where('dns_mode', 'specified')->count();

        $deviceIds = $user->accessibleDevices()->pluck('id');
        $alertCount = DeviceAlert::whereIn('device_id', $deviceIds)
            ->where('created_at', '>=', now()->subDays(7))
            ->count();

        return [
            Stat::make('Total HP Anak', $deviceCount)
                ->description('Perangkat terpantau')
                ->descriptionIcon('heroicon-m-device-phone-mobile')
                ->color('primary')
                ->url(DeviceResource::getUrl('index')),

            Stat::make('Status Online', "{$onlineCount} / {$deviceCount}")
                ->description('1 jam terakhir')
                ->descriptionIcon('heroicon-m-signal')
                ->color($onlineCount > 0 ? 'success' : 'gray'),

            Stat::make('Filter Web Aktif', "{$dnsProtectedCount} Perangkat")
                ->description('Proteksi DNS')
                ->descriptionIcon('heroicon-m-shield-check')
                ->color($dnsProtectedCount > 0 ? 'success' : 'warning'),

            Stat::make('Peringatan Keamanan', "{$alertCount} Kasus")
                ->description('7 hari terakhir')
                ->descriptionIcon('heroicon-m-exclamation-triangle')
                ->color($alertCount > 0 ? 'danger' : 'success'),
        ];
    }
}
