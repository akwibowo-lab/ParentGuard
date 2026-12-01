<?php

namespace Tests\Feature;

use App\Models\Device;
use App\Models\User;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Tests\TestCase;

class SyncCommandsS2Test extends TestCase
{
    use RefreshDatabase;

    private function makeDevice(array $overrides = []): array
    {
        $user = User::factory()->create();
        $plainToken = 'test-token-s2-' . uniqid();
        $device = Device::create(array_merge([
            'user_id' => $user->id,
            'name' => 'HP Anak S2',
            'token_hash' => hash('sha256', $plainToken),
        ], $overrides));

        return [$device, $plainToken];
    }

    public function test_initial_import_from_device_populates_desired_state(): void
    {
        [$device, $plainToken] = $this->makeDevice();
        $initialApps = array_map(fn ($i) => "com.example.app{$i}", range(1, 18));

        $res = $this->withHeaders(['Authorization' => "Bearer {$plainToken}"])
            ->postJson('/api/device/sync', [
                'applied_version' => 0,
                'source' => 'initial_import',
                'applied_state' => [
                    'locked_packages' => $initialApps,
                    'usb_debugging_locked' => true,
                ],
                'local_locked_packages' => $initialApps,
            ]);

        $res->assertOk()
            ->assertJsonPath('desired_version', 1)
            ->assertJsonPath('in_sync', true);

        $device->refresh();
        $this->assertCount(18, $device->locked_packages);
        $this->assertCount(18, $device->desired_state['locked_packages']);
        $this->assertTrue($device->applied_state['usb_debugging_locked']);
    }

    public function test_server_wins_when_device_version_is_stale(): void
    {
        [$device, $plainToken] = $this->makeDevice();
        $device->bumpDesiredState(['locked_packages' => ['com.server.a', 'com.server.b']]);
        $device->bumpDesiredState(['locked_packages' => ['com.server.a']]);

        $res = $this->withHeaders(['Authorization' => "Bearer {$plainToken}"])
            ->postJson('/api/device/sync', [
                'applied_version' => 1,
                'source' => 'sync',
                'applied_state' => [
                    'locked_packages' => ['com.stale.app'],
                    'usb_debugging_locked' => false,
                ],
                'local_locked_packages' => ['com.stale.app'],
            ]);

        $res->assertOk()
            ->assertJsonPath('desired_version', 2)
            ->assertJsonPath('in_sync', false)
            ->assertJsonPath('desired_state.locked_packages', ['com.server.a']);

        $device->refresh();
        $this->assertSame(['com.server.a'], $device->locked_packages);
        $this->assertSame(['com.stale.app'], $device->applied_state['locked_packages']);
        $this->assertFalse($device->applied_state['usb_debugging_locked']);
    }

    public function test_device_local_change_with_latest_version_updates_server(): void
    {
        [$device, $plainToken] = $this->makeDevice();
        $v = $device->bumpDesiredState(['locked_packages' => ['com.app.one']]);

        $res = $this->withHeaders(['Authorization' => "Bearer {$plainToken}"])
            ->postJson('/api/device/sync', [
                'applied_version' => $v,
                'source' => 'device_local',
                'applied_state' => [
                    'locked_packages' => ['com.app.one', 'com.app.two'],
                ],
                'local_locked_packages' => ['com.app.one', 'com.app.two'],
            ]);

        $res->assertOk()
            ->assertJsonPath('desired_version', $v + 1)
            ->assertJsonPath('in_sync', true);

        $device->refresh();
        $this->assertSame(['com.app.one', 'com.app.two'], $device->locked_packages);
    }

    public function test_report_endpoint_does_not_overwrite_server_desired_blocklist(): void
    {
        [$device, $plainToken] = $this->makeDevice();
        $device->bumpDesiredState(['locked_packages' => ['com.server.locked']]);

        $this->withHeaders(['Authorization' => "Bearer {$plainToken}"])
            ->postJson('/api/device/report', [
                'from' => now()->subHour()->getTimestampMs(),
                'to' => now()->getTimestampMs(),
                'apps' => [['package' => 'com.youtube', 'seconds' => 120]],
                'locked' => [],
            ])
            ->assertNoContent();

        $device->refresh();
        $this->assertSame(['com.server.locked'], $device->locked_packages);
    }
}
