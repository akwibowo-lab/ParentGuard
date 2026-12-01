<?php

namespace Tests\Feature;

use App\Models\Device;
use App\Models\UsageReport;
use App\Models\User;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Illuminate\Support\Facades\Http;
use Laravel\Sanctum\Sanctum;
use Tests\TestCase;

class ParentCommandTest extends TestCase
{
    use RefreshDatabase;

    public function test_parent_can_register_device_and_receive_unhashed_token(): void
    {
        $parent = User::factory()->create();
        Sanctum::actingAs($parent);

        $response = $this->postJson('/api/parent/devices', [
            'name' => 'HP Kakak',
        ]);

        $response->assertStatus(201)
            ->assertJsonStructure([
                'id',
                'name',
                'device_token',
                'created_at',
            ]);

        $plainToken = $response->json('device_token');
        $this->assertNotEmpty($plainToken);

        // Pastikan hanya hash sha256 yang tersimpan di database
        $this->assertDatabaseHas('devices', [
            'user_id' => $parent->id,
            'name' => 'HP Kakak',
            'token_hash' => hash('sha256', $plainToken),
        ]);
    }

    public function test_parent_can_send_lock_device_command_with_fcm_mock(): void
    {
        Http::fake([
            'https://fcm.googleapis.com/*' => Http::response(['name' => 'projects/parentguard-fcm/messages/msg_123'], 200),
        ]);

        $parent = User::factory()->create();
        $device = Device::factory()->create([
            'user_id' => $parent->id,
            'fcm_token' => 'mock_fcm_device_token',
        ]);

        Sanctum::actingAs($parent);

        $response = $this->postJson("/api/parent/devices/{$device->id}/command", [
            'cmd' => 'lock_device',
        ]);

        $response->assertStatus(200)
            ->assertJson(['sent' => true]);

        Http::assertSent(function ($request) {
            return str_contains($request->url(), 'fcm.googleapis.com') &&
                $request['message']['data']['cmd'] === 'lock_device' &&
                $request['message']['android']['priority'] === 'HIGH';
        });
    }

    public function test_parent_can_send_lock_app_command_with_package(): void
    {
        Http::fake([
            'https://fcm.googleapis.com/*' => Http::response(['name' => 'msg_456'], 200),
        ]);

        $parent = User::factory()->create();
        $device = Device::factory()->create([
            'user_id' => $parent->id,
            'fcm_token' => 'mock_fcm_device_token',
        ]);

        Sanctum::actingAs($parent);

        $response = $this->postJson("/api/parent/devices/{$device->id}/command", [
            'cmd' => 'lock_app',
            'package' => 'com.google.android.youtube',
        ]);

        $response->assertStatus(200)
            ->assertJson(['sent' => true]);

        Http::assertSent(function ($request) {
            return $request['message']['data']['cmd'] === 'lock_app' &&
                $request['message']['data']['package'] === 'com.google.android.youtube';
        });
    }

    public function test_parent_command_validates_required_package_for_lock_app(): void
    {
        $parent = User::factory()->create();
        $device = Device::factory()->create(['user_id' => $parent->id]);

        Sanctum::actingAs($parent);

        $response = $this->postJson("/api/parent/devices/{$device->id}/command", [
            'cmd' => 'lock_app',
            // package missing
        ]);

        $response->assertStatus(422)
            ->assertJsonValidationErrors(['package']);

        $responseHide = $this->postJson("/api/parent/devices/{$device->id}/command", [
            'cmd' => 'hide_app',
        ]);
        $responseHide->assertStatus(422)
            ->assertJsonValidationErrors(['package']);
    }

    public function test_parent_can_send_hide_app_and_uninstall_commands(): void
    {
        Http::fake([
            'https://fcm.googleapis.com/*' => Http::response(['name' => 'projects/parentguard-fcm/messages/msg_999'], 200),
        ]);

        $parent = User::factory()->create();
        $device = Device::factory()->create([
            'user_id' => $parent->id,
            'fcm_token' => 'fcm_token_test',
        ]);

        Sanctum::actingAs($parent);

        $resHide = $this->postJson("/api/parent/devices/{$device->id}/command", [
            'cmd' => 'hide_app',
            'package' => 'com.game.toxic',
        ]);
        $resHide->assertStatus(200)->assertJson(['sent' => true]);

        $resUninstall = $this->postJson("/api/parent/devices/{$device->id}/command", [
            'cmd' => 'uninstall_app',
            'package' => 'com.game.toxic',
        ]);
        $resUninstall->assertStatus(200)->assertJson(['sent' => true]);
    }

    public function test_parent_command_rejects_invalid_cmd(): void
    {
        $parent = User::factory()->create();
        $device = Device::factory()->create(['user_id' => $parent->id]);

        Sanctum::actingAs($parent);

        $response = $this->postJson("/api/parent/devices/{$device->id}/command", [
            'cmd' => 'malicious_wipe_sdcard',
        ]);

        $response->assertStatus(422)
            ->assertJsonValidationErrors(['cmd']);
    }

    public function test_parent_cannot_command_device_belonging_to_another_parent(): void
    {
        $parentA = User::factory()->create();
        $parentB = User::factory()->create();
        $deviceB = Device::factory()->create(['user_id' => $parentB->id]);

        Sanctum::actingAs($parentA);

        $response = $this->postJson("/api/parent/devices/{$deviceB->id}/command", [
            'cmd' => 'lock_device',
        ]);

        $response->assertStatus(403);
    }

    public function test_parent_cannot_view_reports_of_another_parents_device(): void
    {
        $parentA = User::factory()->create();
        $parentB = User::factory()->create();
        $deviceB = Device::factory()->create(['user_id' => $parentB->id]);
        UsageReport::factory()->create(['device_id' => $deviceB->id]);

        Sanctum::actingAs($parentA);

        $response = $this->getJson("/api/parent/devices/{$deviceB->id}/reports");

        $response->assertStatus(403);
    }

    public function test_parent_can_view_reports_of_own_device(): void
    {
        $parent = User::factory()->create();
        $device = Device::factory()->create(['user_id' => $parent->id]);
        UsageReport::factory()->count(3)->create(['device_id' => $device->id]);

        Sanctum::actingAs($parent);

        $response = $this->getJson("/api/parent/devices/{$device->id}/reports");

        $response->assertStatus(200)
            ->assertJsonCount(3);
    }

    public function test_parent_can_view_alerts_of_own_device(): void
    {
        $parent = User::factory()->create();
        $device = Device::factory()->create(['user_id' => $parent->id]);
        $device->alerts()->create([
            'type' => 'pin_lockout',
            'message' => 'Test lockout alert',
            'details' => ['consecutive_fails' => 5],
        ]);

        Sanctum::actingAs($parent);

        $response = $this->getJson("/api/parent/devices/{$device->id}/alerts");

        $response->assertStatus(200)
            ->assertJsonCount(1)
            ->assertJsonFragment([
                'type' => 'pin_lockout',
                'message' => 'Test lockout alert',
            ]);
    }

    public function test_parent_cannot_view_alerts_of_another_parents_device(): void
    {
        $parentA = User::factory()->create();
        $parentB = User::factory()->create();
        $deviceB = Device::factory()->create(['user_id' => $parentB->id]);
        $deviceB->alerts()->create([
            'type' => 'pin_lockout',
            'message' => 'Alert B',
        ]);

        Sanctum::actingAs($parentA);

        $response = $this->getJson("/api/parent/devices/{$deviceB->id}/alerts");

        $response->assertStatus(403);
    }

    public function test_parent_can_sync_and_get_time_limits_for_their_device(): void
    {
        $parent = User::factory()->create();
        $device = Device::factory()->create(['user_id' => $parent->id]);

        Sanctum::actingAs($parent);

        $syncRes = $this->postJson("/api/parent/devices/{$device->id}/time-limits", [
            'limits' => [
                [
                    'package_name' => 'com.zhiliaoapp.musically',
                    'daily_limit_minutes' => 45,
                    'is_active' => true,
                ],
                [
                    'package_name' => 'com.google.android.youtube',
                    'daily_limit_minutes' => 60,
                ],
            ],
        ]);

        $syncRes->assertStatus(200)
            ->assertJson(['status' => 'rules_synced'])
            ->assertJsonCount(2, 'rules');

        $getRes = $this->getJson("/api/parent/devices/{$device->id}/time-limits");
        $getRes->assertStatus(200)->assertJsonCount(2);
    }

    public function test_parent_cannot_sync_or_get_time_limits_of_another_parents_device(): void
    {
        $parentA = User::factory()->create();
        $parentB = User::factory()->create();
        $deviceB = Device::factory()->create(['user_id' => $parentB->id]);

        Sanctum::actingAs($parentA);

        $postRes = $this->postJson("/api/parent/devices/{$deviceB->id}/time-limits", [
            'limits' => [['package_name' => 'com.tiktok', 'daily_limit_minutes' => 30]],
        ]);
        $postRes->assertStatus(403);

        $getRes = $this->getJson("/api/parent/devices/{$deviceB->id}/time-limits");
        $getRes->assertStatus(403);
    }

    public function test_parent_can_delete_time_limit(): void
    {
        $parent = User::factory()->create();
        $device = Device::factory()->create(['user_id' => $parent->id]);
        $limit = $device->timeLimits()->create([
            'package_name' => 'com.game.app',
            'daily_limit_minutes' => 30,
        ]);

        Sanctum::actingAs($parent);

        $delRes = $this->deleteJson("/api/parent/devices/{$device->id}/time-limits/{$limit->id}");
        $delRes->assertStatus(204);

        $this->assertDatabaseMissing('device_time_limits', ['id' => $limit->id]);
    }

    public function test_parent_can_get_device_locations(): void
    {
        $parent = User::factory()->create();
        $device = Device::factory()->create(['user_id' => $parent->id]);

        $device->locations()->create([
            'latitude' => -6.2000,
            'longitude' => 106.8166,
            'accuracy' => 10.0,
            'provider' => 'gps',
            'recorded_at' => now(),
        ]);

        Sanctum::actingAs($parent);

        $response = $this->getJson("/api/parent/devices/{$device->id}/locations");
        $response->assertStatus(200)
            ->assertJsonCount(1)
            ->assertJsonFragment([
                'latitude' => -6.2,
                'longitude' => 106.8166,
            ]);
    }

    public function test_parent_cannot_get_locations_of_another_parents_device(): void
    {
        $parentA = User::factory()->create();
        $parentB = User::factory()->create();
        $deviceB = Device::factory()->create(['user_id' => $parentB->id]);

        Sanctum::actingAs($parentA);

        $response = $this->getJson("/api/parent/devices/{$deviceB->id}/locations");
        $response->assertStatus(403);
    }

    public function test_parent_can_send_locate_now_command(): void
    {
        $parent = User::factory()->create();
        $device = Device::factory()->create([
            'user_id' => $parent->id,
            'fcm_token' => 'mock-fcm-token-child',
        ]);

        Sanctum::actingAs($parent);

        Http::fake([
            'https://fcm.googleapis.com/*' => Http::response(['name' => 'projects/test/messages/msg-123'], 200),
        ]);

        $response = $this->postJson("/api/parent/devices/{$device->id}/command", [
            'cmd' => 'locate_now',
        ]);

        $response->assertStatus(200)
            ->assertJson(['sent' => true]);

        Http::assertSent(function ($request) {
            $data = $request->data();
            return ($data['message']['data']['cmd'] ?? '') === 'locate_now';
        });
    }

    public function test_parent_can_get_and_set_family_dns_preset(): void
    {
        Http::fake([
            'https://fcm.googleapis.com/*' => Http::response(['name' => 'projects/test/messages/msg-dns-1'], 200),
        ]);

        $parent = User::factory()->create();
        $device = Device::factory()->create([
            'user_id' => $parent->id,
            'fcm_token' => 'mock-fcm-child-dns',
            'dns_mode' => 'opportunistic',
            'dns_host' => null,
        ]);

        Sanctum::actingAs($parent);

        // Get initial DNS
        $getRes = $this->getJson("/api/parent/devices/{$device->id}/dns");
        $getRes->assertStatus(200)
            ->assertJson([
                'dns_mode' => 'opportunistic',
                'dns_host' => null,
            ]);

        // Set preset Cloudflare Family
        $postRes = $this->postJson("/api/parent/devices/{$device->id}/dns", [
            'preset' => 'cloudflare_family',
        ]);

        $postRes->assertStatus(200)
            ->assertJson([
                'status' => 'dns_configured',
                'dns_mode' => 'specified',
                'dns_host' => 'family.cloudflare-dns.com',
                'sent' => true,
            ]);

        $device->refresh();
        $this->assertEquals('specified', $device->dns_mode);
        $this->assertEquals('family.cloudflare-dns.com', $device->dns_host);

        Http::assertSent(function ($request) {
            $data = $request->data();
            return ($data['message']['data']['cmd'] ?? '') === 'set_dns'
                && ($data['message']['data']['dns_host'] ?? '') === 'family.cloudflare-dns.com'
                && ($data['message']['data']['dns_mode'] ?? '') === 'specified';
        });
    }

    public function test_parent_can_set_custom_dns_and_disable_it(): void
    {
        Http::fake([
            'https://fcm.googleapis.com/*' => Http::response(['name' => 'projects/test/messages/msg-dns-2'], 200),
        ]);

        $parent = User::factory()->create();
        $device = Device::factory()->create([
            'user_id' => $parent->id,
            'fcm_token' => 'mock-fcm-child-dns-custom',
        ]);

        Sanctum::actingAs($parent);

        // Set custom DNS host
        $res = $this->postJson("/api/parent/devices/{$device->id}/dns", [
            'preset' => 'custom',
            'dns_host' => 'custom-family-dns.example.com',
        ]);

        $res->assertStatus(200)
            ->assertJson([
                'status' => 'dns_configured',
                'dns_mode' => 'specified',
                'dns_host' => 'custom-family-dns.example.com',
            ]);

        // Reset to off / opportunistic
        $resetRes = $this->postJson("/api/parent/devices/{$device->id}/dns", [
            'preset' => 'off',
        ]);

        $resetRes->assertStatus(200)
            ->assertJson([
                'status' => 'dns_configured',
                'dns_mode' => 'opportunistic',
                'dns_host' => null,
            ]);
    }

    public function test_parent_cannot_access_or_set_dns_for_other_parents_device(): void
    {
        $parent1 = User::factory()->create();
        $parent2 = User::factory()->create();
        $device1 = Device::factory()->create(['user_id' => $parent1->id]);

        Sanctum::actingAs($parent2);

        $getRes = $this->getJson("/api/parent/devices/{$device1->id}/dns");
        $getRes->assertStatus(403);

        $postRes = $this->postJson("/api/parent/devices/{$device1->id}/dns", [
            'preset' => 'cloudflare_family',
        ]);
        $postRes->assertStatus(403);
    }

    public function test_parent_can_send_set_dns_command_via_generic_command_endpoint(): void
    {
        Http::fake([
            'https://fcm.googleapis.com/*' => Http::response(['name' => 'projects/test/messages/msg-dns-cmd'], 200),
        ]);

        $parent = User::factory()->create();
        $device = Device::factory()->create([
            'user_id' => $parent->id,
            'fcm_token' => 'mock-fcm-child-dns-cmd',
        ]);

        Sanctum::actingAs($parent);

        $res = $this->postJson("/api/parent/devices/{$device->id}/command", [
            'cmd' => 'set_dns',
            'dns_host' => 'family.adguard-dns.com',
            'dns_mode' => 'specified',
        ]);

        $res->assertStatus(200)
            ->assertJson(['sent' => true]);

        Http::assertSent(function ($request) {
            $data = $request->data();
            return ($data['message']['data']['cmd'] ?? '') === 'set_dns'
                && ($data['message']['data']['dns_host'] ?? '') === 'family.adguard-dns.com';
        });
    }

    public function test_parent_can_send_set_usb_debugging_command(): void
    {
        Http::fake([
            'https://fcm.googleapis.com/*' => Http::response(['name' => 'projects/test/messages/msg-usb-cmd'], 200),
        ]);

        $parent = User::factory()->create();
        $device = Device::factory()->create([
            'user_id' => $parent->id,
            'fcm_token' => 'mock-fcm-child-usb-cmd',
        ]);

        Sanctum::actingAs($parent);

        $res = $this->postJson("/api/parent/devices/{$device->id}/command", [
            'cmd' => 'set_usb_debugging',
            'locked' => true,
        ]);

        $res->assertStatus(200)
            ->assertJson(['sent' => true]);

        Http::assertSent(function ($request) {
            $data = $request->data();
            return ($data['message']['data']['cmd'] ?? '') === 'set_usb_debugging'
                && ($data['message']['data']['locked'] ?? '') === '1';
        });
    }

    public function test_device_ping_and_fallback_auth_headers_with_whitespace_trim(): void
    {
        $rawToken = 'device-sync-token-999';
        $device = Device::factory()->create([
            'token_hash' => hash('sha256', $rawToken),
            'last_seen_at' => null,
        ]);

        // 1. Standard Bearer with extra spaces around token
        $this->withHeaders(['Authorization' => "Bearer   {$rawToken}  \n"])
            ->getJson('/api/device/ping')
            ->assertStatus(200)
            ->assertJson([
                'status' => 'ok',
                'device_id' => $device->id,
            ]);

        $device->refresh();
        $this->assertNotNull($device->last_seen_at);

        // 2. X-Device-Token fallback when Apache strips Authorization header
        $this->withHeaders(['X-Device-Token' => " {$rawToken} "])
            ->getJson('/api/device/ping')
            ->assertStatus(200)
            ->assertJson(['status' => 'ok']);
    }
}
