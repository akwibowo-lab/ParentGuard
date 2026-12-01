<?php

namespace Tests\Feature;

use App\Filament\Resources\Devices\Pages\ViewDevice;
use App\Models\Device;
use App\Models\DeviceTimeLimit;
use App\Models\TimeExtensionRequest;
use App\Models\User;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Livewire\Livewire;
use Tests\TestCase;

class TimeExtensionAndBeaconTest extends TestCase
{
    use RefreshDatabase;

    public function test_device_can_request_time_extension_and_parent_can_approve(): void
    {
        $user = User::factory()->create(['email_verified_at' => now()]);
        $token = 'tok-ext-123';
        $device = Device::create([
            'user_id' => $user->id,
            'name' => 'HP Anak',
            'token_hash' => hash('sha256', $token),
        ]);

        DeviceTimeLimit::create([
            'device_id' => $device->id,
            'package_name' => 'com.google.android.youtube',
            'daily_limit_minutes' => 30,
            'is_active' => true,
        ]);

        // 1. Device requests +15 minutes
        $this->withToken($token)
            ->postJson('/api/device/time-extension-requests', [
                'package_name' => 'com.google.android.youtube',
                'app_name' => 'YouTube',
                'requested_minutes' => 15,
            ])
            ->assertCreated()
            ->assertJson(['status' => 'pending']);

        // Duplicate within 10 minutes returns 200 without creating a second row
        $this->withToken($token)
            ->postJson('/api/device/time-extension-requests', [
                'package_name' => 'com.google.android.youtube',
                'app_name' => 'YouTube',
                'requested_minutes' => 15,
            ])
            ->assertOk()
            ->assertJson(['duplicate' => true]);

        $this->assertSame(1, TimeExtensionRequest::count());
        $this->assertSame(1, $user->fresh()->notifications()->count());

        $req = TimeExtensionRequest::firstOrFail();

        // 2. Parent approves from ViewDevice
        $this->actingAs($user);
        Livewire::test(ViewDevice::class, ['record' => $device->id])
            ->call('approveTimeExtension', $req->id);

        $this->assertSame('approved', $req->fresh()->status);
        $this->assertSame(45, $device->timeLimits()->first()->daily_limit_minutes);
        $this->assertDatabaseHas('device_commands', [
            'device_id' => $device->id,
            'command' => 'sync_rules',
        ]);
    }

    public function test_parent_can_trigger_ring_beacon_from_view_device(): void
    {
        $user = User::factory()->create(['email_verified_at' => now()]);
        $device = Device::create([
            'user_id' => $user->id,
            'name' => 'HP Anak',
            'token_hash' => hash('sha256', 'tok-beacon-123'),
        ]);

        $this->actingAs($user);
        Livewire::test(ViewDevice::class, ['record' => $device->id])
            ->call('ringBeacon');

        $this->assertDatabaseHas('device_commands', [
            'device_id' => $device->id,
            'command' => 'ring_beacon',
        ]);
    }
}
