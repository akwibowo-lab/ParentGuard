<?php

namespace Tests\Feature;

use App\Models\User;
use App\Services\TotpService;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Illuminate\Support\Facades\Hash;
use Illuminate\Support\Facades\Route;
use Tests\TestCase;

class TwoFactorAndLocaleTest extends TestCase
{
    use RefreshDatabase;

    public function test_authenticated_user_without_pin_verification_is_redirected_to_verify_2fa(): void
    {
        $user = User::factory()->create([
            'web_pin_hash' => Hash::make('7654321'),
        ]);

        $this->actingAs($user)
            ->get('/admin')
            ->assertRedirect('/admin/verify-2fa');

        $this->actingAs($user)
            ->withSession(['pg_pin_verified' => true])
            ->get('/admin')
            ->assertOk();
    }

    public function test_totp_enabled_requires_third_layer_verification(): void
    {
        $totp = app(TotpService::class);
        $secret = $totp->generateSecret();

        $user = User::factory()->create([
            'web_pin_hash' => Hash::make('7654321'),
            'totp_secret' => $secret,
            'totp_enabled' => true,
        ]);

        // PIN terverifikasi tapi TOTP belum -> tetap redirect ke /admin/verify-2fa
        $this->actingAs($user)
            ->withSession(['pg_pin_verified' => true])
            ->get('/admin')
            ->assertRedirect('/admin/verify-2fa');

        // Kedua layer terverifikasi -> lolos
        $this->actingAs($user)
            ->withSession(['pg_pin_verified' => true, 'pg_totp_verified' => true])
            ->get('/admin')
            ->assertOk();
    }

    public function test_totp_service_verifies_valid_rfc6238_code_and_consumes_recovery_code(): void
    {
        $totp = app(TotpService::class);
        $secret = $totp->generateSecret();
        $now = 1_700_000_000;
        $counter = (int) floor($now / 30);
        $validCode = $totp->hotp($secret, $counter);

        $this->assertTrue($totp->verifyCode($secret, $validCode, $now));
        $this->assertFalse($totp->verifyCode($secret, '000000', $now));

        $recovery = $totp->generateRecoveryCodes(4);
        $firstPlain = $recovery['plain'][0];
        $after = $totp->consumeRecoveryCode($recovery['hashed'], $firstPlain);

        $this->assertNotNull($after);
        $this->assertCount(3, $after);
        // Kode sekali pakai tidak bisa dipakai ulang
        $this->assertNull($totp->consumeRecoveryCode($after, $firstPlain));
    }

    public function test_profile_respects_user_locale_english_and_email_verification_route_exists(): void
    {
        $this->assertTrue(Route::has('filament.admin.auth.email-verification.verify'));

        $user = User::factory()->create([
            'locale' => 'en',
            'web_pin_hash' => Hash::make('1234567'),
        ]);

        $this->actingAs($user)
            ->withSession(['pg_pin_verified' => true])
            ->get('/admin/profile')
            ->assertOk()
            ->assertSee('Profile & Security')
            ->assertSee('Sign-in Security');
    }
}
