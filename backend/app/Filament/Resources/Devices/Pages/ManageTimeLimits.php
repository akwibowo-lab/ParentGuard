<?php

namespace App\Filament\Resources\Devices\Pages;

use App\Filament\Resources\Devices\DeviceActions;
use App\Filament\Resources\Devices\DeviceResource;
use App\Services\AppPolicyService;
use App\Services\FcmService;
use Filament\Resources\Pages\Concerns\InteractsWithRecord;
use Filament\Resources\Pages\Page;
use Illuminate\Contracts\Support\Htmlable;

class ManageTimeLimits extends Page
{
    use InteractsWithRecord;

    protected static string $resource = DeviceResource::class;

    protected string $view = 'filament.resources.devices.pages.manage-time-limits';

    public string $packageName = '';

    public int|string $presetMinutes = 60;

    public ?int $customMinutes = 45;

    public function mount(int|string $record): void
    {
        $this->record = $this->resolveRecord($record);
    }

    public function getTitle(): string | Htmlable
    {
        return 'Batas waktu layar';
    }

    public function getSubheading(): string | Htmlable | null
    {
        return 'Pilih aplikasi dan berapa lama boleh dipakai per hari.';
    }

    public function getBreadcrumbs(): array
    {
        return [
            DeviceResource::getUrl('view', ['record' => $this->record]) => '← ' . $this->record->name,
        ];
    }

    public function selectPreset(int|string $value): void
    {
        $this->presetMinutes = $value;
    }

    public function saveLimit(FcmService $fcm): void
    {
        $minutes = $this->presetMinutes === 'custom'
            ? (int) ($this->customMinutes ?? 0)
            : (int) $this->presetMinutes;

        $this->validate([
            'packageName' => ['required', 'string', 'max:255'],
        ], [
            'packageName.required' => 'Pilih atau masukkan aplikasi terlebih dahulu.',
        ]);

        if ($minutes < 1 || $minutes > 1440) {
            $this->addError('customMinutes', 'Batas waktu harus antara 1 sampai 1440 menit.');

            return;
        }

        $pkg = trim($this->packageName);

        if (app(AppPolicyService::class)->isBlocked($this->record, $pkg)) {
            $this->addError('packageName', 'Aplikasi ini sedang diblokir. Buka blokir terlebih dahulu untuk mengatur batas waktu.');

            return;
        }

        $this->record->timeLimits()->updateOrCreate(
            ['package_name' => $pkg],
            [
                'daily_limit_minutes' => $minutes,
                'is_active' => true,
                'paused_by_block' => false,
            ],
        );

        $sent = $fcm->syncRules($this->record);
        DeviceActions::notifyDelivery('Batas waktu layar disimpan', $sent, $fcm);

        $this->packageName = '';
        $this->presetMinutes = 60;
    }

    public function deleteLimit(int $limitId, FcmService $fcm): void
    {
        $this->record->timeLimits()->whereKey($limitId)->delete();
        $sent = $fcm->syncRules($this->record);
        DeviceActions::notifyDelivery('Batas waktu layar dihapus', $sent, $fcm);
    }
}
