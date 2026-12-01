<?php

namespace App\Filament\Resources\Devices\Pages;

use App\Filament\Resources\Devices\DeviceActions;
use App\Filament\Resources\Devices\DeviceResource;
use App\Models\AccountAuditLog;
use App\Services\AppPolicyService;
use App\Services\FcmService;
use Filament\Notifications\Notification;
use Filament\Resources\Pages\Concerns\InteractsWithRecord;
use Filament\Resources\Pages\Page;
use Illuminate\Contracts\Support\Htmlable;

class ManageLockedApps extends Page
{
    use InteractsWithRecord;

    protected static string $resource = DeviceResource::class;

    protected string $view = 'filament.resources.devices.pages.manage-locked-apps';

    public string $packageToLock = '';

    /** @var array<int, string> */
    public array $selectedPackages = [];

    public string $search = '';

    public string $uninstallPackageInput = '';

    public string $uninstallConfirmInput = '';

    public function mount(int|string $record): void
    {
        $this->record = $this->resolveRecord($record);
        $this->selectedPackages = array_values($this->record->locked_packages ?? []);
    }

    public function getTitle(): string | Htmlable
    {
        return 'Kontrol Aplikasi';
    }

    public function getSubheading(): string | Htmlable | null
    {
        return 'Atur kebijakan (Bebas, Batas waktu, Diblokir) atau uninstall aplikasi pihak ketiga dari jarak jauh.';
    }

    public function getBreadcrumbs(): array
    {
        return [
            DeviceResource::getUrl('view', ['record' => $this->record]) => $this->record->name,
            '' => 'Kontrol Aplikasi',
        ];
    }

    public function setAppPolicy(
        string $package,
        string $status,
        ?int $minutes = null,
        ?FcmService $fcm = null,
    ): void {
        $fcm ??= app(FcmService::class);
        $policy = app(AppPolicyService::class);

        if (! in_array($status, [
            AppPolicyService::STATUS_FREE,
            AppPolicyService::STATUS_LIMIT,
            AppPolicyService::STATUS_BLOCKED,
        ], true)) {
            return;
        }

        $wasBlocked = $policy->isBlocked($this->record, $package);
        $result = $policy->setSingleAppPolicy($this->record, $package, $status, $minutes);

        $this->record->refresh();
        $this->selectedPackages = array_values($this->record->locked_packages ?? []);

        if ($status === AppPolicyService::STATUS_BLOCKED && ! $wasBlocked) {
            $fcm->lockApp($this->record, $package);
        } elseif ($status !== AppPolicyService::STATUS_BLOCKED && $wasBlocked) {
            $fcm->unlockApp($this->record, $package);
        }

        $sent = $fcm->syncRules($this->record);

        $title = match ($status) {
            AppPolicyService::STATUS_BLOCKED => $result['paused_limit_minutes'] !== null
                ? "Aplikasi diblokir (batas {$result['paused_limit_minutes']} mnt dinonaktifkan sementara)"
                : 'Aplikasi diblokir',
            AppPolicyService::STATUS_LIMIT => 'Batas waktu aplikasi disimpan',
            default => 'Status aplikasi diubah ke Bebas',
        };

        DeviceActions::notifyDelivery($title, $sent, $fcm);
    }

    public function saveSelectedApps(FcmService $fcm): void
    {
        $result = app(AppPolicyService::class)->syncBlockedPackages($this->record, $this->selectedPackages);
        $this->record->refresh();
        $this->selectedPackages = array_values($this->record->locked_packages ?? []);

        foreach ($result['newly_blocked'] as $pkg) {
            $fcm->lockApp($this->record, $pkg);
        }
        foreach ($result['newly_unblocked'] as $pkg) {
            $fcm->unlockApp($this->record, $pkg);
        }
        $sent = $fcm->syncRules($this->record);

        $title = 'Daftar aplikasi dikunci disimpan';
        if (! empty($result['restored_limits'])) {
            $title .= ' (' . count($result['restored_limits']) . ' batas waktu dipulihkan)';
        }

        DeviceActions::notifyDelivery($title, $sent, $fcm);
    }

    public function lockSelectedApp(FcmService $fcm): void
    {
        $this->validate([
            'packageToLock' => ['required', 'string', 'max:255'],
        ], [
            'packageToLock.required' => 'Masukkan package aplikasi.',
        ]);

        $pkg = trim($this->packageToLock);
        $this->setAppPolicy($pkg, AppPolicyService::STATUS_BLOCKED, null, $fcm);
        $this->packageToLock = '';
    }

    public function unlockApp(string $package, FcmService $fcm): void
    {
        $wasBlocked = app(AppPolicyService::class)->isBlocked($this->record, $package);
        $restored = app(AppPolicyService::class)->unblockApp($this->record, $package);

        $this->record->refresh();
        $this->selectedPackages = array_values($this->record->locked_packages ?? []);

        if ($wasBlocked) {
            $fcm->unlockApp($this->record, $package);
        }
        $sent = $fcm->syncRules($this->record);

        $title = $restored
            ? "Blokir dibuka (batas {$restored->daily_limit_minutes} mnt dipulihkan)"
            : 'Kunci aplikasi dibuka';

        DeviceActions::notifyDelivery($title, $sent, $fcm);
    }

    public function uninstallApp(string $package, string $confirmPackage, ?FcmService $fcm = null): void
    {
        $fcm ??= app(FcmService::class);
        $pkg = trim($package);
        $confirm = trim($confirmPackage);

        if ($pkg === '' || $pkg !== $confirm) {
            Notification::make()
                ->title('Konfirmasi nama paket tidak cocok')
                ->body('Ketik nama paket persis sama dengan aplikasi yang dipilih.')
                ->danger()
                ->send();
            return;
        }

        $appMeta = collect($this->record->installed_apps ?? [])->firstWhere('package', $pkg);
        if (! empty($appMeta['is_system'])) {
            Notification::make()
                ->title('Aplikasi sistem tidak dapat di-uninstall')
                ->body('Gunakan opsi Blokir untuk aplikasi sistem.')
                ->warning()
                ->send();
            return;
        }

        $sent = $fcm->uninstallApp($this->record, $pkg);
        AccountAuditLog::create([
            'user_id' => auth()->id() ?? $this->record->user_id,
            'action' => 'remote_uninstall_requested',
            'ip_address' => request()?->ip(),
            'user_agent' => request()?->userAgent(),
            'metadata' => [
                'device_id' => $this->record->id,
                'package' => $pkg,
                'dispatched' => $sent,
            ],
            'created_at' => now(),
        ]);

        if (! $sent) {
            Notification::make()
                ->title('Aplikasi dilindungi dan tidak dapat di-uninstall')
                ->danger()
                ->send();
            return;
        }

        DeviceActions::notifyDelivery("Perintah Uninstall {$pkg} Dikirim", $sent, $fcm);
    }

    public function submitManualUninstall(FcmService $fcm): void
    {
        $this->validate([
            'uninstallPackageInput' => ['required', 'string', 'max:255'],
            'uninstallConfirmInput' => ['required', 'string', 'max:255'],
        ], [
            'uninstallPackageInput.required' => 'Masukkan package aplikasi.',
            'uninstallConfirmInput.required' => 'Konfirmasi ulang package aplikasi.',
        ]);

        $this->uninstallApp($this->uninstallPackageInput, $this->uninstallConfirmInput, $fcm);
        $this->reset(['uninstallPackageInput', 'uninstallConfirmInput']);
    }
}
