<?php

namespace App\Filament\Resources\Devices\Pages;

use App\Filament\Resources\Devices\DeviceActions;
use App\Filament\Resources\Devices\DeviceResource;
use App\Services\FcmService;
use Filament\Actions\Action;
use Filament\Actions\DeleteAction;
use Filament\Notifications\Notification;
use Filament\Resources\Pages\Concerns\InteractsWithRecord;
use Filament\Resources\Pages\Page;
use Illuminate\Contracts\Support\Htmlable;

class DeviceAdvancedSettings extends Page
{
    use InteractsWithRecord;

    protected static string $resource = DeviceResource::class;

    protected string $view = 'filament.resources.devices.pages.device-advanced-settings';

    public string $dnsPreset = 'off';

    public string $dnsHost = '';

    public function mount(int|string $record): void
    {
        $this->record = $this->resolveRecord($record);

        if (($this->record->dns_mode ?? 'opportunistic') === 'opportunistic') {
            $this->dnsPreset = 'off';
            $this->dnsHost = '';
        } else {
            $host = $this->record->dns_host ?? '';
            if (array_key_exists($host, DeviceActions::VERIFIED_DNS_PRESETS)) {
                $this->dnsPreset = $host;
                $this->dnsHost = $host;
            } else {
                $this->dnsPreset = 'custom';
                $this->dnsHost = $host;
            }
        }
    }

    public function getTitle(): string | Htmlable
    {
        return 'Pengaturan lanjutan';
    }

    public function getSubheading(): string | Htmlable | null
    {
        return 'Jarang diubah. Ubah hanya jika perlu.';
    }

    public function getBreadcrumbs(): array
    {
        return [
            DeviceResource::getUrl('view', ['record' => $this->record]) => '← ' . $this->record->name,
        ];
    }

    public function saveSettings(FcmService $fcm): void
    {
        if ($this->dnsPreset === 'off') {
            $mode = 'opportunistic';
            $host = null;
        } elseif (array_key_exists($this->dnsPreset, DeviceActions::VERIFIED_DNS_PRESETS)) {
            $mode = 'specified';
            $host = $this->dnsPreset;
        } else {
            $this->validate([
                'dnsHost' => ['required', 'string', 'max:255'],
            ], [
                'dnsHost.required' => 'Host Private DNS wajib diisi untuk mode kustom.',
            ]);
            $mode = 'specified';
            $host = trim($this->dnsHost);
        }

        $fcm->setDns($this->record, $mode, $host);
        $sent = $fcm->syncRules($this->record);

        DeviceActions::notifyDelivery('Pengaturan lanjutan disimpan', $sent, $fcm);
    }

    public function lockUsbDebuggingAction(): Action
    {
        return DeviceActions::setUsbDebugging()
            ->name('lockUsbDebugging')
            ->record($this->record);
    }

    public function unlockUsbDebuggingAction(): Action
    {
        return DeviceActions::unlockUsbDebugging()
            ->name('unlockUsbDebugging')
            ->record($this->record);
    }

    public function configureFrpAction(): Action
    {
        return DeviceActions::configureFrp()
            ->name('configureFrp')
            ->record($this->record);
    }

    public function newPairingTokenAction(): Action
    {
        return DeviceActions::regeneratePairingToken()
            ->name('newPairingToken')
            ->record($this->record);
    }

    public function unpairDeviceAction(): Action
    {
        return DeviceActions::unpair()
            ->name('unpairDevice')
            ->record($this->record);
    }

    public function deleteDeviceAction(): Action
    {
        return DeleteAction::make('deleteDevice')
            ->record($this->record)
            ->visible(fn (): bool => $this->record->isOwnedBy(auth()->id()))
            ->authorize(fn (): bool => $this->record->isOwnedBy(auth()->id()))
            ->modalHeading('Hapus Perangkat dari ParentGuard?')
            ->modalDescription('Semua data aturan, lokasi, dan riwayat perangkat ini akan dihapus permanen.')
            ->modalSubmitActionLabel('Ya, Hapus')
            ->successRedirectUrl(DeviceResource::getUrl('index'));
    }
}
