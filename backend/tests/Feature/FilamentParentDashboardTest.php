<?php

namespace Tests\Feature;

use App\Filament\Resources\Devices\DeviceResource;
use App\Filament\Resources\Devices\Pages\CreateDevice;
use App\Filament\Resources\Devices\Pages\DeviceAdvancedSettings;
use App\Filament\Resources\Devices\Pages\ListDevices;
use App\Filament\Resources\Devices\Pages\ManageDowntimes;
use App\Filament\Resources\Devices\Pages\ManageGeofences;
use App\Filament\Resources\Devices\Pages\ManageLockedApps;
use App\Filament\Resources\Devices\Pages\ManageTimeLimits;
use App\Filament\Resources\Devices\Pages\ViewDevice;
use App\Models\Device;
use App\Models\DeviceAlert;
use App\Models\DeviceLocation;
use App\Models\DeviceTimeLimit;
use App\Models\User;
use App\Services\FcmService;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Illuminate\Support\Facades\Http;
use Livewire\Livewire;
use Tests\TestCase;

class FilamentParentDashboardTest extends TestCase
{
    use RefreshDatabase;

    public function test_guest_is_redirected_to_login(): void
    {
        $response = $this->get('/admin');
        $response->assertRedirect('/admin/login');
    }

    public function test_authenticated_parent_can_access_admin_dashboard(): void
    {
        $parent = User::factory()->create([
            'web_pin_hash' => \Illuminate\Support\Facades\Hash::make('1234567'),
        ]);

        $response = $this->actingAs($parent)
            ->withSession(['pg_pin_verified' => true])
            ->get('/admin');
        $response->assertSuccessful();
    }

    public function test_parent_can_access_device_resource_and_only_sees_own_devices(): void
    {
        $parent = User::factory()->create();
        $otherParent = User::factory()->create();

        $ownDevice = Device::create([
            'user_id' => $parent->id,
            'name' => 'HP Anak Sendiri',
            'token_hash' => hash('sha256', 'own-token'),
            'dns_mode' => 'specified',
            'dns_host' => 'family.cloudflare-dns.com',
            'last_seen_at' => now(),
        ]);

        $otherDevice = Device::create([
            'user_id' => $otherParent->id,
            'name' => 'HP Anak Tetangga',
            'token_hash' => hash('sha256', 'other-token'),
        ]);

        Livewire::actingAs($parent)
            ->test(ListDevices::class)
            ->assertCanSeeTableRecords([$ownDevice])
            ->assertCanNotSeeTableRecords([$otherDevice]);
    }

    public function test_parent_can_view_device_details_including_location_and_dns(): void
    {
        $parent = User::factory()->create();
        $device = Device::create([
            'user_id' => $parent->id,
            'name' => 'HP Kakak',
            'token_hash' => hash('sha256', 'device-tok'),
            'dns_mode' => 'specified',
            'dns_host' => 'family.cloudflare-dns.com',
            'locked_packages' => ['com.game.test'],
        ]);

        DeviceLocation::create([
            'device_id' => $device->id,
            'latitude' => -6.2088,
            'longitude' => 106.8456,
            'accuracy' => 12.5,
            'recorded_at' => now(),
        ]);

        DeviceAlert::create([
            'device_id' => $device->id,
            'type' => 'pin_lockout',
            'message' => '5x percobaan PIN salah terdeteksi',
        ]);

        DeviceTimeLimit::create([
            'device_id' => $device->id,
            'package_name' => 'com.youtube.test',
            'daily_limit_minutes' => 45,
            'is_active' => true,
        ]);

        Livewire::actingAs($parent)
            ->test(ViewDevice::class, ['record' => $device->getKey()])
            ->assertSuccessful()
            ->assertSee('HP Kakak')
            ->assertSee('Filter web')
            ->assertSee('Aktif')
            ->assertSee('-6.2088')
            ->assertSee('106.8456');

        Livewire::actingAs($parent)
            ->test(DeviceAdvancedSettings::class, ['record' => $device->getKey()])
            ->assertSuccessful()
            ->assertSee('family.cloudflare-dns.com');
    }

    public function test_create_device_via_filament_generates_token_hash_and_binds_user(): void
    {
        $parent = User::factory()->create();

        Livewire::actingAs($parent)
            ->test(CreateDevice::class)
            ->fillForm([
                'name' => 'HP Adik Baru',
                'dns_mode' => 'specified',
                'dns_host' => 'family.cloudflare-dns.com',
            ])
            ->call('create')
            ->assertHasNoFormErrors();

        $this->assertDatabaseHas('devices', [
            'user_id' => $parent->id,
            'name' => 'HP Adik Baru',
            'dns_mode' => 'specified',
            'dns_host' => 'family.cloudflare-dns.com',
        ]);

        $created = Device::where('name', 'HP Adik Baru')->first();
        $this->assertNotNull($created->token_hash);
        $this->assertEquals(64, strlen($created->token_hash));
    }

    public function test_fcm_service_dispatches_remote_commands_properly(): void
    {
        Http::fake([
            'https://fcm.googleapis.com/*' => Http::response(['name' => 'projects/p/messages/123'], 200),
        ]);

        $parent = User::factory()->create();
        $device = Device::create([
            'user_id' => $parent->id,
            'name' => 'HP Anak',
            'token_hash' => hash('sha256', 'tok'),
            'fcm_token' => 'fcm-valid-token-123',
        ]);

        $fcm = new FcmService();

        // 1. Lock Device
        $resLock = $fcm->lockDevice($device);
        $this->assertTrue($resLock);

        // 2. Locate Now
        $resLocate = $fcm->locateNow($device);
        $this->assertTrue($resLocate);

        // 3. Set DNS Filter
        $resDns = $fcm->setDns($device, 'specified', 'family.cloudflare-dns.com');
        $this->assertTrue($resDns);
        $device->refresh();
        $this->assertEquals('specified', $device->dns_mode);
        $this->assertEquals('family.cloudflare-dns.com', $device->dns_host);

        // 4. Lock App
        $resApp = $fcm->lockApp($device, 'com.game.addict');
        $this->assertTrue($resApp);
        $device->refresh();
        $this->assertContains('com.game.addict', $device->locked_packages);

        // 5. Unlock App
        $resUnlock = $fcm->unlockApp($device, 'com.game.addict');
        $this->assertTrue($resUnlock);
        $device->refresh();
        $this->assertNotContains('com.game.addict', $device->locked_packages);

        Http::assertSentCount(5);
    }

    public function test_device_can_upload_installed_apps_and_poll_queued_commands(): void
    {
        $parent = User::factory()->create();
        $rawToken = 'device-secret-token-123';
        $device = Device::create([
            'user_id' => $parent->id,
            'name' => 'HP Anak',
            'token_hash' => hash('sha256', $rawToken),
        ]);

        // Upload installed apps
        $this->withToken($rawToken)
            ->postJson('/api/device/installed-apps', [
                'apps' => [
                    ['package' => 'com.google.android.youtube', 'name' => 'YouTube'],
                    ['package' => 'com.whatsapp', 'name' => 'WhatsApp'],
                ],
            ])
            ->assertNoContent();

        $device->refresh();
        $this->assertEquals([
            'com.google.android.youtube' => 'YouTube (com.google.android.youtube)',
            'com.whatsapp' => 'WhatsApp (com.whatsapp)',
        ], $device->installedAppOptions());

        // Queue command via FcmService even without fcm_token
        $fcm = new FcmService();
        $this->assertTrue($fcm->lockDevice($device));
        $this->assertEquals('queue', $fcm->lastDeliveryChannel());

        // Device polls pending commands
        $res = $this->withToken($rawToken)
            ->getJson('/api/device/commands')
            ->assertOk()
            ->json('commands');

        $this->assertCount(1, $res);
        $this->assertEquals('lock_device', $res[0]['cmd']);

        // Device acknowledges command
        $this->withToken($rawToken)
            ->postJson("/api/device/commands/{$res[0]['id']}/ack")
            ->assertNoContent();

        $this->assertCount(0, $this->withToken($rawToken)->getJson('/api/device/commands')->json('commands'));
    }

    public function test_parent_can_trigger_remote_actions_from_table(): void
    {
        Http::fake([
            'https://fcm.googleapis.com/*' => Http::response(['name' => 'projects/p/messages/ok'], 200),
        ]);

        $parent = User::factory()->create();
        $device = Device::create([
            'user_id' => $parent->id,
            'name' => 'HP Uji Kontrol',
            'token_hash' => hash('sha256', 'test-tok'),
            'fcm_token' => 'fcm-token-table-test',
        ]);

        // 1. Header Actions on ViewDevice: lock_device, locate_now, sync_rules
        Livewire::actingAs($parent)
            ->test(ViewDevice::class, ['record' => $device->getKey()])
            ->callAction('lock_device')
            ->assertHasNoActionErrors()
            ->callAction('locate_now')
            ->assertHasNoActionErrors()
            ->callAction('sync_rules')
            ->assertHasNoActionErrors();

        // 2. Advanced Settings: DNS
        Livewire::actingAs($parent)
            ->test(DeviceAdvancedSettings::class, ['record' => $device->getKey()])
            ->set('dnsPreset', 'family-filter-dns.cleanbrowsing.org')
            ->call('saveSettings')
            ->assertHasNoErrors();

        $device->refresh();
        $this->assertEquals('specified', $device->dns_mode);
        $this->assertEquals('family-filter-dns.cleanbrowsing.org', $device->dns_host);

        // 3. Rule Page: ManageTimeLimits
        Livewire::actingAs($parent)
            ->test(ManageTimeLimits::class, ['record' => $device->getKey()])
            ->set('packageName', 'com.tiktok.app')
            ->set('presetMinutes', 30)
            ->call('saveLimit')
            ->assertHasNoErrors();

        $this->assertDatabaseHas('device_time_limits', [
            'device_id' => $device->id,
            'package_name' => 'com.tiktok.app',
            'daily_limit_minutes' => 30,
        ]);

        // 4. Rule Page: ManageDowntimes (multi-hari & multiple jadwal per hari)
        Livewire::actingAs($parent)
            ->test(ManageDowntimes::class, ['record' => $device->getKey()])
            ->set('name', 'Sekolah')
            ->set('startTime', '08:00')
            ->set('endTime', '15:00')
            ->set('selectedDays', [1, 2, 3, 4, 5])
            ->call('saveDowntime')
            ->assertHasNoErrors()
            ->set('name', 'Les')
            ->set('startTime', '16:00')
            ->set('endTime', '19:30')
            ->set('selectedDays', [2])
            ->call('saveDowntime')
            ->assertHasNoErrors();

        $this->assertDatabaseHas('device_downtimes', [
            'device_id' => $device->id,
            'name' => 'Sekolah',
        ]);
        $this->assertDatabaseHas('device_downtimes', [
            'device_id' => $device->id,
            'name' => 'Les',
        ]);

        // 5. Rule Page: ManageLockedApps
        Livewire::actingAs($parent)
            ->test(ManageLockedApps::class, ['record' => $device->getKey()])
            ->set('packageToLock', 'com.game.test')
            ->call('lockSelectedApp')
            ->assertHasNoErrors();

        $device->refresh();
        $this->assertContains('com.game.test', $device->locked_packages);

        // 6. Rule Page: ManageGeofences
        Livewire::actingAs($parent)
            ->test(ManageGeofences::class, ['record' => $device->getKey()])
            ->set('name', 'Rumah')
            ->set('latitude', '-6.2088')
            ->set('longitude', '106.8456')
            ->set('radiusPreset', 200)
            ->call('saveGeofence')
            ->assertHasNoErrors();

        $this->assertDatabaseHas('device_geofences', [
            'device_id' => $device->id,
            'name' => 'Rumah',
            'radius_meters' => 200,
        ]);
    }
}
