<?php

namespace Tests\Feature;

use App\Models\Device;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Tests\TestCase;

class DeviceApiTest extends TestCase
{
    use RefreshDatabase;

    public function test_device_can_register_fcm_token_with_valid_bearer_token(): void
    {
        $plainToken = 'test-child-token-12345';
        $device = Device::factory()->withToken($plainToken)->create([
            'fcm_token' => null,
            'last_seen_at' => null,
        ]);

        $response = $this->withHeader('Authorization', "Bearer {$plainToken}")
            ->postJson('/api/device/fcm', [
                'fcm_token' => 'new_fcm_token_abc_xyz',
            ]);

        $response->assertNoContent();

        $device->refresh();
        $this->assertEquals('new_fcm_token_abc_xyz', $device->fcm_token);
        $this->assertNotNull($device->last_seen_at);
    }

    public function test_device_cannot_register_fcm_without_bearer_token(): void
    {
        $response = $this->postJson('/api/device/fcm', [
            'fcm_token' => 'fcm_token_sample',
        ]);

        $response->assertStatus(401);
    }

    public function test_device_cannot_register_fcm_with_invalid_bearer_token(): void
    {
        Device::factory()->withToken('correct-token')->create();

        $response = $this->withHeader('Authorization', 'Bearer wrong-token')
            ->postJson('/api/device/fcm', [
                'fcm_token' => 'fcm_token_sample',
            ]);

        $response->assertStatus(401);
    }

    public function test_device_can_submit_usage_report(): void
    {
        $plainToken = 'report-device-token-secret';
        $device = Device::factory()->withToken($plainToken)->create([
            'locked_packages' => [],
        ]);

        $fromMillis = 1700000000000;
        $toMillis = 1700086400000;

        $reportPayload = [
            'from' => $fromMillis,
            'to' => $toMillis,
            'apps' => [
                ['package' => 'com.google.android.youtube', 'seconds' => 3600],
                ['package' => 'com.whatsapp', 'seconds' => 1200],
            ],
            'locked' => ['com.game.sample'],
        ];

        $response = $this->withHeader('Authorization', "Bearer {$plainToken}")
            ->postJson('/api/device/report', $reportPayload);

        $response->assertNoContent();

        $this->assertDatabaseHas('usage_reports', [
            'device_id' => $device->id,
        ]);

        $device->refresh();
        $this->assertEquals(['com.game.sample'], $device->locked_packages);
        $this->assertNotNull($device->last_seen_at);

        $report = $device->reports()->first();
        $this->assertNotNull($report);
        $this->assertCount(2, $report->apps);
        $this->assertEquals('com.google.android.youtube', $report->apps[0]['package']);
    }

    public function test_device_report_validates_required_fields(): void
    {
        $plainToken = 'valid-token';
        Device::factory()->withToken($plainToken)->create();

        $response = $this->withHeader('Authorization', "Bearer {$plainToken}")
            ->postJson('/api/device/report', [
                // missing from, to, apps
            ]);

        $response->assertStatus(422)
            ->assertJsonValidationErrors(['from', 'to', 'apps']);
    }

    public function test_device_can_submit_alert_with_valid_bearer_token(): void
    {
        $plainToken = 'alert-device-token-secret';
        $device = Device::factory()->withToken($plainToken)->create();

        $alertPayload = [
            'type' => 'pin_lockout',
            'message' => 'Percobaan PIN salah berulang (5 kali). Terkunci selama 30 detik.',
            'details' => [
                'consecutive_fails' => 5,
                'lockout_seconds' => 30,
            ],
        ];

        $response = $this->withHeader('Authorization', "Bearer {$plainToken}")
            ->postJson('/api/device/alert', $alertPayload);

        $response->assertStatus(201)
            ->assertJson([
                'status' => 'alert_logged',
            ]);

        $this->assertDatabaseHas('device_alerts', [
            'device_id' => $device->id,
            'type' => 'pin_lockout',
            'message' => 'Percobaan PIN salah berulang (5 kali). Terkunci selama 30 detik.',
        ]);

        $device->refresh();
        $this->assertNotNull($device->last_seen_at);

        $alert = $device->alerts()->first();
        $this->assertNotNull($alert);
        $this->assertEquals(5, $alert->details['consecutive_fails']);
        $this->assertEquals(30, $alert->details['lockout_seconds']);

        // Verifikasi real-time Web Notification masuk ke akun orang tua
        $notifications = $device->user->notifications;
        $this->assertCount(1, $notifications);
        $this->assertStringContainsString('PIN Lockout', $notifications->first()->data['title']);
        $this->assertStringContainsString($device->name, $notifications->first()->data['body']);
    }

    public function test_device_can_pair_successfully(): void
    {
        $plainToken = 'pairing-token-abc-123';
        $device = Device::factory()->withToken($plainToken)->create(['last_seen_at' => null]);

        $response = $this->withHeader('Authorization', "Bearer {$plainToken}")
            ->postJson('/api/device/pair', [
                'fcm_token' => 'fcm-token-child-phone',
                'device_model' => 'Pixel 7',
                'os_version' => 'Android 14',
            ]);

        $response->assertStatus(200)
            ->assertJson([
                'status' => 'paired',
                'device_id' => $device->id,
                'device_name' => $device->name,
            ]);

        $device->refresh();
        $this->assertNotNull($device->last_seen_at);
        $this->assertEquals('fcm-token-child-phone', $device->fcm_token);

        // Verifikasi orang tua mendapat notifikasi web bahwa HP anak berhasil terhubung
        $notifications = $device->user->notifications;
        $this->assertCount(1, $notifications);
        $this->assertStringContainsString('HP Anak Berhasil Terhubung', $notifications->first()->data['title']);
    }

    public function test_device_cannot_submit_alert_without_bearer_token(): void
    {
        $response = $this->postJson('/api/device/alert', [
            'type' => 'pin_lockout',
            'message' => 'Unauthorized alert',
        ]);

        $response->assertStatus(401);
    }

    public function test_device_cannot_submit_alert_with_invalid_bearer_token(): void
    {
        Device::factory()->withToken('correct-token')->create();

        $response = $this->withHeader('Authorization', 'Bearer wrong-token')
            ->postJson('/api/device/alert', [
                'type' => 'pin_lockout',
                'message' => 'Unauthorized alert',
            ]);

        $response->assertStatus(401);
    }

    public function test_device_alert_validates_required_fields(): void
    {
        $plainToken = 'valid-token';
        Device::factory()->withToken($plainToken)->create();

        $response = $this->withHeader('Authorization', "Bearer {$plainToken}")
            ->postJson('/api/device/alert', []);

        $response->assertStatus(422)
            ->assertJsonValidationErrors(['type', 'message']);
    }

    public function test_device_can_get_active_time_limits_with_valid_token(): void
    {
        $plainToken = 'valid-token-limit';
        $device = Device::factory()->withToken($plainToken)->create();

        $device->timeLimits()->create([
            'package_name' => 'com.instagram.android',
            'daily_limit_minutes' => 60,
            'is_active' => true,
        ]);
        $device->timeLimits()->create([
            'package_name' => 'com.google.android.youtube',
            'daily_limit_minutes' => 120,
            'is_active' => false,
        ]);

        $response = $this->withHeader('Authorization', "Bearer {$plainToken}")
            ->getJson('/api/device/time-limits');

        $response->assertStatus(200)
            ->assertJsonCount(1, 'rules')
            ->assertJsonFragment([
                'package_name' => 'com.instagram.android',
                'daily_limit_minutes' => 60,
            ]);
    }

    public function test_device_cannot_get_time_limits_without_bearer_token(): void
    {
        $response = $this->getJson('/api/device/time-limits');
        $response->assertStatus(401);
    }

    public function test_device_can_record_location_with_valid_token(): void
    {
        $plainToken = 'valid-token-loc';
        $device = Device::factory()->withToken($plainToken)->create();

        $response = $this->withHeader('Authorization', "Bearer {$plainToken}")
            ->postJson('/api/device/location', [
                'latitude' => -6.2088,
                'longitude' => 106.8456,
                'accuracy' => 15.5,
                'provider' => 'gps',
                'recorded_at' => now()->getTimestampMs(),
            ]);

        $response->assertStatus(201)
            ->assertJson([
                'status' => 'location_recorded',
            ]);

        $this->assertDatabaseHas('device_locations', [
            'device_id' => $device->id,
            'latitude' => -6.2088,
            'longitude' => 106.8456,
            'provider' => 'gps',
        ]);
    }

    public function test_device_location_validates_coordinates(): void
    {
        $plainToken = 'valid-token-loc-invalid';
        Device::factory()->withToken($plainToken)->create();

        $response = $this->withHeader('Authorization', "Bearer {$plainToken}")
            ->postJson('/api/device/location', [
                'latitude' => 150.0, // invalid: max 90
                'longitude' => 200.0, // invalid: max 180
            ]);

        $response->assertStatus(422)
            ->assertJsonValidationErrors(['latitude', 'longitude']);
    }

    public function test_device_cannot_record_location_without_bearer_token(): void
    {
        $response = $this->postJson('/api/device/location', [
            'latitude' => -6.2088,
            'longitude' => 106.8456,
        ]);

        $response->assertStatus(401);
    }

    public function test_device_can_fetch_dns_configuration(): void
    {
        $plainToken = 'valid-token-dns-test';
        $device = Device::factory()->withToken($plainToken)->create([
            'dns_mode' => 'specified',
            'dns_host' => 'family.cloudflare-dns.com',
        ]);

        $response = $this->withHeader('Authorization', "Bearer {$plainToken}")
            ->getJson('/api/device/dns');

        $response->assertStatus(200)
            ->assertJson([
                'dns_mode' => 'specified',
                'dns_host' => 'family.cloudflare-dns.com',
            ]);

        $device->refresh();
        $this->assertNotNull($device->last_seen_at);
    }
}
