<?php

namespace App\Filament\Resources\Devices\Tables;

use App\Filament\Resources\Devices\DeviceResource;
use App\Models\Device;
use Filament\Actions\Action;
use Filament\Actions\ViewAction;
use Filament\Tables\Columns\TextColumn;
use Filament\Tables\Table;

class DevicesTable
{
    public static function configure(Table $table): Table
    {
        return $table
            ->searchPlaceholder('Cari nama HP')
            ->recordUrl(fn (Device $record): string => DeviceResource::getUrl('view', ['record' => $record]))
            ->columns([
                TextColumn::make('name')
                    ->label('Nama')
                    ->searchable()
                    ->sortable()
                    ->weight('bold')
                    ->description(fn (Device $record): ?string => $record->isOwnedBy(auth()->id()) ? null : 'Akses Co-Parent'),

                TextColumn::make('unread_chat_count')
                    ->label('Chat')
                    ->badge()
                    ->state(function (Device $record): string {
                        $unread = (int) ($record->unread_chat_count ?? 0);

                        return $unread > 0 ? "{$unread} baru" : 'Terbaca';
                    })
                    ->color(fn (Device $record): string => ((int) ($record->unread_chat_count ?? 0)) > 0 ? 'danger' : 'gray')
                    ->url(fn (Device $record): string => DeviceResource::getUrl('chat', ['record' => $record])),

                TextColumn::make('pairing_status')
                    ->label('Status')
                    ->badge()
                    ->state(function (Device $record): string {
                        if ($record->unpaired_at) {
                            return 'Diputus';
                        }

                        return $record->last_seen_at ? 'Terhubung' : 'Menunggu Pairing';
                    })
                    ->color(fn (string $state): string => match ($state) {
                        'Terhubung' => 'success',
                        'Menunggu Pairing' => 'warning',
                        default => 'danger',
                    }),

                TextColumn::make('last_seen_at')
                    ->label('Terakhir sinkron')
                    ->since()
                    ->placeholder('Belum pernah')
                    ->sortable(),

                TextColumn::make('app_version_name')
                    ->label('Versi App')
                    ->state(fn (Device $record): string => ($record->app_version_name || $record->app_version_code)
                        ? 'v' . ($record->app_version_name ?? '?') . ' (' . ($record->app_version_code ?? '?') . ')'
                        : '—')
                    ->toggleable(isToggledHiddenByDefault: false),

                TextColumn::make('battery_level')
                    ->label('Baterai')
                    ->state(function (Device $record): string {
                        if ($record->battery_level === null) {
                            return '—';
                        }
                        $charging = $record->is_charging ? ' (Mengisi)' : '';

                        return "{$record->battery_level}%{$charging}";
                    })
                    ->color(function (Device $record): string {
                        if ($record->battery_level === null) {
                            return 'gray';
                        }
                        if ($record->battery_level <= 15) {
                            return 'danger';
                        }
                        if ($record->battery_level <= 30) {
                            return 'warning';
                        }

                        return 'gray';
                    }),

                TextColumn::make('dns_mode')
                    ->label('Filter Web DNS')
                    ->badge()
                    ->color(fn (string $state): string => match ($state) {
                        'specified' => 'success',
                        default => 'gray',
                    })
                    ->formatStateUsing(function (Device $record): string {
                        if ($record->dns_mode === 'specified') {
                            return $record->dns_host ?: 'Aktif';
                        }

                        return 'Nonaktif';
                    })
                    ->toggleable(isToggledHiddenByDefault: true),

                TextColumn::make('locked_packages')
                    ->label('Aplikasi Dikunci')
                    ->state(fn (Device $record): string => count($record->locked_packages ?? []) . ' aplikasi')
                    ->toggleable(isToggledHiddenByDefault: true),

                TextColumn::make('latest_location')
                    ->label('Lokasi Terkini')
                    ->state(function (Device $record): string {
                        $loc = $record->locations()->latest('recorded_at')->first();
                        if (! $loc) {
                            return 'Belum ada data';
                        }

                        return sprintf('%.4f, %.4f', $loc->latitude, $loc->longitude);
                    })
                    ->toggleable(isToggledHiddenByDefault: true),

                TextColumn::make('created_at')
                    ->label('Terdaftar')
                    ->date('d M Y')
                    ->toggleable(isToggledHiddenByDefault: true),
            ])
            ->filters([
                //
            ])
            ->recordActions([
                Action::make('chat')
                    ->label('Chat')
                    ->icon('heroicon-o-chat-bubble-left-right')
                    ->color(fn (Device $record): string => ((int) ($record->unread_chat_count ?? 0)) > 0 ? 'danger' : 'gray')
                    ->url(fn (Device $record): string => DeviceResource::getUrl('chat', ['record' => $record])),
                ViewAction::make()
                    ->label('')
                    ->icon('heroicon-m-chevron-right')
                    ->color('gray'),
            ])
            ->emptyStateHeading('Belum ada HP anak')
            ->emptyStateDescription('Ingin menambah HP lain? Tekan Tambah HP Anak dan pindai kode pairing.');
    }
}
