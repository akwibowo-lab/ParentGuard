<?php

namespace App\Filament\Resources\Devices\Pages;

use App\Filament\Resources\Devices\DeviceResource;
use App\Services\PairingCodeService;
use Filament\Notifications\Notification;
use Filament\Resources\Pages\Concerns\InteractsWithRecord;
use Filament\Resources\Pages\Page;
use Illuminate\Contracts\Support\Htmlable;

class PairDevice extends Page
{
    use InteractsWithRecord;

    protected static string $resource = DeviceResource::class;

    protected string $view = 'filament.resources.devices.pages.pair-device';

    public ?string $qrSvg = null;
    public ?string $formattedCode = null;
    public ?string $expiresAtIso = null;
    public ?string $expiresAtLabel = null;
    public bool $isConnected = false;
    public bool $forceNewCode = false;

    public function mount(int | string $record): void
    {
        $this->record = $this->resolveRecord($record);
        $this->refreshConnectionStatus();

        if (! $this->isConnected) {
            $this->generateNewCode(silent: true);
        }
    }

    public function getTitle(): string | Htmlable
    {
        return 'Hubungkan HP';
    }

    public function getBreadcrumbs(): array
    {
        return [
            DeviceResource::getUrl('index') => 'Daftar HP Anak',
            DeviceResource::getUrl('view', ['record' => $this->record]) => $this->record->name,
            '' => 'Hubungkan HP',
        ];
    }

    public function refreshConnectionStatus(): void
    {
        $this->record->refresh();
        $hasUsedRecentCode = $this->record->pairingCodes()
            ->whereNotNull('used_at')
            ->where('used_at', '>=', now()->subMinutes(15))
            ->exists();

        $connected = $this->record->unpaired_at === null && $this->record->last_seen_at !== null;

        if ($connected && (! $this->forceNewCode || $hasUsedRecentCode)) {
            $this->isConnected = true;
            $this->forceNewCode = false;
            $this->qrSvg = null;
            $this->formattedCode = null;
            $this->expiresAtIso = null;
            $this->expiresAtLabel = null;
        } else {
            $this->isConnected = false;
        }
    }

    public function generateNewCode(bool $silent = false): void
    {
        $service = app(PairingCodeService::class);
        $generated = $service->generate($this->record, url('/'));

        $this->forceNewCode = true;
        $this->isConnected = false;
        $this->qrSvg = $generated['qr_svg'];
        $this->formattedCode = $generated['formatted_code'];
        $this->expiresAtIso = $generated['record']->expires_at->toIso8601String();
        $this->expiresAtLabel = $generated['record']->expires_at->timezone('Asia/Jakarta')->format('H:i') . ' WIB';

        if (! $silent) {
            Notification::make()
                ->title('Kode pairing baru dibuat')
                ->body('Kode lama otomatis dibatalkan. Berlaku selama 10 menit.')
                ->success()
                ->send();
        }
    }
}
