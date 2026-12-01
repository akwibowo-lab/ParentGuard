<?php

namespace Tests\Feature;

use App\Models\Device;
use App\Models\User;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Tests\TestCase;

class BonusTimeTest extends TestCase
{
    use RefreshDatabase;

    private User $user;
    private Device $device;
    private string $deviceToken = 'bonus-time-device-token';

    protected function setUp(): void
    {
        parent::setUp();

        $this->user = User::factory()->create();
        $this->device = Device::create([
            'name' => 'HP Anak',
            'user_id' => $this->user->id,
            'token_hash' => hash('sha256', $this->deviceToken),
        ]);

        $this->device->timeLimits()->create([
            'package_name' => 'com.google.android.youtube',
            'daily_limit_minutes' => 30,
            'is_active' => true,
        ]);
    }

    public function test_parent_can_grant_accumulate_and_reset_bonus_time(): void
    {
        $res1 = $this->actingAs($this->user)
            ->postJson("/api/parent/devices/{$this->device->id}/bonus-time", ['minutes' => 15]);
        $res1->assertStatus(200)
            ->assertJsonPath('status', 'bonus_granted')
            ->assertJsonPath('bonus_minutes_today', 15);

        $res2 = $this->actingAs($this->user)
            ->postJson("/api/parent/devices/{$this->device->id}/bonus-time", ['minutes' => 30]);
        $res2->assertStatus(200)
            ->assertJsonPath('bonus_minutes_today', 45);

        // Device endpoint returns bonus_minutes_today without altering permanent daily_limit_minutes
        $deviceRes = $this->withToken($this->deviceToken)->getJson('/api/device/time-limits');
        $deviceRes->assertStatus(200)
            ->assertJsonPath('bonus_minutes_today', 45)
            ->assertJsonPath('rules.0.daily_limit_minutes', 30);

        // Parent detail endpoint also exposes bonus_minutes_today
        $showRes = $this->actingAs($this->user)->getJson("/api/parent/devices/{$this->device->id}");
        $showRes->assertStatus(200)
            ->assertJsonPath('device.bonus_minutes_today', 45);

        // Reset bonus
        $resetRes = $this->actingAs($this->user)
            ->postJson("/api/parent/devices/{$this->device->id}/bonus-time", ['minutes' => 0]);
        $resetRes->assertStatus(200)
            ->assertJsonPath('status', 'bonus_reset')
            ->assertJsonPath('bonus_minutes_today', 0);
    }

    public function test_yesterday_bonus_expires_automatically(): void
    {
        $this->device->update([
            'bonus_minutes_today' => 60,
            'bonus_date' => now()->subDay()->toDateString(),
        ]);

        $this->assertEquals(0, $this->device->fresh()->effectiveBonusMinutesToday());

        $deviceRes = $this->withToken($this->deviceToken)->getJson('/api/device/time-limits');
        $deviceRes->assertStatus(200)
            ->assertJsonPath('bonus_minutes_today', 0);
    }

    public function test_unauthorized_parent_cannot_grant_bonus_time(): void
    {
        $other = User::factory()->create();

        $this->actingAs($other)
            ->postJson("/api/parent/devices/{$this->device->id}/bonus-time", ['minutes' => 15])
            ->assertStatus(403);
    }
}
