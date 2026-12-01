<?php

namespace App\Filament\Resources\Devices\Schemas;

use App\Models\Device;
use Filament\Infolists\Components\RepeatableEntry;
use Filament\Infolists\Components\TextEntry;
use Filament\Infolists\Components\ViewEntry;
use Filament\Schemas\Components\Grid;
use Filament\Schemas\Components\Section;
use Filament\Schemas\Schema;

class DeviceInfolist
{
    public static function configure(Schema $schema): Schema
    {
        return $schema
            ->components([
                Section::make('Status Perangkat Anak')
                    ->icon('heroicon-o-device-phone-mobile')
                    ->schema([
                        Grid::make(5)
                            ->schema([
                                TextEntry::make('name')
                                    ->label('Nama HP'),

                                TextEntry::make('pairing_status')
                                    ->label('Status Pairing')
                                    ->badge()
                                    ->state(function (Device $record): string {
                                        if ($record->unpaired_at) {
                                            return 'Diputus (Unpaired)';
                                        }
                                        return $record->last_seen_at ? 'Terhubung' : 'Menunggu Pairing';
                                    })
                                    ->color(fn (string $state): string => match ($state) {
                                        'Terhubung' => 'success',
                                        'Menunggu Pairing' => 'warning',
                                        default => 'danger',
                                    })
                                    ->icon(fn (string $state): string => match ($state) {
                                        'Terhubung' => 'heroicon-o-check-circle',
                                        'Menunggu Pairing' => 'heroicon-o-clock',
                                        default => 'heroicon-o-link-slash',
                                    }),

                                TextEntry::make('battery_level')
                                    ->label('Baterai')
                                    ->badge()
                                    ->state(function (Device $record): string {
                                        if ($record->battery_level === null) {
                                            return '—';
                                        }
                                        $bolt = $record->is_charging ? ' (Mengisi)' : '';
                                        return "{$record->battery_level}%{$bolt}";
                                    })
                                    ->color(function (Device $record): string {
                                        if ($record->battery_level === null) return 'gray';
                                        if ($record->battery_level <= 15) return 'danger';
                                        if ($record->battery_level <= 30) return 'warning';
                                        return 'success';
                                    })
                                    ->icon(function (Device $record): string {
                                        if ($record->battery_level === null) return 'heroicon-o-minus';
                                        if ($record->is_charging) return 'heroicon-o-bolt';
                                        if ($record->battery_level <= 15) return 'heroicon-o-battery-0';
                                        if ($record->battery_level <= 50) return 'heroicon-o-battery-50';
                                        return 'heroicon-o-battery-100';
                                    }),

                                TextEntry::make('last_seen_at')
                                    ->label('Terakhir Online')
                                    ->since()
                                    ->badge()
                                    ->color(fn (?Device $record): string => ($record?->last_seen_at && $record->last_seen_at->diffInMinutes(now()) <= 60) ? 'success' : 'gray'),

                                TextEntry::make('dns_mode')
                                    ->label('Mode Filter DNS')
                                    ->badge()
                                    ->color(fn (string $state): string => match ($state) {
                                        'specified' => 'success',
                                        default => 'gray',
                                    })
                                    ->formatStateUsing(fn ($record) => $record->dns_mode === 'specified' ? 'Aktif (DoT)' : 'Opportunistic (Filter Mati)'),
                            ]),

                        Grid::make(3)
                            ->schema([
                                TextEntry::make('dns_host')
                                    ->label('Private DNS Host (DoT)')
                                    ->placeholder('Tidak dikonfigurasi'),

                                TextEntry::make('app_version_name')
                                    ->label('Versi Aplikasi')
                                    ->state(fn (Device $record): string => ($record->app_version_name || $record->app_version_code)
                                        ? 'v' . ($record->app_version_name ?? '?') . ' (' . ($record->app_version_code ?? '?') . ')'
                                        : 'Belum dilaporkan'),

                                TextEntry::make('locked_packages')
                                    ->label('Aplikasi Terkunci Total')
                                    ->badge()
                                    ->color('warning')
                                    ->state(fn (Device $record) => count($record->locked_packages ?? []) > 0 ? implode(', ', $record->locked_packages) : 'Tidak ada'),
                            ]),
                    ]),

                Section::make('Lokasi Terkini Transparan')
                    ->icon('heroicon-o-map-pin')
                    ->description('Lokasi periodik transparan dengan notifikasi foreground di HP anak sesuai prinsip privasi ParentGuard.')
                    ->schema([
                        ViewEntry::make('location_map')
                            ->view('filament.resources.devices.components.location-map'),
                    ]),

                Section::make('Batas Jam Layar Harian Aplikasi')
                    ->icon('heroicon-o-clock')
                    ->collapsible()
                    ->schema([
                        RepeatableEntry::make('timeLimits')
                            ->label('Daftar Batas Waktu')
                            ->schema([
                                TextEntry::make('package_name')->label('Package Name'),
                                TextEntry::make('daily_limit_minutes')
                                    ->label('Batas Harian')
                                    ->formatStateUsing(fn ($state) => "{$state} menit/hari"),
                                TextEntry::make('is_active')
                                    ->label('Status')
                                    ->badge()
                                    ->color(fn ($state) => $state ? 'success' : 'gray')
                                    ->formatStateUsing(fn ($state) => $state ? 'Aktif' : 'Nonaktif'),
                            ])
                            ->grid(2),
                    ]),

                Section::make('Zona Aman (Geofencing)')
                    ->icon('heroicon-o-map-pin')
                    ->collapsible()
                    ->schema([
                        RepeatableEntry::make('geofences')
                            ->label('Daftar Perimeter Aman')
                            ->schema([
                                TextEntry::make('name')->label('Nama Lokasi'),
                                TextEntry::make('coordinates')
                                    ->label('Koordinat')
                                    ->state(fn ($record) => "{$record->latitude}, {$record->longitude}"),
                                TextEntry::make('radius_meters')
                                    ->label('Radius')
                                    ->formatStateUsing(fn ($state) => "{$state} meter"),
                                TextEntry::make('is_active')
                                    ->label('Status')
                                    ->badge()
                                    ->color(fn ($state) => $state ? 'success' : 'gray')
                                    ->formatStateUsing(fn ($state) => $state ? 'Aktif' : 'Nonaktif'),
                            ])
                            ->grid(2),
                    ]),

                Section::make('Jadwal Istirahat / Belajar (Downtime)')
                    ->icon('heroicon-o-moon')
                    ->collapsible()
                    ->schema([
                        RepeatableEntry::make('downtimes')
                            ->label('Jadwal Penguncian Otomatis')
                            ->schema([
                                TextEntry::make('name')->label('Nama Jadwal'),
                                TextEntry::make('time_range')
                                    ->label('Rentang Waktu')
                                    ->state(fn ($record) => "{$record->start_time} - {$record->end_time}"),
                                TextEntry::make('blocked_packages')
                                    ->label('App Diblokir')
                                    ->badge()
                                    ->color('warning')
                                    ->state(fn ($record) => count($record->blocked_packages ?? []) > 0 ? implode(', ', $record->blocked_packages) : 'Semua aplikasi non-esensial'),
                                TextEntry::make('is_active')
                                    ->label('Status')
                                    ->badge()
                                    ->color(fn ($state) => $state ? 'success' : 'gray')
                                    ->formatStateUsing(fn ($state) => $state ? 'Aktif' : 'Nonaktif'),
                            ])
                            ->grid(2),
                    ]),

                Section::make('Riwayat Peringatan Keamanan (PIN Salah / Lockout / Geofence)')
                    ->icon('heroicon-o-shield-exclamation')
                    ->collapsible()
                    ->schema([
                        RepeatableEntry::make('alerts')
                            ->label('Log Percobaan PIN Tidak Sah / Peringatan')
                            ->schema([
                                TextEntry::make('type')
                                    ->label('Tipe Alert')
                                    ->badge()
                                    ->color('danger'),
                                TextEntry::make('message')
                                    ->label('Pesan'),
                                TextEntry::make('created_at')
                                    ->label('Waktu Terjadi')
                                    ->dateTime('d M Y H:i:s'),
                            ])
                            ->grid(3),
                    ]),
            ]);
    }
}
