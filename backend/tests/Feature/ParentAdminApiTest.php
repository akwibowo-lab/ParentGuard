<?php

namespace Tests\Feature;

use App\Models\AppRelease;
use App\Models\Device;
use App\Models\ParentPushToken;
use App\Models\TimeExtensionRequest;
use App\Models\User;
use App\Services\TotpService;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Illuminate\Support\Facades\Auth;
use Illuminate\Support\Facades\Hash;
use Illuminate\Support\Facades\Http;
use Laravel\Sanctum\Sanctum;
use Tests\TestCase;

class ParentAdminApiTest extends TestCase
{
    use RefreshDatabase;

    public function test_parent_auth_login_with_pin_and_totp_enforces_2fa_before_device_access(): void
    {
        $totp = app(TotpService::class);
        $secret = $totp->generateSecret();
        $user = User::factory()->create([
            'email' => 'ortu@example.com',
            'password' => Hash::make('rahasia123'),
            'web_pin_hash' => Hash::make('1234567'),
            'totp_enabled' => true,
            'totp_secret' => $secret,
        ]);

        // 1. Login -> challenge token (2fa:pending)
        $loginRes = $this->postJson('/api/parent/auth/login', [
            'email' => 'ortu@example.com',
            'password' => 'rahasia123',
            'device_name' => 'Samsung S24 Ortu',
        ]);

        $loginRes->assertStatus(200)
            ->assertJson([
                'status' => '2fa_required',
                'next_step' => 'verify_pin',
                'requires_pin' => true,
                'requires_totp' => true,
            ]);

        $challengeToken = $loginRes->json('challenge_token');
        $this->assertNotEmpty($challengeToken);

        // Token 2fa:pending tidak boleh mengakses daftar perangkat
        $this->withToken($challengeToken)
            ->getJson('/api/parent/devices')
            ->assertStatus(403);

        // 2. Verify PIN -> challenge token kedua (verify_totp)
        $pinRes = $this->withToken($challengeToken)
            ->postJson('/api/parent/auth/verify-pin', [
                'pin' => '1234567',
                'device_name' => 'Samsung S24 Ortu',
            ]);

        $pinRes->assertStatus(200)
            ->assertJson([
                'status' => '2fa_required',
                'next_step' => 'verify_totp',
            ]);

        $totpChallengeToken = $pinRes->json('challenge_token');
        Auth::forgetGuards();

        // 3. Verify TOTP -> full access token
        $validCode = $totp->hotp($secret, (int) floor(time() / 30));
        $totpRes = $this->withToken($totpChallengeToken)
            ->postJson('/api/parent/auth/verify-totp', [
                'code' => $validCode,
                'device_name' => 'Samsung S24 Ortu',
            ]);

        $totpRes->assertStatus(200)
            ->assertJson([
                'status' => 'authenticated',
                'user' => [
                    'email' => 'ortu@example.com',
                    'has_web_pin' => true,
                    'totp_enabled' => true,
                ],
            ]);

        $fullToken = $totpRes->json('token');
        Auth::forgetGuards();

        $this->withToken($fullToken)
            ->getJson('/api/parent/auth/me')
            ->assertStatus(200)
            ->assertJsonPath('user.email', 'ortu@example.com');

        // 4. Register push token & logout mencabut keduanya
        $this->withToken($fullToken)
            ->postJson('/api/parent/push-tokens', [
                'fcm_token' => 'parent-fcm-token-xyz',
                'device_name' => 'Samsung S24 Ortu',
                'app_version' => '1.0.0',
            ])
            ->assertStatus(201);

        $this->assertDatabaseHas('parent_push_tokens', [
            'user_id' => $user->id,
            'token_hash' => hash('sha256', 'parent-fcm-token-xyz'),
        ]);

        $this->withToken($fullToken)
            ->postJson('/api/parent/auth/logout', [
                'fcm_token' => 'parent-fcm-token-xyz',
            ])
            ->assertStatus(200);

        $this->assertDatabaseMissing('parent_push_tokens', [
            'token_hash' => hash('sha256', 'parent-fcm-token-xyz'),
        ]);
    }

    public function test_parent_push_notification_for_critical_alert_and_time_extension_request(): void
    {
        Http::fake([
            'https://fcm.googleapis.com/*' => Http::response(['name' => 'projects/test/messages/m1'], 200),
        ]);

        config([
            'services.external_alerts.email_enabled' => false,
        ]);

        $parent = User::factory()->create();
        ParentPushToken::create([
            'user_id' => $parent->id,
            'token_hash' => hash('sha256', 'parent-phone-fcm-01'),
            'fcm_token' => 'parent-phone-fcm-01',
            'device_name' => 'Pixel Ortu',
        ]);

        $rawChildToken = 'child-device-secret-token';
        $device = Device::factory()->create([
            'user_id' => $parent->id,
            'name' => 'HP Anak',
            'token_hash' => hash('sha256', $rawChildToken),
            'fcm_token' => 'child-phone-fcm-01',
        ]);

        $device->timeLimits()->create([
            'package_name' => 'com.google.android.youtube',
            'daily_limit_minutes' => 60,
            'is_active' => true,
        ]);

        // 1. HP anak kirim alert pin_lockout -> push ke HP orang tua
        $this->withToken($rawChildToken)
            ->postJson('/api/device/alert', [
                'type' => 'pin_lockout',
                'message' => 'PIN salah 5x.',
            ])
            ->assertStatus(201);

        Http::assertSent(function ($request) {
            $msg = $request->data()['message'] ?? [];
            return ($msg['token'] ?? '') === 'parent-phone-fcm-01'
                && ($msg['data']['type'] ?? '') === 'device_alert'
                && ($msg['data']['alert_type'] ?? '') === 'pin_lockout';
        });

        // 2. HP anak minta tambah waktu +15 mnt -> data-only push ke HP orang tua
        $extRes = $this->withToken($rawChildToken)
            ->postJson('/api/device/time-extension-requests', [
                'package_name' => 'com.google.android.youtube',
                'app_name' => 'YouTube',
                'requested_minutes' => 15,
            ])
            ->assertStatus(201);

        $reqId = $extRes->json('id');

        Http::assertSent(function ($request) use ($reqId) {
            $msg = $request->data()['message'] ?? [];
            return ($msg['token'] ?? '') === 'parent-phone-fcm-01'
                && ($msg['data']['type'] ?? '') === 'time_extension_request'
                && ($msg['data']['request_id'] ?? '') === (string) $reqId
                && ! array_key_exists('notification', $msg);
        });

        // 3. Orang tua menyetujui permintaan tambah waktu via API
        Sanctum::actingAs($parent);

        $this->postJson("/api/parent/devices/{$device->id}/time-extension-requests/{$reqId}/approve")
            ->assertStatus(200)
            ->assertJson([
                'status' => 'approved',
                'new_daily_limit_minutes' => 75,
                'sent' => true,
            ]);

        $this->assertDatabaseHas('time_extension_requests', [
            'id' => $reqId,
            'status' => 'approved',
        ]);
    }

    public function test_parent_device_controls_apps_schedules_filters_pairing_and_ota(): void
    {
        Http::fake([
            'https://fcm.googleapis.com/*' => Http::response(['name' => 'projects/test/messages/m2'], 200),
        ]);

        $parent = User::factory()->create();
        $device = Device::factory()->create([
            'user_id' => $parent->id,
            'name' => 'HP Adik',
            'fcm_token' => 'child-fcm-token',
            'installed_apps' => [
                ['package' => 'com.google.android.youtube', 'name' => 'YouTube', 'is_system' => false],
                ['package' => 'com.android.settings', 'name' => 'Settings', 'is_system' => true],
            ],
            'app_version_code' => 8,
            'app_version_name' => '1.0.8',
        ]);

        AppRelease::create([
            'version_code' => 9,
            'version_name' => '1.0.9',
            'sha256' => str_repeat('a', 64),
            'size' => 1024,
            'file_path' => 'app-releases/test.apk',
            'channel' => 'stable',
            'mandatory' => false,
        ]);

        $device->locations()->create([
            'latitude' => -6.20,
            'longitude' => 106.81,
            'recorded_at' => now()->subHours(2),
        ]);
        $device->locations()->create([
            'latitude' => -6.21,
            'longitude' => 106.82,
            'recorded_at' => now()->subMinutes(10),
        ]);
        $device->locations()->create([
            'latitude' => -6.30,
            'longitude' => 106.90,
            'recorded_at' => now()->subDays(3),
        ]);

        Sanctum::actingAs($parent);

        // Detail perangkat
        $this->getJson("/api/parent/devices/{$device->id}")
            ->assertStatus(200)
            ->assertJsonPath('device.name', 'HP Adik')
            ->assertJsonStructure(['device', 'counts', 'latest_location', 'recent_commands', 'pending_extensions']);

        // Ring beacon & unlock_device lewat FcmService
        $this->postJson("/api/parent/devices/{$device->id}/command", ['cmd' => 'ring_beacon'])
            ->assertStatus(200)
            ->assertJson(['sent' => true, 'delivery_channel' => 'fcm']);

        $this->postJson("/api/parent/devices/{$device->id}/command", ['cmd' => 'unlock_device'])
            ->assertStatus(200)
            ->assertJson(['sent' => true]);

        // Lokasi 24 jam urut kronologis (hanya 2 titik dalam 24 jam)
        $locRes = $this->getJson("/api/parent/devices/{$device->id}/locations?hours=24");
        $locRes->assertStatus(200)->assertJsonCount(2);
        $this->assertEquals(-6.2, $locRes->json('0.latitude'));
        $this->assertEquals(-6.21, $locRes->json('1.latitude'));

        // Pairing QR code 10 menit
        $this->postJson("/api/parent/devices/{$device->id}/pairing-code")
            ->assertStatus(201)
            ->assertJsonStructure(['device_id', 'formatted_code', 'qr_payload', 'expires_at']);

        // Kontrol aplikasi eksklusif + uninstall guard
        $this->putJson("/api/parent/devices/{$device->id}/apps/com.google.android.youtube/policy", [
            'status' => 'limit',
            'daily_limit_minutes' => 45,
        ])->assertStatus(200)->assertJsonPath('policy.status', 'limit');

        $this->getJson("/api/parent/devices/{$device->id}/apps")
            ->assertStatus(200)
            ->assertJsonFragment([
                'package' => 'com.google.android.youtube',
                'status' => 'limit',
                'daily_limit_minutes' => 45,
            ]);

        $this->postJson("/api/parent/devices/{$device->id}/apps/com.android.settings/uninstall")
            ->assertStatus(422);

        $this->postJson("/api/parent/devices/{$device->id}/apps/com.google.android.youtube/uninstall")
            ->assertStatus(200)
            ->assertJson(['status' => 'uninstall_requested', 'sent' => true]);

        // School Time
        $this->putJson("/api/parent/devices/{$device->id}/school-time", [
            'enabled' => true,
            'mode' => 'whitelist',
            'schedules' => [
                ['name' => 'Senin-Kamis', 'start_time' => '07:00', 'end_time' => '13:00', 'days_of_week' => [1, 2, 3, 4]],
            ],
            'whitelist_packages' => ['com.google.android.youtube'],
        ])->assertStatus(200)->assertJsonPath('school_time.enabled', true);

        // Web Filter
        $this->putJson("/api/parent/devices/{$device->id}/web-filter", [
            'mode' => 'block',
            'domains' => ['https://tiktok.com/trending', 'example.com'],
            'disable_incognito' => true,
        ])->assertStatus(200)
            ->assertJsonPath('web_filter.mode', 'block')
            ->assertJsonPath('web_filter.domains.0', 'tiktok.com');

        // FRP
        $this->putJson("/api/parent/devices/{$device->id}/frp", [
            'enabled' => true,
            'accounts' => ['Ortu@Gmail.com'],
        ])->assertStatus(200)
            ->assertJsonPath('frp.enabled', true)
            ->assertJsonPath('frp.accounts.0', 'ortu@gmail.com');

        // OTA status
        $this->getJson('/api/parent/ota/status')
            ->assertStatus(200)
            ->assertJsonPath('latest_release.version_code', 9);
    }
}
