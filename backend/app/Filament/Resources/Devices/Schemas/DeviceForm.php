<?php

namespace App\Filament\Resources\Devices\Schemas;

use App\Filament\Resources\Devices\DeviceActions;
use App\Models\Device;
use Filament\Forms\Components\Repeater;
use Filament\Forms\Components\Select;
use Filament\Forms\Components\TagsInput;
use Filament\Forms\Components\TextInput;
use Filament\Forms\Components\TimePicker;
use Filament\Forms\Components\Toggle;
use Filament\Schemas\Components\Section;
use Filament\Schemas\Schema;

class DeviceForm
{
    public static function configure(Schema $schema): Schema
    {
        $dnsOptions = DeviceActions::VERIFIED_DNS_PRESETS + ['custom' => 'Kustom Host (Isi Manual)'];

        return $schema
            ->components([
                Section::make('Informasi Perangkat Anak')
                    ->schema([
                        TextInput::make('name')
                            ->label('Nama Perangkat / Anak')
                            ->placeholder('Contoh: HP Kakak (Samsung A54)')
                            ->required()
                            ->maxLength(255),
                    ]),

                Section::make('Filter Web Private DNS')
                    ->schema([
                        Select::make('dns_mode')
                            ->label('Mode Filter DNS')
                            ->options([
                                'opportunistic' => 'Opportunistic (Filter Nonaktif)',
                                'specified' => 'Specified (Filter Aktif - DoT)',
                            ])
                            ->default('opportunistic')
                            ->reactive(),
                        Select::make('dns_preset')
                            ->label('Layanan DNS Gratis Terverifikasi')
                            ->options($dnsOptions)
                            ->dehydrated(false)
                            ->visible(fn ($get) => $get('dns_mode') === 'specified')
                            ->afterStateHydrated(function (Select $component, ?Device $record) {
                                $host = $record?->dns_host ?? '';
                                $component->state(
                                    array_key_exists($host, DeviceActions::VERIFIED_DNS_PRESETS) ? $host : ($host !== '' ? 'custom' : 'family.cloudflare-dns.com')
                                );
                            })
                            ->afterStateUpdated(function ($state, callable $set) {
                                if ($state && $state !== 'custom') {
                                    $set('dns_host', $state);
                                }
                            })
                            ->reactive(),
                        TextInput::make('dns_host')
                            ->label('Host Private DNS (DoT)')
                            ->placeholder('family.cloudflare-dns.com')
                            ->visible(fn ($get) => $get('dns_mode') === 'specified')
                            ->maxLength(255),
                    ]),

                Section::make('Aplikasi Terkunci / Diblokir')
                    ->visibleOn('edit')
                    ->schema([
                        Select::make('locked_packages')
                            ->label('Pilih Aplikasi yang Dibatasi / Dikunci')
                            ->multiple()
                            ->searchable()
                            ->options(fn (?Device $record) => $record?->installedAppOptions() ?? [])
                            ->visible(fn (?Device $record) => !empty($record?->installed_apps)),
                        TagsInput::make('locked_packages')
                            ->label('Package Name Aplikasi yang Dibatasi / Dikunci')
                            ->placeholder('Ketik package lalu tekan Enter (mis. com.zhiliaoapp.musically)')
                            ->visible(fn (?Device $record) => empty($record?->installed_apps)),
                    ]),

                Section::make('Batas Jam Layar Harian Aplikasi')
                    ->visibleOn('edit')
                    ->schema([
                        Repeater::make('timeLimits')
                            ->label('Daftar Batas Waktu')
                            ->relationship('timeLimits')
                            ->schema([
                                Select::make('package_name')
                                    ->label('Aplikasi')
                                    ->searchable()
                                    ->options(fn (?Device $record) => $record?->installedAppOptions() ?? [])
                                    ->visible(fn (?Device $record) => !empty($record?->installed_apps))
                                    ->required(fn (?Device $record) => !empty($record?->installed_apps)),
                                TextInput::make('package_name')
                                    ->label('Package Name')
                                    ->placeholder('com.google.android.youtube')
                                    ->visible(fn (?Device $record) => empty($record?->installed_apps))
                                    ->required(fn (?Device $record) => empty($record?->installed_apps)),
                                TextInput::make('daily_limit_minutes')
                                    ->label('Batas Harian (Menit)')
                                    ->numeric()
                                    ->default(60)
                                    ->required(),
                                Toggle::make('is_active')
                                    ->label('Aktif')
                                    ->default(true),
                            ])
                            ->columns(3)
                            ->defaultItems(0)
                            ->collapsible(),
                    ]),

                Section::make('Jadwal Istirahat / Belajar (Downtime)')
                    ->visibleOn('edit')
                    ->schema([
                        Repeater::make('downtimes')
                            ->label('Jadwal Penguncian Otomatis')
                            ->relationship('downtimes')
                            ->schema([
                                TextInput::make('name')
                                    ->label('Nama Jadwal')
                                    ->placeholder('Jam Tidur Malam')
                                    ->required(),
                                TimePicker::make('start_time')
                                    ->label('Mulai')
                                    ->seconds(false)
                                    ->required(),
                                TimePicker::make('end_time')
                                    ->label('Selesai')
                                    ->seconds(false)
                                    ->required(),
                                Toggle::make('is_active')
                                    ->label('Aktif')
                                    ->default(true),
                            ])
                            ->columns(4)
                            ->defaultItems(0)
                            ->collapsible(),
                    ]),

                Section::make('Perimeter Zona Aman (Geofencing)')
                    ->visibleOn('edit')
                    ->schema([
                        Repeater::make('geofences')
                            ->label('Daftar Zona Aman')
                            ->relationship('geofences')
                            ->schema([
                                TextInput::make('name')
                                    ->label('Nama Zona')
                                    ->placeholder('Rumah / Sekolah')
                                    ->required(),
                                TextInput::make('latitude')
                                    ->label('Latitude')
                                    ->numeric()
                                    ->required(),
                                TextInput::make('longitude')
                                    ->label('Longitude')
                                    ->numeric()
                                    ->required(),
                                TextInput::make('radius_meters')
                                    ->label('Radius (Meter)')
                                    ->numeric()
                                    ->default(200)
                                    ->required(),
                                Toggle::make('is_active')
                                    ->label('Aktif')
                                    ->default(true),
                            ])
                            ->columns(5)
                            ->defaultItems(0)
                            ->collapsible(),
                    ]),
            ]);
    }
}
