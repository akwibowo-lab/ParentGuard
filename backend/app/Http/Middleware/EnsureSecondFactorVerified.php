<?php

namespace App\Http\Middleware;

use Closure;
use Illuminate\Http\Request;
use Illuminate\Support\Facades\Auth;
use Symfony\Component\HttpFoundation\Response;

/**
 * Wajibkan verifikasi PIN Web (7 digit, semua akun) dan TOTP Google Authenticator (jika diaktifkan).
 */
class EnsureSecondFactorVerified
{
    public function handle(Request $request, Closure $next): Response
    {
        $user = Auth::user();
        if (! $user) {
            return $next($request);
        }

        // Jangan blokir halaman verifikasi 2FA, logout, atau endpoint verifikasi email
        if (
            $request->is('admin/verify-2fa')
            || $request->is('admin/logout')
            || $request->is('admin/email-verification/*')
            || $request->is('livewire/*')
        ) {
            return $next($request);
        }

        $pinMissingOrUnverified = empty($user->web_pin_hash)
            || $request->session()->get('pg_pin_verified') !== true;

        $totpUnverified = (bool) $user->totp_enabled
            && $request->session()->get('pg_totp_verified') !== true;

        if ($pinMissingOrUnverified || $totpUnverified) {
            return redirect()->to('/admin/verify-2fa');
        }

        return $next($request);
    }
}
