<?php

namespace Tests\Feature;

use App\Models\Device;
use App\Models\DeviceTimeLimit;
use App\Models\User;
use App\Services\AppPolicyService;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Tests\TestCase;

class AppPolicyExclusivityTest extends TestCase
{
    use RefreshDatabase;

    private function createDeviceWithApps(): Device
    {
        $user = User::factory()->create();

        return Device::create([
            'user_id' => $user->id,
            'name' => 'HP Anak W3',
            'token_hash' => hash('sha256', 'w3-test-token'),
            'locked_packages' => [],
            'installed_apps' => [
                ['package' => 'com.google.android.youtube', 'name' => 'YouTube'],
                ['package' => 'com.zhiliaoapp.musically', 'name' => 'TikTok'],
                ['package' => 'com.whatsapp', 'name' => 'WhatsApp'],
            ],
        ]);
    }

    public function test_blocking_app_pauses_active_time_limit_and_unblocking_restores_it(): void
    {
        $device = $this->createDeviceWithApps();
        $service = app(AppPolicyService::class);
        $pkg = 'com.google.android.youtube';

        // 1. Set batas waktu 45 menit
        $service->setSingleAppPolicy($device, $pkg, AppPolicyService::STATUS_LIMIT, 45);
        $limit = DeviceTimeLimit::where('device_id', $device->id)->where('package_name', $pkg)->first();
        $this->assertNotNull($limit);
        $this->assertTrue($limit->is_active);
        $this->assertFalse($limit->paused_by_block);
        $this->assertSame(45, $limit->daily_limit_minutes);

        // 2. Blokir app -> batas waktu disimpan nonaktif (paused_by_block = true)
        $res = $service->setSingleAppPolicy($device->fresh(), $pkg, AppPolicyService::STATUS_BLOCKED);
        $this->assertSame(45, $res['paused_limit_minutes']);

        $device->refresh();
        $limit->refresh();
        $this->assertContains($pkg, $device->effectiveDesiredState()['locked_packages']);
        $this->assertFalse($limit->is_active);
        $this->assertTrue($limit->paused_by_block);
        $this->assertSame(45, $limit->daily_limit_minutes);

        // 3. Aplikasi diblokir tidak muncul di pemilih Batas Waktu Layar
        $available = $service->availableAppsForTimeLimit($device);
        $this->assertArrayNotHasKey($pkg, $available);
        $this->assertArrayHasKey('com.zhiliaoapp.musically', $available);

        // 4. Endpoint GET /api/device/time-limits tidak mengembalikan aplikasi yang diblokir
        $this->withToken('w3-test-token')
            ->getJson('/api/device/time-limits')
            ->assertOk()
            ->assertJsonMissing(['package_name' => $pkg]);

        // 5. Buka blokir -> batas waktu 45 menit dipulihkan otomatis
        $restored = $service->unblockApp($device, $pkg);
        $this->assertNotNull($restored);
        $this->assertTrue($restored->is_active);
        $this->assertFalse($restored->paused_by_block);
        $this->assertSame(45, $restored->daily_limit_minutes);
        $this->assertNotContains($pkg, $device->fresh()->effectiveDesiredState()['locked_packages']);
    }

    public function test_setting_status_to_free_removes_both_block_and_active_limit(): void
    {
        $device = $this->createDeviceWithApps();
        $service = app(AppPolicyService::class);
        $pkg = 'com.zhiliaoapp.musically';

        $service->setSingleAppPolicy($device, $pkg, AppPolicyService::STATUS_LIMIT, 30);
        $service->setSingleAppPolicy($device->fresh(), $pkg, AppPolicyService::STATUS_FREE);

        $limit = DeviceTimeLimit::where('device_id', $device->id)->where('package_name', $pkg)->first();
        $this->assertFalse($limit->is_active);
        $this->assertFalse($limit->paused_by_block);
        $this->assertNotContains($pkg, $device->fresh()->effectiveDesiredState()['locked_packages']);
    }
}
