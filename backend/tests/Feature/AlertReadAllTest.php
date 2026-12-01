<?php

namespace Tests\Feature;

use App\Models\Device;
use App\Models\User;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Tests\TestCase;

class AlertReadAllTest extends TestCase
{
    use RefreshDatabase;

    public function test_parent_can_mark_all_alerts_read_and_clear_badge_count(): void
    {
        $user = User::factory()->create();
        $device = Device::create([
            'name' => 'HP Anak',
            'user_id' => $user->id,
            'token_hash' => hash('sha256', 'alert-read-token'),
        ]);

        $device->alerts()->create(['type' => 'low_battery', 'message' => 'Baterai 10%']);
        $device->alerts()->create(['type' => 'pin_lockout', 'message' => 'PIN salah 3x']);

        $this->actingAs($user)
            ->getJson('/api/parent/devices')
            ->assertStatus(200)
            ->assertJsonPath('0.recent_alerts_count', 2);

        $this->actingAs($user)
            ->postJson("/api/parent/devices/{$device->id}/alerts/read-all")
            ->assertStatus(200)
            ->assertJsonPath('marked', 2);

        $this->actingAs($user)
            ->getJson('/api/parent/devices')
            ->assertStatus(200)
            ->assertJsonPath('0.recent_alerts_count', 0);

        $this->actingAs($user)
            ->getJson("/api/parent/devices/{$device->id}")
            ->assertStatus(200)
            ->assertJsonPath('counts.alerts_7d', 0);
    }
}
