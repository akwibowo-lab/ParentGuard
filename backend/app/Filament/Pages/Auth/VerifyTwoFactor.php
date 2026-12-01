<?php

namespace App\Filament\Pages\Auth;

use App\Services\TotpService;
use Filament\Notifications\Notification;
use Filament\Pages\Page;
use Illuminate\Contracts\Support\Htmlable;
use Illuminate\Support\Facades\Auth;
use Illuminate\Support\Facades\Hash;
use Illuminate\Support\Facades\RateLimiter;

class VerifyTwoFactor extends Page
{
    protected static ?string $slug = 'verify-2fa';
    protected static bool $shouldRegisterNavigation = false;
    protected static string $layout = 'filament-panels::components.layout.base';
    protected string $view = 'filament.pages.auth.verify-two-factor';

    public string $newPin = '';
    public string $newPinConfirmation = '';
    public string $pinCode = '';
    public string $totpCode = '';
    public string $recoveryCode = '';
    public bool $useRecoveryMode = false;

    /** @var array<int, string> */
    public array $generatedRecoveryCodes = [];

    public function mount(): void
    {
        if (! Auth::check()) {
            $this->redirect('/admin/login');
            return;
        }

        if ($this->isAllVerified() && empty($this->generatedRecoveryCodes)) {
            $this->redirect('/admin');
        }
    }

    public function getTitle(): string | Htmlable
    {
        return 'Verifikasi Keamanan';
    }

    public function isAllVerified(): bool
    {
        $user = Auth::user();
        if (! $user) {
            return false;
        }

        $pinOk = ! empty($user->web_pin_hash) && session('pg_pin_verified') === true;
        $totpOk = ! $user->totp_enabled || session('pg_totp_verified') === true;

        return $pinOk && $totpOk;
    }

    public function currentStep(): string
    {
        if (! empty($this->generatedRecoveryCodes)) {
            return 'show_recovery';
        }

        $user = Auth::user();
        if (! $user || empty($user->web_pin_hash)) {
            return 'setup_pin';
        }

        if (session('pg_pin_verified') !== true) {
            return 'verify_pin';
        }

        if ($user->totp_enabled && session('pg_totp_verified') !== true) {
            return 'verify_totp';
        }

        return 'done';
    }

    public function setupPin(TotpService $totp): void
    {
        $this->validate([
            'newPin' => ['required', 'regex:/^\d{7}$/', 'same:newPinConfirmation'],
            'newPinConfirmation' => ['required'],
        ], [
            'newPin.required' => 'PIN Web wajib diisi.',
            'newPin.regex' => 'PIN Web harus tepat 7 digit angka.',
            'newPin.same' => 'Konfirmasi PIN tidak cocok.',
        ]);

        $user = Auth::user();
        $codes = $totp->generateRecoveryCodes();

        $user->forceFill([
            'web_pin_hash' => Hash::make($this->newPin),
            'recovery_codes_hash' => $codes['hashed'],
        ])->save();

        session(['pg_pin_verified' => true]);
        $this->newPin = '';
        $this->newPinConfirmation = '';
        $this->generatedRecoveryCodes = $codes['plain'];
    }

    public function verifyPin(): void
    {
        $key = 'web-pin-verify:' . Auth::id();
        if (RateLimiter::tooManyAttempts($key, 5)) {
            $seconds = RateLimiter::availableIn($key);
            $this->addError('pinCode', "Terlalu banyak percobaan salah. Tunggu {$seconds} detik.");
            return;
        }

        $this->validate([
            'pinCode' => ['required', 'regex:/^\d{7}$/'],
        ], [
            'pinCode.required' => 'Masukkan PIN Web Anda.',
            'pinCode.regex' => 'PIN Web tidak valid.',
        ]);

        $user = Auth::user();
        if (! $user->web_pin_hash || ! Hash::check($this->pinCode, $user->web_pin_hash)) {
            RateLimiter::hit($key, 60);
            $this->addError('pinCode', 'PIN Web tidak sesuai.');
            return;
        }

        RateLimiter::clear($key);
        session(['pg_pin_verified' => true]);
        $this->pinCode = '';

        if ($this->isAllVerified()) {
            $this->redirect('/admin');
        }
    }

    public function verifyTotp(TotpService $totp): void
    {
        $key = 'web-totp-verify:' . Auth::id();
        if (RateLimiter::tooManyAttempts($key, 5)) {
            $seconds = RateLimiter::availableIn($key);
            $this->addError('totpCode', "Terlalu banyak percobaan salah. Tunggu {$seconds} detik.");
            return;
        }

        $this->validate([
            'totpCode' => ['required', 'regex:/^\d{6}$/'],
        ], [
            'totpCode.required' => 'Masukkan kode dari Authenticator.',
            'totpCode.regex' => 'Kode Authenticator tidak valid.',
        ]);

        $user = Auth::user();
        if (! $user->totp_secret || ! $totp->verifyCode((string) $user->totp_secret, $this->totpCode)) {
            RateLimiter::hit($key, 60);
            $this->addError('totpCode', 'Kode Authenticator tidak valid atau sudah kadaluarsa.');
            return;
        }

        RateLimiter::clear($key);
        session(['pg_totp_verified' => true]);
        $this->totpCode = '';

        if ($this->isAllVerified()) {
            $this->redirect('/admin');
        }
    }

    public function verifyRecoveryCode(TotpService $totp): void
    {
        $key = 'web-recovery-verify:' . Auth::id();
        if (RateLimiter::tooManyAttempts($key, 5)) {
            $seconds = RateLimiter::availableIn($key);
            $this->addError('recoveryCode', "Terlalu banyak percobaan salah. Tunggu {$seconds} detik.");
            return;
        }

        $this->validate([
            'recoveryCode' => ['required', 'string', 'min:6'],
        ], [
            'recoveryCode.required' => 'Masukkan kode pemulihan.',
        ]);

        $user = Auth::user();
        $remaining = $totp->consumeRecoveryCode($user->recovery_codes_hash ?? [], $this->recoveryCode);
        if ($remaining === null) {
            RateLimiter::hit($key, 60);
            $this->addError('recoveryCode', 'Kode pemulihan tidak valid.');
            return;
        }

        RateLimiter::clear($key);
        $user->forceFill(['recovery_codes_hash' => $remaining])->save();

        session([
            'pg_pin_verified' => true,
            'pg_totp_verified' => true,
        ]);

        Notification::make()
            ->title('Masuk dengan kode pemulihan')
            ->body('Segera perbarui PIN Web atau Authenticator Anda di halaman Profil.')
            ->warning()
            ->send();

        $this->redirect('/admin/profile');
    }

    public function continueToDashboard(): void
    {
        $this->generatedRecoveryCodes = [];
        if ($this->isAllVerified()) {
            $this->redirect('/admin');
        }
    }

    public function logout(): void
    {
        Auth::logout();
        session()->invalidate();
        session()->regenerateToken();
        $this->redirect('/admin/login');
    }
}
