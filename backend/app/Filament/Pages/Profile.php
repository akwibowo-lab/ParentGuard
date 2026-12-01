<?php

namespace App\Filament\Pages;

use App\Models\Device;
use App\Models\User;
use App\Services\CoParentService;
use App\Services\ProfileService;
use App\Services\TotpService;
use Filament\Notifications\Notification;
use Filament\Pages\Page;
use Illuminate\Contracts\Support\Htmlable;
use Illuminate\Support\Facades\App;
use Illuminate\Support\Facades\Auth;
use Illuminate\Support\Facades\Hash;
use Illuminate\Support\Facades\RateLimiter;
use Illuminate\Validation\Rule;
use Livewire\WithFileUploads;

class Profile extends Page
{
    use WithFileUploads;

    protected static ?string $slug = 'profile';
    protected static bool $shouldRegisterNavigation = false;
    protected string $view = 'filament.pages.profile';

    public string $name = '';
    public string $email = '';
    public string $timezone = 'Asia/Jakarta';
    public string $locale = 'id';

    /** @var mixed */
    public $avatarUpload = null;

    public string $currentPassword = '';
    public string $newPassword = '';
    public string $newPasswordConfirmation = '';

    public string $logoutPassword = '';

    public string $pinCurrentPassword = '';
    public string $newWebPin = '';
    public string $newWebPinConfirmation = '';

    public ?string $pendingTotpSecret = null;
    public ?string $pendingTotpQrSvg = null;
    public string $totpConfirmCode = '';
    public string $totpDisablePassword = '';

    /** @var array<int, string> */
    public array $freshRecoveryCodes = [];

    public string $coParentName = '';
    public string $coParentEmail = '';
    public string $coParentPassword = '';
    public string $coParentPasswordConfirmation = '';
    public string $coParentOwnerPassword = '';

    /** @var array<int, int|string> */
    public array $coParentDeviceIds = [];

    /** @var array<int, array<int, int|string>> */
    public array $coParentEditDevices = [];

    public function mount(): void
    {
        $user = Auth::user();
        $this->name = (string) $user->name;
        $this->email = (string) $user->email;
        $this->timezone = (string) ($user->timezone ?: 'Asia/Jakarta');
        $this->locale = (string) ($user->locale ?: 'id');
        $this->syncCoParentFormState();
    }

    private function syncCoParentFormState(): void
    {
        $user = Auth::user();
        $this->coParentDeviceIds = $user->devices()->pluck('id')->map(fn ($id) => (string) $id)->all();

        $coParents = app(CoParentService::class)->listCoParentsForOwner($user);
        $this->coParentEditDevices = [];
        foreach ($coParents as $entry) {
            $cpId = $entry['user']->id;
            $this->coParentEditDevices[$cpId] = $entry['devices']
                ->pluck('id')
                ->map(fn ($id) => (string) $id)
                ->all();
        }
    }

    public function getTitle(): string | Htmlable
    {
        return __('pg.profile_title');
    }

    public function getBreadcrumbs(): array
    {
        return [
            url('/admin') => 'Beranda',
            '' => __('pg.profile_title'),
        ];
    }

    private function checkRateLimit(string $action): bool
    {
        $key = "profile:{$action}:" . Auth::id();
        if (RateLimiter::tooManyAttempts($key, 10)) {
            $seconds = RateLimiter::availableIn($key);
            Notification::make()
                ->title('Terlalu banyak percobaan')
                ->body("Silakan tunggu {$seconds} detik sebelum mencoba lagi.")
                ->danger()
                ->send();

            return false;
        }
        RateLimiter::hit($key, 60);

        return true;
    }

    public function saveProfile(ProfileService $service): void
    {
        if (! $this->checkRateLimit('update')) {
            return;
        }

        $user = Auth::user();
        $this->validate([
            'name' => ['required', 'string', 'max:120'],
            'email' => ['required', 'email', 'max:255', Rule::unique('users', 'email')->ignore($user->id)],
            'timezone' => ['required', 'string', 'timezone'],
            'locale' => ['required', 'in:id,en'],
        ], [
            'name.required' => 'Nama wajib diisi.',
            'email.required' => 'Email wajib diisi.',
            'email.email' => 'Format email tidak valid.',
            'email.unique' => 'Email sudah digunakan akun lain.',
        ]);

        $localeChanged = $this->locale !== $user->locale;

        $emailChanged = $service->updateProfile(
            $user,
            $this->name,
            $this->email,
            $this->timezone,
            $this->locale,
            request()->ip(),
            request()->userAgent(),
        );

        App::setLocale($this->locale);

        Notification::make()
            ->title('Profil diperbarui')
            ->body($emailChanged
                ? 'Email diubah. Silakan verifikasi ulang melalui tautan yang dikirim ke email baru.'
                : 'Perubahan nama dan preferensi berhasil disimpan.')
            ->success()
            ->send();

        if ($localeChanged) {
            $this->redirect(Profile::getUrl());
        }
    }

    public function resendVerification(): void
    {
        if (! $this->checkRateLimit('verify-email')) {
            return;
        }

        $user = Auth::user();
        if ($user->hasVerifiedEmail()) {
            return;
        }

        try {
            $user->sendEmailVerificationNotification();
            Notification::make()
                ->title('Tautan verifikasi dikirim')
                ->body('Periksa kotak masuk email Anda.')
                ->success()
                ->send();
        } catch (\Throwable) {
            Notification::make()
                ->title('Gagal mengirim email verifikasi')
                ->body('Periksa konfigurasi mail server.')
                ->danger()
                ->send();
        }
    }

    public function saveAvatar(ProfileService $service): void
    {
        if (! $this->checkRateLimit('avatar')) {
            return;
        }

        $this->validate([
            'avatarUpload' => ['required', 'file', 'max:2048'],
        ], [
            'avatarUpload.required' => 'Pilih foto terlebih dahulu.',
            'avatarUpload.max' => 'Ukuran foto maksimal 2 MB.',
        ]);

        $service->uploadAvatar(
            Auth::user(),
            $this->avatarUpload,
            request()->ip(),
            request()->userAgent(),
        );

        $this->avatarUpload = null;

        Notification::make()
            ->title('Foto profil diperbarui')
            ->success()
            ->send();
    }

    public function removeAvatar(ProfileService $service): void
    {
        if (! $this->checkRateLimit('avatar')) {
            return;
        }

        $service->deleteAvatar(Auth::user(), request()->ip(), request()->userAgent());

        Notification::make()
            ->title('Foto profil dihapus')
            ->success()
            ->send();
    }

    public function updatePassword(ProfileService $service): void
    {
        if (! $this->checkRateLimit('password')) {
            return;
        }

        $this->validate([
            'currentPassword' => ['required', 'string'],
            'newPassword' => ['required', 'string', 'min:10', 'same:newPasswordConfirmation'],
            'newPasswordConfirmation' => ['required', 'string'],
        ], [
            'currentPassword.required' => 'Password saat ini wajib diisi.',
            'newPassword.min' => 'Password baru minimal 10 karakter.',
            'newPassword.same' => 'Konfirmasi password tidak cocok.',
        ]);

        $service->changePassword(
            Auth::user(),
            $this->currentPassword,
            $this->newPassword,
            session()->getId(),
            request()->ip(),
            request()->userAgent(),
        );

        $this->currentPassword = '';
        $this->newPassword = '';
        $this->newPasswordConfirmation = '';

        Notification::make()
            ->title('Password berhasil diubah')
            ->body('Semua sesi login lain dan token lama telah dibatalkan.')
            ->success()
            ->send();
    }

    public function logoutOtherDevices(ProfileService $service): void
    {
        if (! $this->checkRateLimit('sessions')) {
            return;
        }

        $this->validate([
            'logoutPassword' => ['required', 'string'],
        ], [
            'logoutPassword.required' => 'Masukkan password saat ini untuk konfirmasi.',
        ]);

        $count = $service->logoutOtherSessions(
            Auth::user(),
            $this->logoutPassword,
            session()->getId(),
            request()->ip(),
            request()->userAgent(),
        );

        $this->logoutPassword = '';

        Notification::make()
            ->title('Perangkat lain dikeluarkan')
            ->body("{$count} sesi lain dan seluruh token API lama telah dicabut.")
            ->success()
            ->send();
    }

    public function updateWebPin(): void
    {
        if (! $this->checkRateLimit('web-pin')) {
            return;
        }

        $this->validate([
            'pinCurrentPassword' => ['required', 'string'],
            'newWebPin' => ['required', 'regex:/^\d{7}$/', 'same:newWebPinConfirmation'],
            'newWebPinConfirmation' => ['required'],
        ], [
            'pinCurrentPassword.required' => 'Masukkan password saat ini.',
            'newWebPin.regex' => 'PIN Web harus tepat 7 digit angka.',
            'newWebPin.same' => 'Konfirmasi PIN Web tidak cocok.',
        ]);

        $user = Auth::user();
        if (! Hash::check($this->pinCurrentPassword, $user->password)) {
            $this->addError('pinCurrentPassword', 'Password saat ini tidak sesuai.');
            return;
        }

        $user->forceFill(['web_pin_hash' => Hash::make($this->newWebPin)])->save();
        session(['pg_pin_verified' => true]);

        $this->pinCurrentPassword = '';
        $this->newWebPin = '';
        $this->newWebPinConfirmation = '';

        Notification::make()
            ->title('PIN Web diperbarui')
            ->success()
            ->send();
    }

    public function startTotpSetup(TotpService $totp): void
    {
        $user = Auth::user();
        $secret = $totp->generateSecret();
        $uri = $totp->buildOtpAuthUri('ParentGuard', $user->email, $secret);

        $this->pendingTotpSecret = $secret;
        $this->pendingTotpQrSvg = $totp->renderQrSvg($uri);
        $this->totpConfirmCode = '';
    }

    public function confirmTotpSetup(TotpService $totp): void
    {
        if (! $this->checkRateLimit('totp-setup')) {
            return;
        }

        $this->validate([
            'totpConfirmCode' => ['required', 'regex:/^\d{6}$/'],
        ], [
            'totpConfirmCode.regex' => 'Masukkan 6 digit kode dari Authenticator.',
        ]);

        if (! $this->pendingTotpSecret || ! $totp->verifyCode($this->pendingTotpSecret, $this->totpConfirmCode)) {
            $this->addError('totpConfirmCode', 'Kode Authenticator tidak cocok. Coba lagi.');
            return;
        }

        $user = Auth::user();
        $codes = $totp->generateRecoveryCodes();

        $user->forceFill([
            'totp_secret' => $this->pendingTotpSecret,
            'totp_enabled' => true,
            'recovery_codes_hash' => $codes['hashed'],
        ])->save();

        session(['pg_totp_verified' => true]);
        $this->pendingTotpSecret = null;
        $this->pendingTotpQrSvg = null;
        $this->totpConfirmCode = '';
        $this->freshRecoveryCodes = $codes['plain'];

        Notification::make()
            ->title('Google Authenticator aktif')
            ->body('Simpan kode pemulihan yang ditampilkan dengan aman.')
            ->success()
            ->send();
    }

    public function disableTotp(): void
    {
        if (! $this->checkRateLimit('totp-disable')) {
            return;
        }

        $this->validate([
            'totpDisablePassword' => ['required', 'string'],
        ], [
            'totpDisablePassword.required' => 'Masukkan password saat ini.',
        ]);

        $user = Auth::user();
        if (! Hash::check($this->totpDisablePassword, $user->password)) {
            $this->addError('totpDisablePassword', 'Password saat ini tidak sesuai.');
            return;
        }

        $user->forceFill([
            'totp_secret' => null,
            'totp_enabled' => false,
        ])->save();

        $this->totpDisablePassword = '';
        session()->forget('pg_totp_verified');

        Notification::make()
            ->title('Google Authenticator dinonaktifkan')
            ->success()
            ->send();
    }

    public function regenerateRecoveryCodes(TotpService $totp): void
    {
        if (! $this->checkRateLimit('recovery-regen')) {
            return;
        }

        $codes = $totp->generateRecoveryCodes();
        Auth::user()->forceFill(['recovery_codes_hash' => $codes['hashed']])->save();
        $this->freshRecoveryCodes = $codes['plain'];

        Notification::make()
            ->title('Kode pemulihan baru dibuat')
            ->body('Kode pemulihan lama tidak berlaku lagi.')
            ->success()
            ->send();
    }

    public function addCoParent(CoParentService $service): void
    {
        if (! $this->checkRateLimit('co-parent-add')) {
            return;
        }

        $this->validate([
            'coParentOwnerPassword' => ['required', 'string'],
            'coParentEmail' => ['required', 'email', 'max:255'],
            'coParentName' => ['nullable', 'string', 'max:120'],
            'coParentPassword' => ['nullable', 'string', 'max:128', 'same:coParentPasswordConfirmation'],
            'coParentPasswordConfirmation' => ['nullable', 'string', 'max:128'],
            'coParentDeviceIds' => ['required', 'array', 'min:1'],
        ], [
            'coParentOwnerPassword.required' => 'Masukkan password login akun Anda untuk konfirmasi.',
            'coParentEmail.required' => 'Email admin kedua wajib diisi.',
            'coParentEmail.email' => 'Format email tidak valid.',
            'coParentPassword.same' => 'Ulangi password akun baru harus sama persis.',
            'coParentDeviceIds.required' => 'Pilih minimal satu perangkat anak.',
            'coParentDeviceIds.min' => 'Pilih minimal satu perangkat anak.',
        ]);

        $owner = Auth::user();
        if (! Hash::check($this->coParentOwnerPassword, (string) $owner->password)) {
            $this->addError('coParentOwnerPassword', "Password login akun Anda ({$owner->email}) tidak sesuai.");
            return;
        }

        $res = $service->addOrShareCoParent(
            owner: $owner,
            name: $this->coParentName,
            email: $this->coParentEmail,
            password: $this->coParentPassword !== '' ? $this->coParentPassword : null,
            deviceIds: $this->coParentDeviceIds,
            ip: request()->ip(),
            userAgent: request()->userAgent(),
        );

        $this->coParentName = '';
        $this->coParentEmail = '';
        $this->coParentPassword = '';
        $this->coParentPasswordConfirmation = '';
        $this->coParentOwnerPassword = '';
        $this->syncCoParentFormState();

        Notification::make()
            ->title($res['created'] ? 'Akun admin kedua dibuat' : 'Akses admin kedua dibagikan')
            ->body($res['created']
                ? "Akun {$res['co_parent']->email} kini dapat login dan mengelola {$res['device_count']} perangkat. Minta pasangan mengatur PIN Web / 2FA di halaman Profil."
                : "Akun {$res['co_parent']->email} kini dapat mengakses {$res['device_count']} perangkat anak Anda.")
            ->success()
            ->send();
    }

    public function updateCoParentDevices(int $coParentId, CoParentService $service): void
    {
        if (! $this->checkRateLimit('co-parent-update')) {
            return;
        }

        $coParent = User::find($coParentId);
        if (! $coParent) {
            return;
        }

        $count = $service->syncDevicesForCoParent(
            owner: Auth::user(),
            coParent: $coParent,
            deviceIds: $this->coParentEditDevices[$coParentId] ?? [],
            ip: request()->ip(),
            userAgent: request()->userAgent(),
        );

        $this->syncCoParentFormState();

        Notification::make()
            ->title($count > 0 ? 'Akses perangkat diperbarui' : 'Akses admin kedua dicabut')
            ->body($count > 0
                ? "{$coParent->name} kini memiliki akses ke {$count} perangkat."
                : "Seluruh akses {$coParent->name} ke perangkat Anda telah dicabut.")
            ->success()
            ->send();
    }

    public function revokeCoParent(int $coParentId, CoParentService $service): void
    {
        if (! $this->checkRateLimit('co-parent-revoke')) {
            return;
        }

        $coParent = User::find($coParentId);
        if (! $coParent) {
            return;
        }

        $service->revokeCoParent(
            owner: Auth::user(),
            coParent: $coParent,
            ip: request()->ip(),
            userAgent: request()->userAgent(),
        );

        $this->syncCoParentFormState();

        Notification::make()
            ->title('Akses admin kedua dicabut')
            ->body("{$coParent->name} tidak lagi memiliki akses ke perangkat anak Anda.")
            ->success()
            ->send();
    }

    public function leaveSharedDevice(int $deviceId, CoParentService $service): void
    {
        if (! $this->checkRateLimit('co-parent-leave')) {
            return;
        }

        $device = Device::find($deviceId);
        if (! $device) {
            return;
        }

        if ($service->leaveDevice(Auth::user(), $device, request()->ip(), request()->userAgent())) {
            Notification::make()
                ->title('Akses perangkat dilepas')
                ->body("Anda tidak lagi terhubung sebagai co-parent untuk {$device->name}.")
                ->success()
                ->send();
        }
    }
}
