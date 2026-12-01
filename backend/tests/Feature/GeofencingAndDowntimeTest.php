<?php

namespace Tests\Feature;

use App\Models\Device;
use App\Models\DeviceAlert;
use App\Models\DeviceDowntime;
use App\Models\DeviceGeofence;
use App\Models\User;
use Carbon\Carbon;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Illuminate\Support\Facades\Http;
use Tests\TestCase;

class GeofencingAndDowntimeTest extends TestCase
{
    use RefreshDatabase;

    protected User $parent;
    protected Device $device;
    protected string $rawToken;

    protected function setUp(): void
    {
        parent::setUp();

        $this->parent = User::factory()->create([
            'email' => 'parent@example.com',
        ]);

        config([
            'services.external_alerts.email_enabled' => false,
        ]);

        $this->rawToken = 'test-device-raw-token-12345678';
        $this->device = Device::create([
            'user_id' => $this->parent->id,
            'name' => 'HP Anak Test',
            'token_hash' => hash('sha256', $this->rawToken),
            'fcm_token' => 'fcm-mock-token',
        ]);
    }

    public function test_parent_can_create_list_and_delete_geofences(): void
    {
        // 1. Create Geofence
        $res = $this->actingAs($this->parent, 'sanctum')->postJson("/api/parent/devices/{$this->device->id}/geofences", [
            'name' => 'Rumah',
            'latitude' => -6.2088,
            'longitude' => 106.8456,
            'radius_meters' => 150,
            'is_active' => true,
        ]);
        $res->assertStatus(201)
            ->assertJsonPath('name', 'Rumah')
            ->assertJsonPath('radius_meters', 150);

        $geofenceId = $res->json('id');
        $this->assertDatabaseHas('device_geofences', [
            'id' => $geofenceId,
            'name' => 'Rumah',
        ]);

        // 2. List Geofences
        $listRes = $this->actingAs($this->parent, 'sanctum')->getJson("/api/parent/devices/{$this->device->id}/geofences");
        $listRes->assertStatus(200)
            ->assertJsonCount(1);

        // 3. Delete Geofence
        $delRes = $this->actingAs($this->parent, 'sanctum')->deleteJson("/api/parent/devices/{$this->device->id}/geofences/{$geofenceId}");
        $delRes->assertStatus(200)
            ->assertJson(['status' => 'geofence_deleted']);
        $this->assertDatabaseMissing('device_geofences', ['id' => $geofenceId]);
    }

    public function test_location_inside_geofence_does_not_trigger_alert(): void
    {
        // Rumah koordinat Monas: -6.175392, 106.827153, radius 500m
        $this->device->geofences()->create([
            'name' => 'Monas',
            'latitude' => -6.175392,
            'longitude' => 106.827153,
            'radius_meters' => 500,
            'is_active' => true,
        ]);

        // Lokasi anak ~50m dari Monas: -6.175500, 106.827200
        $res = $this->withHeader('Authorization', "Bearer {$this->rawToken}")
            ->postJson('/api/device/location', [
                'latitude' => -6.175500,
                'longitude' => 106.827200,
                'accuracy' => 12.0,
            ]);

        $res->assertStatus(201)
            ->assertJson([
                'status' => 'location_recorded',
                'in_geofence' => true,
            ]);

        $this->assertDatabaseCount('device_alerts', 0);
    }

    public function test_location_outside_geofence_triggers_breach_alert_and_notifications(): void
    {
        Http::fake();

        // Geofence: Monas Jakarta (-6.175392, 106.827153), radius 200m
        $this->device->geofences()->create([
            'name' => 'Monas',
            'latitude' => -6.175392,
            'longitude' => 106.827153,
            'radius_meters' => 200,
            'is_active' => true,
        ]);

        // Lokasi anak: Bundaran HI (~2.5 km jauhnya): -6.195000, 106.823000
        $res = $this->withHeader('Authorization', "Bearer {$this->rawToken}")
            ->postJson('/api/device/location', [
                'latitude' => -6.195000,
                'longitude' => 106.823000,
                'accuracy' => 15.0,
            ]);

        $res->assertStatus(201)
            ->assertJson([
                'status' => 'location_recorded',
                'in_geofence' => false,
            ]);

        // Verifikasi alert tersimpan
        $this->assertDatabaseHas('device_alerts', [
            'device_id' => $this->device->id,
            'type' => 'geofence_breach',
        ]);

        $alert = DeviceAlert::where('device_id', $this->device->id)->where('type', 'geofence_breach')->first();
        $this->assertNotNull($alert);
        $this->assertStringContainsString('Monas', $alert->message);

        // Verifikasi database notification Filament tersimpan untuk user orang tua
        $this->assertDatabaseHas('notifications', [
            'notifiable_id' => $this->parent->id,
        ]);
    }

    public function test_geofence_alert_throttling_prevents_duplicate_spam(): void
    {
        $this->device->geofences()->create([
            'name' => 'Rumah',
            'latitude' => -6.2000,
            'longitude' => 106.8000,
            'radius_meters' => 100,
            'is_active' => true,
        ]);

        // Alert pertama di luar radius
        $this->withHeader('Authorization', "Bearer {$this->rawToken}")
            ->postJson('/api/device/location', [
                'latitude' => -6.3000,
                'longitude' => 106.9000,
            ]);
        $this->assertDatabaseCount('device_alerts', 1);

        // Laporan berikutnya 10 menit kemudian (masih dalam jendela throttling 30m)
        $this->withHeader('Authorization', "Bearer {$this->rawToken}")
            ->postJson('/api/device/location', [
                'latitude' => -6.3010,
                'longitude' => 106.9010,
            ]);

        // Tetap hanya 1 alert, tidak bertambah
        $this->assertDatabaseCount('device_alerts', 1);
    }

    public function test_parent_can_create_list_and_delete_downtimes(): void
    {
        $res = $this->actingAs($this->parent, 'sanctum')->postJson("/api/parent/devices/{$this->device->id}/downtimes", [
            'name' => 'Jam Tidur',
            'start_time' => '21:30',
            'end_time' => '05:30',
            'days_of_week' => [1, 2, 3, 4, 5],
            'blocked_packages' => ['com.google.android.youtube', 'com.zhiliaoapp.musically'],
            'is_active' => true,
        ]);

        $res->assertStatus(201)
            ->assertJsonPath('name', 'Jam Tidur')
            ->assertJsonPath('start_time', '21:30')
            ->assertJsonPath('end_time', '05:30');

        $downtimeId = $res->json('id');
        $this->assertDatabaseHas('device_downtimes', [
            'id' => $downtimeId,
            'name' => 'Jam Tidur',
        ]);

        // List
        $listRes = $this->actingAs($this->parent, 'sanctum')->getJson("/api/parent/devices/{$this->device->id}/downtimes");
        $listRes->assertStatus(200)
            ->assertJsonCount(1);

        // Delete
        $delRes = $this->actingAs($this->parent, 'sanctum')->deleteJson("/api/parent/devices/{$this->device->id}/downtimes/{$downtimeId}");
        $delRes->assertStatus(200)
            ->assertJson(['status' => 'downtime_deleted']);
        $this->assertDatabaseMissing('device_downtimes', ['id' => $downtimeId]);
    }

    public function test_device_can_fetch_active_geofences_and_downtimes(): void
    {
        $this->device->geofences()->create([
            'name' => 'Sekolah',
            'latitude' => -6.2100,
            'longitude' => 106.8500,
            'radius_meters' => 300,
            'is_active' => true,
        ]);

        $this->device->downtimes()->create([
            'name' => 'Jam Belajar Siang',
            'start_time' => '13:00',
            'end_time' => '15:00',
            'days_of_week' => [1, 2, 3, 4, 5],
            'blocked_packages' => ['com.roblox.client'],
            'is_active' => true,
        ]);

        // Geofences endpoint
        $gfRes = $this->withHeader('Authorization', "Bearer {$this->rawToken}")
            ->getJson('/api/device/geofences');
        $gfRes->assertStatus(200)
            ->assertJsonCount(1, 'geofences')
            ->assertJsonPath('geofences.0.name', 'Sekolah');

        // Downtimes endpoint
        $dtRes = $this->withHeader('Authorization', "Bearer {$this->rawToken}")
            ->getJson('/api/device/downtimes');
        $dtRes->assertStatus(200)
            ->assertJsonCount(1, 'downtimes')
            ->assertJsonPath('downtimes.0.name', 'Jam Belajar Siang');
    }

    public function test_downtime_active_window_evaluation(): void
    {
        // 1. Same-day interval: 14:00 - 16:00
        $downtimeSameDay = new DeviceDowntime([
            'start_time' => '14:00',
            'end_time' => '16:00',
            'days_of_week' => [1, 2, 3, 4, 5], // Senin - Jumat
            'is_active' => true,
        ]);

        // Jam 15:00 hari Rabu (dayOfWeekIso = 3) -> Aktif
        $wednesday15 = Carbon::create(2026, 11, 4, 15, 0, 0); // Rabu
        $this->assertTrue($downtimeSameDay->isCurrentlyActive($wednesday15));

        // Jam 17:00 hari Rabu -> Tidak aktif
        $wednesday17 = Carbon::create(2026, 11, 4, 17, 0, 0);
        $this->assertFalse($downtimeSameDay->isCurrentlyActive($wednesday17));

        // Jam 15:00 hari Minggu (dayOfWeekIso = 7) -> Tidak aktif karena filter hari
        $sunday15 = Carbon::create(2026, 11, 8, 15, 0, 0);
        $this->assertFalse($downtimeSameDay->isCurrentlyActive($sunday15));

        // 2. Overnight interval: 21:00 - 06:00
        $downtimeOvernight = new DeviceDowntime([
            'start_time' => '21:00',
            'end_time' => '06:00',
            'days_of_week' => [1, 2, 3, 4, 5, 6, 7],
            'is_active' => true,
        ]);

        // Jam 22:30 malam -> Aktif
        $nightTime = Carbon::create(2026, 11, 4, 22, 30, 0);
        $this->assertTrue($downtimeOvernight->isCurrentlyActive($nightTime));

        // Jam 04:15 dini hari -> Aktif
        $dawnTime = Carbon::create(2026, 11, 5, 4, 15, 0);
        $this->assertTrue($downtimeOvernight->isCurrentlyActive($dawnTime));

        // Jam 12:00 siang -> Tidak aktif
        $noonTime = Carbon::create(2026, 11, 5, 12, 0, 0);
        $this->assertFalse($downtimeOvernight->isCurrentlyActive($noonTime));
    }
}
