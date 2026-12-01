<?php

namespace Tests\Feature;

use App\Models\Device;
use App\Models\ParentAuditLog;
use App\Models\User;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Tests\TestCase;

class ParentAuditLogTest extends TestCase
{
    use RefreshDatabase;

    private User $owner;
    private User $coParent;
    private Device $device;

    protected function setUp(): void
    {
        parent::setUp();

        $this->owner = User::factory()->create(['name' => 'Ayah']);
        $this->coParent = User::factory()->create(['name' => 'Ibu']);
        $this->device = Device::create([
            'name' => 'HP Anak',
            'user_id' => $this->owner->id,
            'token_hash' => hash('sha256', 'audit-device-token'),
        ]);
        $this->device->coParents()->attach($this->coParent->id, [
            'role' => 'co_parent',
            'invited_by' => $this->owner->id,
        ]);
    }

    public function test_parent_and_coparent_actions_are_recorded_and_visible(): void
    {
        $this->actingAs($this->owner)
            ->postJson("/api/parent/devices/{$this->device->id}/bonus-time", ['minutes' => 15])
            ->assertStatus(200);

        $this->actingAs($this->coParent)
            ->putJson("/api/parent/devices/{$this->device->id}/apps/com.google.android.youtube/policy", [
                'status' => 'limit',
                'daily_limit_minutes' => 45,
            ])
            ->assertStatus(200);

        $res = $this->actingAs($this->owner)
            ->getJson("/api/parent/devices/{$this->device->id}/audit-logs");

        $res->assertStatus(200)
            ->assertJsonCount(2)
            ->assertJsonPath('0.user_name', 'Ibu')
            ->assertJsonPath('0.action', 'set_app_policy')
            ->assertJsonPath('1.user_name', 'Ayah')
            ->assertJsonPath('1.action', 'grant_bonus_time');
    }

    public function test_unauthorized_user_cannot_view_audit_logs(): void
    {
        ParentAuditLog::record($this->device, $this->owner, 'lock_device', 'Mengunci layar HP');

        $stranger = User::factory()->create();
        $this->actingAs($stranger)
            ->getJson("/api/parent/devices/{$this->device->id}/audit-logs")
            ->assertStatus(403);
    }
}
