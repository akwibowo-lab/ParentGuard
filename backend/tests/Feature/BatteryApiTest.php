<?php

namespace Tests\Feature;

use App\Models\Device;
use App\Models\User;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Illuminate\Support\Facades\Http;
use Illuminate\Support\Facades\Mail;
use Tests\TestCase;

class BatteryApiTest extends TestCase
{
    use RefreshDatabase;

    private User $user;
    private Device $device;
    private string $rawToken = 'test-battery-token';

    protected function setUp(): void
    {
        parent::setUp();

        $this->user = User::factory()->create([
            'email' => 'ortu@example.com',
        ]);

        $this->device = Device::create([
            'name' => 'HP Anak Budi',
            'user_id' => $this->user->id,
            'token_hash' => hash('sha256', $this->rawToken),
        ]);
    }

    public function test_device_can_report_normal_battery_status(): void
    {
        $response = $this->withToken($this->rawToken)->postJson('/api/device/battery', [
            'battery_level' => 85,
            'is_charging' => true,
        ]);

        $response->assertStatus(200)
            ->assertJson([
                'status' => 'battery_recorded',
                'battery_level' => 85,
                'is_charging' => true,
                'alert_triggered' => false,
            ]);

        $this->device->refresh();
        $this->assertEquals(85, $this->device->battery_level);
        $this->assertTrue($this->device->is_charging);
        $this->assertNotNull($this->device->battery_updated_at);
        $this->assertCount(0, $this->device->alerts);
    }

    public function test_critical_battery_triggers_low_battery_alert(): void
    {
        Http::fake();

        $response = $this->withToken($this->rawToken)->postJson('/api/device/battery', [
            'battery_level' => 12,
            'is_charging' => false,
        ]);

        $response->assertStatus(200)
            ->assertJson([
                'status' => 'battery_recorded',
                'battery_level' => 12,
                'is_charging' => false,
                'alert_triggered' => true,
            ]);

        $this->device->refresh();
        $this->assertEquals(12, $this->device->battery_level);
        $this->assertFalse($this->device->is_charging);

        // Alert tercatat di database
        $this->assertCount(1, $this->device->alerts);
        $alert = $this->device->alerts->first();
        $this->assertEquals('low_battery', $alert->type);
        $this->assertStringContainsString('12%', $alert->message);

        Http::assertNothingSent();
    }

    public function test_low_battery_alert_is_throttled_within_30_minutes(): void
    {
        // Panggilan pertama: alert terpicu
        $this->withToken($this->rawToken)->postJson('/api/device/battery', [
            'battery_level' => 14,
            'is_charging' => false,
        ])->assertJson(['alert_triggered' => true]);

        $this->assertCount(1, $this->device->alerts);

        // Panggilan kedua 5 menit kemudian (baterai 13%, masih kritis): di-throttle
        $response = $this->withToken($this->rawToken)->postJson('/api/device/battery', [
            'battery_level' => 13,
            'is_charging' => false,
        ]);

        $response->assertStatus(200)
            ->assertJson([
                'status' => 'battery_recorded',
                'battery_level' => 13,
                'alert_triggered' => false,
            ]);

        // Tetap hanya 1 alert
        $this->assertCount(1, $this->device->alerts);
    }

    public function test_low_battery_does_not_trigger_when_device_is_charging(): void
    {
        $response = $this->withToken($this->rawToken)->postJson('/api/device/battery', [
            'battery_level' => 10,
            'is_charging' => true, // Sedang di-charge
        ]);

        $response->assertStatus(200)
            ->assertJson([
                'status' => 'battery_recorded',
                'battery_level' => 10,
                'is_charging' => true,
                'alert_triggered' => false,
            ]);

        $this->assertCount(0, $this->device->alerts);
    }

    public function test_battery_validation_fails_on_invalid_data(): void
    {
        $response = $this->withToken($this->rawToken)->postJson('/api/device/battery', [
            'battery_level' => 150, // Out of range 0-100
            'is_charging' => 'not-a-bool',
        ]);

        $response->assertStatus(422);
    }

    public function test_device_can_report_permission_health_and_parent_can_view_it(): void
    {
        $response = $this->withToken($this->rawToken)->postJson('/api/device/battery', [
            'battery_level' => 75,
            'is_charging' => false,
            'permission_health' => [
                'device_owner' => true,
                'usage_stats' => false,
                'location' => true,
                'battery_optimization' => true,
                'always_on_vpn' => false,
            ],
        ]);

        $response->assertStatus(200);
        $this->device->refresh();
        $this->assertEquals([
            'device_owner' => true,
            'usage_stats' => false,
            'location' => true,
            'battery_optimization' => true,
            'always_on_vpn' => false,
        ], $this->device->permission_health);
        $this->assertNotNull($this->device->permission_health_updated_at);

        $parentRes = $this->actingAs($this->user)->getJson("/api/parent/devices/{$this->device->id}");
        $parentRes->assertStatus(200)
            ->assertJsonPath('device.permission_health.device_owner', true)
            ->assertJsonPath('device.permission_health.usage_stats', false);
    }
}

