<?php

namespace Tests\Feature;

use App\Models\Device;
use App\Models\DeviceLocation;
use App\Models\User;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Tests\TestCase;

class PruneLocationsTest extends TestCase
{
    use RefreshDatabase;

    public function test_prune_locations_deletes_records_older_than_30_days(): void
    {
        $user = User::factory()->create();
        $device = Device::create([
            'user_id' => $user->id,
            'name' => 'HP Anak',
            'token_hash' => hash('sha256', 'tok-prune-123'),
        ]);

        $old = DeviceLocation::create([
            'device_id' => $device->id,
            'latitude' => -6.2,
            'longitude' => 106.8,
            'recorded_at' => now()->subDays(31),
        ]);

        $recent = DeviceLocation::create([
            'device_id' => $device->id,
            'latitude' => -6.21,
            'longitude' => 106.81,
            'recorded_at' => now()->subDays(5),
        ]);

        $this->artisan('parentguard:prune-locations --days=30')
            ->assertSuccessful();

        $this->assertDatabaseMissing('device_locations', ['id' => $old->id]);
        $this->assertDatabaseHas('device_locations', ['id' => $recent->id]);
    }
}
