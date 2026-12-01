<?php

namespace Tests\Feature;

use App\Models\Device;
use App\Models\DeviceTimeLimit;
use App\Models\User;
use Carbon\Carbon;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Tests\TestCase;

class WeekendTimeLimitTest extends TestCase
{
    use RefreshDatabase;

    private User $user;
    private Device $device;
    private string $deviceToken = 'weekend-limit-device-token';

    protected function setUp(): void
    {
        parent::setUp();

        $this->user = User::factory()->create();
        $this->device = Device::create([
            'name' => 'HP Anak',
            'user_id' => $this->user->id,
            'token_hash' => hash('sha256', $this->deviceToken),
            'installed_apps' => [
                ['package' => 'com.google.android.youtube', 'name' => 'YouTube', 'is_system' => false],
            ],
        ]);
    }

    public function test_parent_can_set_and_clear_weekend_limit_via_app_policy(): void
    {
        $res = $this->actingAs($this->user)->putJson(
            "/api/parent/devices/{$this->device->id}/apps/com.google.android.youtube/policy",
            [
                'status' => 'limit',
                'daily_limit_minutes' => 30,
                'weekend_limit_minutes' => 90,
            ]
        );
        $res->assertStatus(200);

        $appsRes = $this->actingAs($this->user)->getJson("/api/parent/devices/{$this->device->id}/apps");
        $appsRes->assertStatus(200)
            ->assertJsonPath('apps.0.daily_limit_minutes', 30)
            ->assertJsonPath('apps.0.weekend_limit_minutes', 90);

        $deviceRes = $this->withToken($this->deviceToken)->getJson('/api/device/time-limits');
        $deviceRes->assertStatus(200)
            ->assertJsonPath('rules.0.daily_limit_minutes', 30)
            ->assertJsonPath('rules.0.weekend_limit_minutes', 90);

        // Clear weekend limit explicitly
        $this->actingAs($this->user)->putJson(
            "/api/parent/devices/{$this->device->id}/apps/com.google.android.youtube/policy",
            [
                'status' => 'limit',
                'daily_limit_minutes' => 30,
                'weekend_limit_minutes' => null,
            ]
        )->assertStatus(200);

        $limit = DeviceTimeLimit::where('device_id', $this->device->id)->firstOrFail();
        $this->assertNull($limit->weekend_limit_minutes);
    }

    public function test_effective_limit_uses_weekend_minutes_only_on_saturday_and_sunday(): void
    {
        $limit = DeviceTimeLimit::create([
            'device_id' => $this->device->id,
            'package_name' => 'com.google.android.youtube',
            'daily_limit_minutes' => 30,
            'weekend_limit_minutes' => 90,
            'is_active' => true,
        ]);

        $wednesday = Carbon::parse('2026-11-25 12:00:00'); // Wednesday
        $saturday = Carbon::parse('2026-11-28 12:00:00');  // Saturday
        $sunday = Carbon::parse('2026-11-29 12:00:00');    // Sunday

        $this->assertEquals(30, $limit->effectiveLimitMinutes($wednesday));
        $this->assertEquals(90, $limit->effectiveLimitMinutes($saturday));
        $this->assertEquals(90, $limit->effectiveLimitMinutes($sunday));
    }
}
