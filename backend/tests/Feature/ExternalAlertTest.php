<?php

namespace Tests\Feature;

use App\Mail\PinLockoutAlertMail;
use App\Models\Device;
use App\Models\User;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Illuminate\Support\Facades\Http;
use Illuminate\Support\Facades\Mail;
use Tests\TestCase;

class ExternalAlertTest extends TestCase
{
    use RefreshDatabase;

    public function test_pin_lockout_dispatches_email_notification(): void
    {
        Mail::fake();
        Http::fake();

        config([
            'services.external_alerts.email_enabled' => true,
        ]);

        $user = User::factory()->create([
            'email' => 'orangtua@example.com',
        ]);

        $rawToken = 'device-secret-token-xyz';
        $device = Device::create([
            'name' => 'HP Anak Budi',
            'user_id' => $user->id,
            'token_hash' => hash('sha256', $rawToken),
        ]);

        $response = $this->withToken($rawToken)->postJson('/api/device/alert', [
            'type' => 'pin_lockout',
            'message' => 'PIN salah 5x berturut-turut. HP terkunci 30 detik.',
            'details' => ['attempts' => 5],
        ]);

        $response->assertStatus(201)
            ->assertJson(['status' => 'alert_logged']);

        // Assert Email dikirim
        Mail::assertSent(PinLockoutAlertMail::class, function ($mail) use ($user) {
            return $mail->hasTo($user->email);
        });

        Http::assertNothingSent();
    }

    public function test_external_alerts_gracefully_skipped_when_disabled(): void
    {
        Mail::fake();
        Http::fake();

        config([
            'services.external_alerts.email_enabled' => false,
        ]);

        $user = User::factory()->create(['email' => 'parent@example.com']);
        $rawToken = 'tok-disabled';
        $device = Device::create([
            'name' => 'HP Anak',
            'user_id' => $user->id,
            'token_hash' => hash('sha256', $rawToken),
        ]);

        $response = $this->withToken($rawToken)->postJson('/api/device/alert', [
            'type' => 'pin_lockout',
            'message' => 'PIN lockout.',
        ]);

        $response->assertStatus(201);
        Mail::assertNothingSent();
        Http::assertNothingSent();
    }

    public function test_non_lockout_alert_does_not_trigger_external_alert(): void
    {
        Mail::fake();
        Http::fake();

        config([
            'services.external_alerts.email_enabled' => true,
        ]);

        $user = User::factory()->create();
        $rawToken = 'tok-info';
        $device = Device::create([
            'name' => 'HP Anak',
            'user_id' => $user->id,
            'token_hash' => hash('sha256', $rawToken),
        ]);

        $response = $this->withToken($rawToken)->postJson('/api/device/alert', [
            'type' => 'low_battery',
            'message' => 'Baterai tersisa 10%.',
        ]);

        $response->assertStatus(201);
        Mail::assertNothingSent();
        Http::assertNothingSent();
    }

    public function test_alert_mail_uses_dynamic_subject_and_body_per_alert_type(): void
    {
        $user = User::factory()->create(['email' => 'parent@example.com']);
        $device = Device::create([
            'name' => 'Tablet Adik',
            'user_id' => $user->id,
            'token_hash' => hash('sha256', 'tok-subj'),
        ]);

        $geoAlert = $device->alerts()->create([
            'type' => 'geofence_breach',
            'message' => 'HP Anak di luar perimeter zona aman!',
        ]);
        $geoMail = new PinLockoutAlertMail($geoAlert);
        $this->assertSame('[ParentGuard] Keluar Zona Aman: Tablet Adik', $geoMail->envelope()->subject);
        $geoHtml = $geoMail->render();
        $this->assertStringContainsString('Peringatan Zona Aman', $geoHtml);
        $this->assertStringNotContainsString('PIN Lockout', $geoHtml);

        $batteryAlert = $device->alerts()->create([
            'type' => 'low_battery',
            'message' => 'Baterai HP anak kritis (10%).',
        ]);
        $batteryMail = new PinLockoutAlertMail($batteryAlert);
        $this->assertSame('[ParentGuard] Baterai HP Kritis: Tablet Adik', $batteryMail->envelope()->subject);
        $batteryHtml = $batteryMail->render();
        $this->assertStringContainsString('Peringatan Baterai Kritis', $batteryHtml);
        $this->assertStringNotContainsString('PIN Lockout', $batteryHtml);
    }
}

