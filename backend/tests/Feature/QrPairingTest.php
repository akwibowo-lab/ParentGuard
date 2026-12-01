<?php

namespace Tests\Feature;

use App\Models\Device;
use App\Models\DevicePairingCode;
use App\Models\User;
use App\Services\PairingCodeService;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Illuminate\Support\Facades\RateLimiter;
use Tests\TestCase;

class QrPairingTest extends TestCase
{
    use RefreshDatabase;

    private function createDevice(): Device
    {
        $user = User::factory()->create();

        return Device::create([
            'user_id' => $user->id,
            'name' => 'HP Anak Uji',
            'token_hash' => hash('sha256', 'initial-unpaired-token'),
            'locked_packages' => [],
        ]);
    }

    public function test_generate_code_stores_sha256_hash_and_renders_svg(): void
    {
        $device = $this->createDevice();
        $service = app(PairingCodeService::class);

        $first = $service->generate($device, 'https://parentguard.example.com');

        $this->assertStringContainsString('<svg', $first['qr_svg']);
        $this->assertGreaterThanOrEqual(10, strlen($first['plain_code']));

        $payload = json_decode($first['payload'], true);
        $this->assertSame(1, $payload['v']);
        $this->assertSame('https://parentguard.example.com', $payload['s']);
        $this->assertSame($first['plain_code'], $payload['c']);

        // Plain code tidak boleh tersimpan di DB, hanya hash SHA-256
        $this->assertDatabaseHas('device_pairing_codes', [
            'device_id' => $device->id,
            'code_hash' => hash('sha256', $first['plain_code']),
        ]);
        $this->assertDatabaseMissing('device_pairing_codes', [
            'code_hash' => $first['plain_code'],
        ]);

        // Membuat kode baru membatalkan kode lama
        $second = $service->generate($device, 'https://parentguard.example.com');
        $this->assertNotNull($first['record']->fresh()->revoked_at);
        $this->assertNull($second['record']->fresh()->revoked_at);
    }

    public function test_exchange_pairing_code_succeeds_and_returns_working_device_token(): void
    {
        $device = $this->createDevice();
        $device->update(['unpaired_at' => now()->subHour()]);

        $generated = app(PairingCodeService::class)->generate($device, 'https://parentguard.example.com');

        $response = $this->postJson('/api/device/pair', [
            'code' => $generated['formatted_code'],
            'fcm_token' => 'fcm-test-token-123',
            'device_model' => 'Galaxy S21+',
            'os_version' => '14',
        ]);

        $response->assertOk()
            ->assertJson([
                'status' => 'paired',
                'device_id' => $device->id,
                'device_name' => $device->name,
            ]);

        $deviceToken = $response->json('device_token');
        $this->assertIsString($deviceToken);
        $this->assertGreaterThanOrEqual(32, strlen($deviceToken));

        $device->refresh();
        $this->assertSame(hash('sha256', $deviceToken), $device->token_hash);
        $this->assertNull($device->unpaired_at);
        $this->assertNotNull($device->last_seen_at);
        $this->assertSame('fcm-test-token-123', $device->fcm_token);
        $this->assertNotNull($generated['record']->fresh()->used_at);

        // Token baru bisa langsung dipakai memanggil /api/device/ping
        $this->withToken($deviceToken)
            ->getJson('/api/device/ping')
            ->assertOk()
            ->assertJson(['status' => 'ok', 'device_id' => $device->id]);
    }

    public function test_pairing_code_cannot_be_used_twice(): void
    {
        $device = $this->createDevice();
        $generated = app(PairingCodeService::class)->generate($device);

        $this->postJson('/api/device/pair', ['code' => $generated['plain_code']])
            ->assertOk();

        $this->postJson('/api/device/pair', ['code' => $generated['plain_code']])
            ->assertStatus(422);
    }

    public function test_expired_pairing_code_is_rejected(): void
    {
        $device = $this->createDevice();
        $generated = app(PairingCodeService::class)->generate($device);

        $generated['record']->update(['expires_at' => now()->subMinute()]);

        $this->postJson('/api/device/pair', ['code' => $generated['plain_code']])
            ->assertStatus(422);
    }

    public function test_invalid_pairing_code_is_rate_limited(): void
    {
        RateLimiter::clear('pair');

        $lastStatus = 0;
        for ($i = 0; $i < 12; $i++) {
            $res = $this->postJson('/api/device/pair', [
                'code' => 'WRONG-CODE-9999',
            ]);
            $lastStatus = $res->getStatusCode();
            if ($lastStatus === 429) {
                break;
            }
        }

        $this->assertSame(429, $lastStatus);
    }
}
