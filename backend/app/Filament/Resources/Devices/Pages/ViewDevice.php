<?php

namespace App\Filament\Resources\Devices\Pages;

use App\Filament\Resources\Devices\DeviceActions;
use App\Filament\Resources\Devices\DeviceResource;
use Filament\Actions\Action;
use Filament\Actions\ActionGroup;
use Filament\Infolists\Components\RepeatableEntry;
use Filament\Infolists\Components\TextEntry;
use Filament\Resources\Pages\ViewRecord;
use Illuminate\Contracts\Support\Htmlable;
use Illuminate\Support\HtmlString;

class ViewDevice extends ViewRecord
{
    protected static string $resource = DeviceResource::class;

    protected string $view = 'filament.resources.devices.pages.view-device';

    public bool $justSynced = false;

    public function clearJustSynced(): void
    {
        $this->justSynced = false;
    }

    public function ringBeacon(\App\Services\FcmService $fcm): void
    {
        $sent = $fcm->ringBeacon($this->record);
        DeviceActions::notifyDelivery('Perintah Bunyikan HP Diproses', $sent, $fcm);
    }

    public function approveTimeExtension(int $requestId, \App\Services\FcmService $fcm): void
    {
        $req = $this->record->timeExtensionRequests()
            ->where('id', $requestId)
            ->where('status', 'pending')
            ->first();

        if (! $req) {
            return;
        }

        $limit = $this->record->timeLimits()->where('package_name', $req->package_name)->first();
        if ($limit) {
            $limit->update([
                'daily_limit_minutes' => min(1440, $limit->daily_limit_minutes + $req->requested_minutes),
                'is_active' => true,
                'paused_by_block' => false,
            ]);
        }

        $req->update([
            'status' => 'approved',
            'responded_at' => now(),
        ]);

        $sent = $fcm->syncRules($this->record);
        DeviceActions::notifyDelivery(
            "Tambahan +{$req->requested_minutes} mnt untuk {$req->app_name} disetujui",
            $sent,
            $fcm
        );
    }

    public function rejectTimeExtension(int $requestId): void
    {
        $req = $this->record->timeExtensionRequests()
            ->where('id', $requestId)
            ->where('status', 'pending')
            ->first();

        if (! $req) {
            return;
        }

        $req->update([
            'status' => 'rejected',
            'responded_at' => now(),
        ]);

        \Filament\Notifications\Notification::make()
            ->title("Permintaan {$req->app_name} ditolak")
            ->info()
            ->send();
    }

    public function getTitle(): string | Htmlable
    {
        return $this->record->name;
    }

    public function getBreadcrumbs(): array
    {
        return [
            DeviceResource::getUrl('index') => '← Semua HP Anak',
        ];
    }

    public function getSubheading(): string | Htmlable | null
    {
        $record = $this->record;

        if ($record->unpaired_at) {
            $statusLabel = 'Diputus';
            $badgeClass = 'pg-badge pg-badge-danger';
        } elseif ($record->last_seen_at) {
            $statusLabel = 'Terhubung';
            $badgeClass = 'pg-badge pg-badge-success';
        } else {
            $statusLabel = 'Menunggu Pairing';
            $badgeClass = 'pg-badge pg-badge-warning';
        }

        $lastSeen = $record->last_seen_at
            ? 'Terakhir sinkron ' . $record->last_seen_at->locale('id')->diffForHumans()
            : 'Terakhir sinkron: Belum pernah';

        $battery = $record->battery_level !== null
            ? 'Baterai ' . $record->battery_level . '%' . ($record->is_charging ? ' (Mengisi)' : '')
            : 'Baterai —';

        $network = $record->networkLabel();

        return new HtmlString(sprintf(
            '<div class="pg-meta-row">'
            . '<span class="%s">%s</span>'
            . '<span>%s</span>'
            . '<span style="opacity: 0.45;">|</span>'
            . '<span>%s</span>'
            . '<span style="opacity: 0.45;">|</span>'
            . '<span>%s</span>'
            . '</div>',
            $badgeClass,
            e($statusLabel),
            e($lastSeen),
            e($battery),
            e($network),
        ));
    }

    protected function getHeaderActions(): array
    {
        return [
            Action::make('pair_device')
                ->label('Hubungkan HP')
                ->icon('heroicon-o-qr-code')
                ->color('warning')
                ->visible(fn (): bool => $this->record->unpaired_at !== null || $this->record->last_seen_at === null)
                ->url(fn (): string => DeviceResource::getUrl('pair', ['record' => $this->record])),
            Action::make('lock_device')
                ->label(fn (): string => ($this->record->effectiveDesiredState()['device_locked'] ?? false) ? 'Layar Terkunci' : 'Kunci Layar')
                ->color(fn (): string => ($this->record->effectiveDesiredState()['device_locked'] ?? false) ? 'danger' : 'primary')
                ->tooltip(fn (): ?string => ($this->record->effectiveDesiredState()['device_locked'] ?? false) ? 'Tekan untuk buka kunci layar' : null)
                ->requiresConfirmation()
                ->modalHeading(fn (): string => ($this->record->effectiveDesiredState()['device_locked'] ?? false) ? 'Buka Kunci Layar HP Anak' : 'Kunci Layar HP Anak')
                ->modalDescription(fn (): string => ($this->record->effectiveDesiredState()['device_locked'] ?? false)
                    ? 'HP anak akan dibuka kembali dan dapat digunakan seperti biasa.'
                    : 'HP anak akan dikunci penuh hingga Anda menekan tombol Layar Terkunci kembali.')
                ->modalSubmitActionLabel(fn (): string => ($this->record->effectiveDesiredState()['device_locked'] ?? false) ? 'Buka Kunci' : 'Kunci Sekarang')
                ->action(function (\App\Services\FcmService $fcm) {
                    $isLocked = (bool) ($this->record->effectiveDesiredState()['device_locked'] ?? false);
                    if ($isLocked) {
                        $sent = $fcm->unlockDevice($this->record);
                        DeviceActions::notifyDelivery('Perintah Buka Kunci Diproses', $sent, $fcm);
                    } else {
                        $sent = $fcm->lockDevice($this->record);
                        DeviceActions::notifyDelivery('Perintah Kunci Layar Diproses', $sent, $fcm);
                    }
                    $this->record->refresh();
                }),
            DeviceActions::locateNow(),
            Action::make('ring_beacon')
                ->label('Bunyikan HP')
                ->color('gray')
                ->outlined()
                ->requiresConfirmation()
                ->modalHeading('Bunyikan HP Anak?')
                ->modalDescription('Memutar nada dering alarm keras dan getar selama 30 detik (menembus mode senyap) untuk membantu mencari HP.')
                ->modalSubmitActionLabel('Bunyikan Sekarang')
                ->action(function (\App\Services\FcmService $fcm) {
                    $this->ringBeacon($fcm);
                }),
            Action::make('sync_rules')
                ->label('Sync')
                ->icon('heroicon-o-arrow-path')
                ->color(function (): string {
                    if ($this->record->desired_version > $this->record->applied_version) {
                        return 'danger';
                    }
                    return $this->justSynced ? 'success' : 'gray';
                })
                ->outlined(fn (): bool => $this->record->desired_version <= $this->record->applied_version && ! $this->justSynced)
                ->action(function (\App\Services\FcmService $fcm) {
                    $sent = $fcm->syncRules($this->record);
                    DeviceActions::notifyDelivery('Sinkronisasi Aturan Diproses', $sent, $fcm);
                    $this->record->refresh();
                    if ($this->record->desired_version <= $this->record->applied_version) {
                        $this->justSynced = true;
                        $this->dispatch('pg-synced');
                    }
                }),
        ];
    }

    public function viewAlertsAction(): Action
    {
        return Action::make('viewAlerts')
            ->modalHeading('Peringatan Keamanan')
            ->modalDescription('Riwayat percobaan PIN tidak sah, lockout, dan peringatan geofence.')
            ->modalSubmitAction(false)
            ->modalCancelActionLabel('Tutup')
            ->infolist([
                RepeatableEntry::make('alerts')
                    ->label('')
                    ->getStateUsing(fn () => $this->record->alerts()->latest()->limit(20)->get())
                    ->schema([
                        TextEntry::make('type')
                            ->label('Tipe')
                            ->badge()
                            ->color('danger'),
                        TextEntry::make('message')
                            ->label('Pesan'),
                        TextEntry::make('created_at')
                            ->label('Waktu')
                            ->dateTime('d M Y H:i'),
                    ])
                    ->columns(3),
            ]);
    }
}
