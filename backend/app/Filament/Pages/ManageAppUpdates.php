<?php

namespace App\Filament\Pages;

use App\Models\AppRelease;
use App\Models\Device;
use App\Models\ParentPushToken;
use App\Models\User;
use App\Services\AppReleaseNotificationService;
use App\Services\FcmService;
use App\Services\ParentPushService;
use BackedEnum;
use Filament\Notifications\Notification;
use Filament\Pages\Page;
use Filament\Support\Icons\Heroicon;
use Illuminate\Contracts\Support\Htmlable;
use Illuminate\Support\Facades\Auth;
use Illuminate\Support\Facades\Storage;
use Livewire\WithFileUploads;

class ManageAppUpdates extends Page
{
    use WithFileUploads;

    protected static ?string $slug = 'app-updates';
    protected static string | BackedEnum | null $navigationIcon = Heroicon::OutlinedArrowUpTray;
    protected static ?string $navigationLabel = 'Pembaruan Aplikasi';
    protected static ?int $navigationSort = 1;

    protected string $view = 'filament.pages.manage-app-updates';

    /** @var mixed */
    public $apkUpload = null;

    public string $activeTab = 'child';
    public string $appType = 'child';
    public string $versionCode = '';
    public string $versionName = '';
    public string $channel = 'stable';
    public bool $mandatory = false;
    public string $notes = '';

    public function getTitle(): string | Htmlable
    {
        return 'Pembaruan Aplikasi (OTA)';
    }

    public function getSubheading(): string | Htmlable | null
    {
        return 'Unggah APK bertanda tangan resmi untuk memperbarui aplikasi ParentGuard di HP anak secara otomatis.';
    }

    public function setTab(string $tab): void
    {
        $this->activeTab = in_array($tab, ['child', 'admin'], true) ? $tab : 'child';
        $this->appType = $this->activeTab;
    }

    public function uploadRelease(): void
    {
        $this->validate([
            'apkUpload' => ['required', 'file', 'max:102400'],
            'appType' => ['required', 'in:child,admin'],
            'versionCode' => ['required', 'integer', 'min:1'],
            'versionName' => ['required', 'string', 'max:64'],
            'channel' => ['required', 'in:stable,beta'],
            'notes' => ['nullable', 'string', 'max:5000'],
        ]);

        $realPath = $this->apkUpload->getRealPath();
        $sha256 = strtolower(hash_file('sha256', $realPath));
        $size = (int) $this->apkUpload->getSize();
        $safeVer = preg_replace('/[^A-Za-z0-9._-]/', '_', $this->versionName);
        $prefix = $this->appType === 'admin' ? 'parentguard-admin' : 'parentguard';
        $filename = sprintf('%s-v%s-%d-%s.apk', $prefix, $safeVer, (int) $this->versionCode, substr($sha256, 0, 8));
        $path = $this->apkUpload->storeAs('app-releases', $filename, 'local');

        $release = AppRelease::create([
            'app_type' => $this->appType,
            'version_code' => (int) $this->versionCode,
            'version_name' => trim($this->versionName),
            'sha256' => $sha256,
            'size' => $size,
            'file_path' => $path,
            'notes' => trim($this->notes) !== '' ? trim($this->notes) : null,
            'channel' => $this->channel,
            'mandatory' => $this->mandatory,
        ]);

        if ($this->appType === 'child') {
            app(AppReleaseNotificationService::class)->notifyParents($release);
        } else {
            $this->notifyAdminUsersOfRelease($release);
        }

        $this->reset(['apkUpload', 'versionCode', 'versionName', 'notes', 'mandatory']);
        $this->appType = $this->activeTab;
        $this->channel = 'stable';

        Notification::make()
            ->title('Rilis APK berhasil diunggah')
            ->success()
            ->send();
    }

    public function deleteRelease(int $releaseId): void
    {
        $release = AppRelease::find($releaseId);
        if (! $release) {
            return;
        }

        if ($release->file_path && Storage::disk('local')->exists($release->file_path)) {
            Storage::disk('local')->delete($release->file_path);
        }
        $release->delete();

        Notification::make()
            ->title('Rilis dihapus')
            ->success()
            ->send();
    }

    public function getHasPendingUpdatesProperty(): bool
    {
        $latest = AppRelease::query()
            ->where('app_type', $this->activeTab)
            ->where('channel', 'stable')
            ->orderByDesc('version_code')
            ->first();

        if (! $latest) {
            return false;
        }

        if ($this->activeTab === 'child') {
            return $this->devices->contains(
                fn (Device $d) => is_null($d->unpaired_at) && (int) ($d->app_version_code ?? 0) < (int) $latest->version_code
            );
        }

        return $this->adminDevices->contains(
            fn (ParentPushToken $t) => version_compare((string) ($t->app_version ?: '0.0.0'), (string) $latest->version_name, '<')
        );
    }

    public function checkUpdatesForActiveTab(): void
    {
        $latest = AppRelease::query()
            ->where('app_type', $this->activeTab)
            ->where('channel', 'stable')
            ->orderByDesc('version_code')
            ->first();

        if (! $latest) {
            Notification::make()
                ->title('Belum ada rilis tersedia')
                ->warning()
                ->send();
            return;
        }

        if ($this->activeTab === 'child') {
            $outdated = $this->devices->filter(
                fn (Device $d) => (int) ($d->app_version_code ?? 0) < (int) $latest->version_code
            );
            if ($outdated->isEmpty()) {
                Notification::make()
                    ->title("Semua perangkat anak sudah versi terbaru (v{$latest->version_name})")
                    ->success()
                    ->send();
                return;
            }
            $names = $outdated->pluck('name')->implode(', ');
            Notification::make()
                ->title("Tersedia update v{$latest->version_name} untuk {$outdated->count()} perangkat: {$names}")
                ->info()
                ->send();
            return;
        }

        $outdatedAdmin = $this->adminDevices->filter(
            fn (ParentPushToken $t) => version_compare((string) ($t->app_version ?: '0.0.0'), (string) $latest->version_name, '<')
        );
        if ($outdatedAdmin->isEmpty()) {
            Notification::make()
                ->title("Semua perangkat admin sudah versi terbaru (v{$latest->version_name})")
                ->success()
                ->send();
            return;
        }
        Notification::make()
            ->title("Tersedia update v{$latest->version_name} untuk {$outdatedAdmin->count()} perangkat admin")
            ->info()
            ->send();
    }

    public function installUpdatesForActiveTab(): void
    {
        $latest = AppRelease::query()
            ->where('app_type', $this->activeTab)
            ->where('channel', 'stable')
            ->orderByDesc('version_code')
            ->first();

        if (! $latest) {
            Notification::make()
                ->title('Belum ada rilis untuk dipasang')
                ->warning()
                ->send();
            return;
        }

        if ($this->activeTab === 'child') {
            $outdated = $this->devices->filter(
                fn (Device $d) => is_null($d->unpaired_at) && (int) ($d->app_version_code ?? 0) < (int) $latest->version_code
            );

            if ($outdated->isEmpty()) {
                Notification::make()
                    ->title("Semua perangkat anak sudah v{$latest->version_name}")
                    ->success()
                    ->send();
                return;
            }

            $fcm = app(FcmService::class);
            $sent = 0;
            foreach ($outdated as $device) {
                if ($fcm->sendToDevice($device, ['cmd' => 'check_update'])) {
                    $sent++;
                }
            }

            Notification::make()
                ->title("Perintah install v{$latest->version_name} dikirim ke {$sent} perangkat anak")
                ->success()
                ->send();
            return;
        }

        $outdatedAdmin = $this->adminDevices->filter(
            fn (ParentPushToken $t) => version_compare((string) ($t->app_version ?: '0.0.0'), (string) $latest->version_name, '<')
        );
        if ($outdatedAdmin->isEmpty()) {
            Notification::make()
                ->title("Semua perangkat admin sudah v{$latest->version_name}")
                ->success()
                ->send();
            return;
        }

        $sent = $this->notifyAdminUsersOfRelease($latest, Auth::user());

        Notification::make()
            ->title("Permintaan install v{$latest->version_name} dikirim ke {$sent} perangkat admin")
            ->success()
            ->send();
    }

    private function notifyAdminUsersOfRelease(AppRelease $release, ?User $onlyUser = null): int
    {
        $push = app(ParentPushService::class);
        $users = $onlyUser ? collect([$onlyUser]) : User::whereHas('pushTokens')->get();
        $total = 0;

        foreach ($users as $user) {
            $total += $push->sendToUser(
                $user,
                [
                    'type' => 'admin_app_update',
                    'version_code' => (string) $release->version_code,
                    'version_name' => (string) $release->version_name,
                    'title' => "Update ParentGuard Admin v{$release->version_name}",
                    'body' => 'Ketuk untuk mengunduh dan memasang pembaruan aplikasi.',
                ],
                [
                    'title' => "Update ParentGuard Admin v{$release->version_name}",
                    'body' => 'Ketuk untuk mengunduh dan memasang pembaruan aplikasi.',
                ],
            );
        }

        return $total;
    }

    public function getChildReleasesProperty()
    {
        return AppRelease::query()
            ->where('app_type', 'child')
            ->orderByDesc('version_code')
            ->orderByDesc('id')
            ->limit(20)
            ->get();
    }

    public function getAdminReleasesProperty()
    {
        return AppRelease::query()
            ->where('app_type', 'admin')
            ->orderByDesc('version_code')
            ->orderByDesc('id')
            ->limit(20)
            ->get();
    }

    public function getAdminDevicesProperty()
    {
        return ParentPushToken::query()
            ->where('user_id', Auth::id())
            ->orderByDesc('last_used_at')
            ->orderByDesc('id')
            ->get();
    }

    public function getDevicesProperty()
    {
        return Device::query()
            ->accessibleBy(Auth::id())
            ->orderBy('name')
            ->get();
    }
}
