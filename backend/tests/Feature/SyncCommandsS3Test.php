<?php

namespace Tests\Feature;

use App\Models\Device;
use App\Models\DeviceTimeLimit;
use App\Models\User;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Tests\TestCase;

class SyncCommandsS3Test extends TestCase
{
    use RefreshDatabase;

    public function test_device_usage_updates_remaining_time_and_resets_across_midnight(): void
    {
        $user = User::factory()->create();
        $plainToken = 'test-token-s3-' . uniqid();
        $device = Device::create([
            'user_id' => $user->id,
            'name' => 'HP Anak S3',
            'token_hash' => hash('sha256', $plainToken),
        ]);

        $limit = DeviceTimeLimit::create([
            'device_id' => $device->id,
            'package_name' => 'com.google.android.youtube',
            'daily_limit_minutes' => 30,
            'is_active' => true,
        ]);

        $this->withHeaders(['Authorization' => "Bearer {$plainToken}"])
            ->postJson('/api/device/time-limits/usage', [
                'usage' => [
                    ['package_name' => 'com.google.android.youtube', 'used_seconds' => 13 * 60 + 20],
                ],
            ])
            ->assertNoContent();

        $limit->refresh();
        $this->assertSame(13, $limit->usedMinutesToday());
        $this->assertSame(17, $limit->remainingMinutesToday());

        // Simulasikan hari berganti (usage_updated_at kemarin) -> reset ke 0
        $limit->forceFill(['usage_updated_at' => now()->subDay()])->save();
        $this->assertSame(0, $limit->usedMinutesToday());
        $this->assertSame(30, $limit->remainingMinutesToday());
    }
}
