<?php

namespace Tests\Feature;

use App\Mail\PinLockoutAlertMail;
use App\Models\Device;
use App\Models\User;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Illuminate\Support\Facades\Http;
use Illuminate\Support\Facades\Mail;
use Laravel\Sanctum\Sanctum;
use Tests\TestCase;

class UnpairAndTamperDetectionTest extends TestCase
{
    use RefreshDatabase;

    public function test_parent_can_unpair_device(): void
    {
        Http::fake([
            'https://fcm.googleapis.com/*' => Http::response(['name' => 'projects/test/messages/msg_123'], 200),
        ]);

        $user = User::factory()->create();
        Sanctum::actingAs($user);

        $plainToken = 'original-token-12345';
        $device = Device::create([
            'user_id' => $user->id,
            'name' => 'HP Anak Test',
            'token_hash' => hash('sha256', $plainToken),
            'fcm_token' => 'fcm-child-token',
        ]);

        $response = $this->postJson("/api/parent/devices/{$device->id}/unpair");

        $response->assertStatus(200)
            ->assertJson([
                'status' => 'unpaired',
            ]);

        $device->refresh();
        $this->assertNotNull($device->unpaired_at);
        $this->assertNull($device->fcm_token);
        $this->assertNotEquals(hash('sha256', $plainToken), $device->token_hash);

        // Alert unpair_completed tercatat
        $this->assertDatabaseHas('device_alerts', [
            'device_id' => $device->id,
            'type' => 'unpair_completed',
        ]);

        // Perangkat tidak bisa lagi mengakses endpoint device dengan token lama
        $alertResponse = $this->withToken($plainToken)->postJson('/api/device/alert', [
            'type' => 'test',
            'message' => 'Should fail',
        ]);
        $alertResponse->assertStatus(401);
    }

    public function test_other_user_cannot_unpair_device(): void
    {
        $owner = User::factory()->create();
        $stranger = User::factory()->create();
        Sanctum::actingAs($stranger);

        $device = Device::create([
            'user_id' => $owner->id,
            'name' => 'HP Anak Owner',
            'token_hash' => hash('sha256', 'some-token'),
        ]);

        $response = $this->postJson("/api/parent/devices/{$device->id}/unpair");
        $response->assertStatus(403);
    }

    public function test_tamper_detected_alert_dispatches_external_notification(): void
    {
        Mail::fake();
        Http::fake();

        config([
            'services.external_alerts.email_enabled' => true,
        ]);

        $user = User::factory()->create([
            'email' => 'ortu-tamper@example.com',
        ]);

        $rawToken = 'token-anak-tamper';
        $device = Device::create([
            'name' => 'HP Anak Tamper',
            'user_id' => $user->id,
            'token_hash' => hash('sha256', $rawToken),
        ]);

        $response = $this->withToken($rawToken)->postJson('/api/device/alert', [
            'type' => 'tamper_detected',
            'message' => 'Penggunaan lokasi tiruan (Mock Location / Fake GPS) terdeteksi.',
            'details' => ['violation' => 'mock_location'],
        ]);

        $response->assertStatus(201)
            ->assertJson(['status' => 'alert_logged']);

        // Pastikan email darurat dikirim
        Mail::assertSent(PinLockoutAlertMail::class, function ($mail) use ($user) {
            return $mail->hasTo($user->email) &&
                $mail->alert->type === 'tamper_detected';
        });

        Http::assertNothingSent();
    }

    public function test_repairing_resets_unpaired_status(): void
    {
        $user = User::factory()->create();
        $token = 'new-pairing-token-abc';

        $device = Device::create([
            'user_id' => $user->id,
            'name' => 'HP Anak Reset',
            'token_hash' => hash('sha256', $token),
            'unpaired_at' => now()->subDay(),
        ]);

        $this->assertNotNull($device->unpaired_at);

        // Device memanggil pair endpoint
        $response = $this->withToken($token)->postJson('/api/device/pair', [
            'fcm_token' => 'new-fcm-token',
        ]);

        $response->assertStatus(200)
            ->assertJson(['status' => 'paired']);

        $device->refresh();
        $this->assertNull($device->unpaired_at);
        $this->assertEquals('new-fcm-token', $device->fcm_token);
    }
}

