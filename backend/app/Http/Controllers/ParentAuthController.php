<?php

namespace App\Http\Controllers;

use App\Models\ParentPushToken;
use App\Models\User;
use App\Services\TotpService;
use Illuminate\Http\Request;
use Illuminate\Support\Facades\Hash;
use Illuminate\Support\Facades\RateLimiter;

/** Autentikasi Sanctum (termasuk PIN Web 7-digit & TOTP) serta registrasi FCM token HP orang tua. */
class ParentAuthController extends Controller
{
    public function login(Request $r)
    {
        $data = $r->validate([
            'email' => 'required|email',
            'password' => 'required|string',
            'device_name' => 'nullable|string|max:120',
        ]);

        $email = strtolower(trim($data['email']));
        $rateKey = 'parent-api-login:' . $r->ip() . ':' . $email;

        if (RateLimiter::tooManyAttempts($rateKey, 10)) {
            $seconds = RateLimiter::availableIn($rateKey);
            return response()->json([
                'message' => "Terlalu banyak percobaan masuk. Coba lagi dalam {$seconds} detik.",
            ], 429);
        }

        $user = User::where('email', $email)->first();
        if (! $user || ! Hash::check($data['password'], (string) $user->password)) {
            RateLimiter::hit($rateKey, 60);
            return response()->json([
                'message' => 'Email atau kata sandi tidak sesuai.',
            ], 401);
        }

        RateLimiter::clear($rateKey);

        $tokenName = trim((string) ($data['device_name'] ?? 'ParentGuard Admin')) ?: 'ParentGuard Admin';
        $hasPin = ! empty($user->web_pin_hash);
        $hasTotp = (bool) $user->totp_enabled;

        if ($hasPin || $hasTotp) {
            $nextStep = $hasPin ? 'verify_pin' : 'verify_totp';
            $challengeToken = $user->createToken(
                $tokenName . ' (2fa)',
                ['2fa:pending'],
                now()->addMinutes(10),
            )->plainTextToken;

            return response()->json([
                'status' => '2fa_required',
                'next_step' => $nextStep,
                'requires_pin' => $hasPin,
                'requires_totp' => $hasTotp,
                'challenge_token' => $challengeToken,
            ], 200);
        }

        $token = $user->createToken($tokenName, ['parent:full'])->plainTextToken;

        return response()->json([
            'status' => 'authenticated',
            'token' => $token,
            'user' => $this->formatUser($user),
        ], 200);
    }

    public function verifyPin(Request $r)
    {
        $user = $r->user();
        $key = 'parent-api-pin:' . $user->id;

        if (RateLimiter::tooManyAttempts($key, 5)) {
            $seconds = RateLimiter::availableIn($key);
            return response()->json([
                'message' => "Terlalu banyak percobaan salah. Tunggu {$seconds} detik.",
            ], 429);
        }

        $data = $r->validate([
            'pin' => ['required', 'regex:/^\d{7}$/'],
            'device_name' => 'nullable|string|max:120',
        ]);

        if (! $user->web_pin_hash || ! Hash::check($data['pin'], (string) $user->web_pin_hash)) {
            RateLimiter::hit($key, 60);
            return response()->json([
                'message' => 'PIN Web tidak sesuai.',
            ], 422);
        }

        RateLimiter::clear($key);

        $tokenName = trim((string) ($data['device_name'] ?? 'ParentGuard Admin')) ?: 'ParentGuard Admin';
        $user->currentAccessToken()?->delete();

        if ($user->totp_enabled) {
            $challengeToken = $user->createToken(
                $tokenName . ' (2fa-totp)',
                ['2fa:pin_verified'],
                now()->addMinutes(10),
            )->plainTextToken;

            return response()->json([
                'status' => '2fa_required',
                'next_step' => 'verify_totp',
                'challenge_token' => $challengeToken,
            ], 200);
        }

        $token = $user->createToken($tokenName, ['parent:full'])->plainTextToken;

        return response()->json([
            'status' => 'authenticated',
            'token' => $token,
            'user' => $this->formatUser($user),
        ], 200);
    }

    public function verifyTotp(Request $r, TotpService $totp)
    {
        $user = $r->user();
        $key = 'parent-api-totp:' . $user->id;

        if (RateLimiter::tooManyAttempts($key, 5)) {
            $seconds = RateLimiter::availableIn($key);
            return response()->json([
                'message' => "Terlalu banyak percobaan salah. Tunggu {$seconds} detik.",
            ], 429);
        }

        $data = $r->validate([
            'code' => 'nullable|string|min:6|max:32',
            'recovery_code' => 'nullable|string|min:6|max:32',
            'device_name' => 'nullable|string|max:120',
        ]);

        if (! empty($data['recovery_code'])) {
            $remaining = $totp->consumeRecoveryCode($user->recovery_codes_hash ?? [], (string) $data['recovery_code']);
            if ($remaining === null) {
                RateLimiter::hit($key, 60);
                return response()->json(['message' => 'Kode pemulihan tidak valid.'], 422);
            }
            $user->forceFill(['recovery_codes_hash' => $remaining])->save();
        } else {
            $code = (string) ($data['code'] ?? '');
            if (! $user->totp_secret || ! $totp->verifyCode((string) $user->totp_secret, $code)) {
                RateLimiter::hit($key, 60);
                return response()->json(['message' => 'Kode Authenticator tidak valid atau sudah kadaluarsa.'], 422);
            }
        }

        RateLimiter::clear($key);

        $tokenName = trim((string) ($data['device_name'] ?? 'ParentGuard Admin')) ?: 'ParentGuard Admin';
        $user->currentAccessToken()?->delete();
        $token = $user->createToken($tokenName, ['parent:full'])->plainTextToken;

        return response()->json([
            'status' => 'authenticated',
            'token' => $token,
            'user' => $this->formatUser($user),
        ], 200);
    }

    public function me(Request $r)
    {
        return response()->json([
            'user' => $this->formatUser($r->user()),
        ]);
    }

    public function logout(Request $r)
    {
        $fcmToken = trim((string) $r->input('fcm_token', ''));
        if ($fcmToken !== '') {
            ParentPushToken::where('user_id', $r->user()->id)
                ->where('token_hash', hash('sha256', $fcmToken))
                ->delete();
        }

        $r->user()->currentAccessToken()?->delete();

        return response()->json(['status' => 'logged_out']);
    }

    public function registerPushToken(Request $r)
    {
        $data = $r->validate([
            'fcm_token' => 'required|string|max:4096',
            'device_name' => 'nullable|string|max:120',
            'app_version' => 'nullable|string|max:64',
        ]);

        $token = trim($data['fcm_token']);
        $hash = hash('sha256', $token);

        $record = ParentPushToken::updateOrCreate(
            ['token_hash' => $hash],
            [
                'user_id' => $r->user()->id,
                'fcm_token' => $token,
                'device_name' => $data['device_name'] ?? null,
                'app_version' => $data['app_version'] ?? null,
                'last_used_at' => now(),
            ],
        );

        return response()->json([
            'id' => $record->id,
            'status' => 'registered',
        ], 201);
    }

    public function unregisterPushToken(Request $r)
    {
        $data = $r->validate([
            'fcm_token' => 'required|string|max:4096',
        ]);

        ParentPushToken::where('user_id', $r->user()->id)
            ->where('token_hash', hash('sha256', trim($data['fcm_token'])))
            ->delete();

        return response()->json(['status' => 'unregistered']);
    }

    private function formatUser(User $user): array
    {
        return [
            'id' => $user->id,
            'name' => $user->name,
            'email' => $user->email,
            'timezone' => $user->timezone ?: config('app.timezone', 'Asia/Jakarta'),
            'locale' => $user->locale ?: 'id',
            'has_web_pin' => ! empty($user->web_pin_hash),
            'totp_enabled' => (bool) $user->totp_enabled,
        ];
    }
}
