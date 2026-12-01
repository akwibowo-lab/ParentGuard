<?php

namespace Tests\Feature;

use App\Mail\WeeklyDigestMail;
use App\Models\Device;
use App\Models\DeviceAlert;
use App\Models\DeviceLocation;
use App\Models\UsageReport;
use App\Models\User;
use App\Services\WeeklyDigestService;
use Carbon\Carbon;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Illuminate\Support\Facades\Artisan;
use Illuminate\Support\Facades\Mail;
use Tests\TestCase;

class WeeklyDigestTest extends TestCase
{
    use RefreshDatabase;

    public function test_weekly_digest_command_sends_email_to_parents(): void
    {
        Mail::fake();

        $user = User::factory()->create([
            'name' => 'Budi Santoso',
            'email' => 'budi@example.com',
        ]);

        $device = Device::factory()->create([
            'user_id' => $user->id,
            'name' => 'HP Anak Budi',
            'battery_level' => 78,
            'is_charging' => true,
        ]);

        // Tambah usage report dalam 7 hari terakhir
        UsageReport::create([
            'device_id' => $device->id,
            'period_start' => now()->subDays(2),
            'period_end' => now()->subDays(2)->addHours(4),
            'apps' => [
                ['package' => 'com.google.android.youtube', 'seconds' => 3600],
                ['package' => 'com.whatsapp', 'seconds' => 1200],
            ],
        ]);

        UsageReport::create([
            'device_id' => $device->id,
            'period_start' => now()->subDays(1),
            'period_end' => now()->subDays(1)->addHours(2),
            'apps' => [
                ['package' => 'com.google.android.youtube', 'seconds' => 1800],
                ['package' => 'com.mobile.legends', 'seconds' => 2400],
            ],
        ]);

        // Tambah alert dalam 7 hari terakhir
        DeviceAlert::create([
            'device_id' => $device->id,
            'type' => 'pin_lockout',
            'message' => 'PIN salah 3 kali berturut-turut',
            'details' => ['attempts' => 3],
            'created_at' => now()->subDays(3),
        ]);

        DeviceAlert::create([
            'device_id' => $device->id,
            'type' => 'geofence_breach',
            'message' => 'Keluar dari zona aman Rumah',
            'details' => ['geofence' => 'Rumah'],
            'created_at' => now()->subDays(1),
        ]);

        // Tambah riwayat lokasi
        DeviceLocation::create([
            'device_id' => $device->id,
            'latitude' => -6.2088,
            'longitude' => 106.8456,
            'accuracy' => 15.0,
            'provider' => 'gps',
            'recorded_at' => now()->subHours(2),
        ]);

        $exitCode = Artisan::call('parentguard:send-weekly-digest');
        $this->assertEquals(0, $exitCode);

        Mail::assertSent(WeeklyDigestMail::class, function (WeeklyDigestMail $mail) use ($user, $device) {
            $hasRecipient = $mail->hasTo($user->email);
            $digest = $mail->digest;

            $this->assertEquals($user->id, $digest['user']->id);
            $this->assertCount(1, $digest['devices']);

            $devData = $digest['devices'][0];
            $this->assertEquals($device->id, $devData['id']);
            $this->assertEquals(78, $devData['battery_level']);
            $this->assertTrue($devData['is_charging']);

            // Total detik Youtube: 3600 + 1800 = 5400 (1 jam 30 mnt)
            // Mobile legends: 2400 (40 mnt)
            // Whatsapp: 1200 (20 mnt)
            // Total: 9000 (2 jam 30 mnt)
            $this->assertEquals(9000, $devData['total_screen_time_seconds']);
            $this->assertEquals('2 jam 30 mnt', $devData['total_screen_time_formatted']);
            $this->assertCount(3, $devData['top_apps']);
            $this->assertEquals('com.google.android.youtube', $devData['top_apps'][0]['package']);
            $this->assertEquals(5400, $devData['top_apps'][0]['seconds']);

            // Alert counts
            $this->assertEquals(2, $devData['alert_counts']['total']);
            $this->assertEquals(1, $devData['alert_counts']['pin_lockout']);
            $this->assertEquals(1, $devData['alert_counts']['geofence_breach']);
            $this->assertEquals(0, $devData['alert_counts']['low_battery']);

            // Location
            $this->assertNotNull($devData['last_location']);
            $this->assertEquals(-6.2088, $devData['last_location']['latitude']);

            // Render view testing
            $rendered = $mail->render();
            $this->assertStringContainsString('HP Anak Budi', $rendered);
            $this->assertStringContainsString('com.google.android.youtube', $rendered);
            $this->assertStringContainsString('Budi Santoso', $rendered);
            $this->assertStringContainsString('78%', $rendered);

            return $hasRecipient;
        });
    }

    public function test_weekly_digest_can_target_specific_user(): void
    {
        Mail::fake();

        $user1 = User::factory()->create(['email' => 'user1@example.com']);
        $device1 = Device::factory()->create(['user_id' => $user1->id]);

        $user2 = User::factory()->create(['email' => 'user2@example.com']);
        $device2 = Device::factory()->create(['user_id' => $user2->id]);

        $exitCode = Artisan::call('parentguard:send-weekly-digest', [
            '--user' => $user1->id,
        ]);

        $this->assertEquals(0, $exitCode);

        Mail::assertSent(WeeklyDigestMail::class, function ($mail) use ($user1) {
            return $mail->hasTo($user1->email);
        });

        Mail::assertNotSent(WeeklyDigestMail::class, function ($mail) use ($user2) {
            return $mail->hasTo($user2->email);
        });
    }

    public function test_service_skips_users_without_devices(): void
    {
        Mail::fake();

        $userNoDevice = User::factory()->create(['email' => 'nodevice@example.com']);

        $service = new WeeklyDigestService();
        $stats = $service->sendWeeklyDigests($userNoDevice->id);

        $this->assertEquals(0, $stats['sent']);
        $this->assertEquals(1, $stats['skipped']);

        Mail::assertNothingSent();
    }

    public function test_aggregate_device_metrics_handles_device_without_reports(): void
    {
        $user = User::factory()->create();
        $device = Device::factory()->create(['user_id' => $user->id]);

        $service = new WeeklyDigestService();
        $metrics = $service->aggregateDeviceMetrics($device, now()->subDays(7), now());

        $this->assertEquals(0, $metrics['total_screen_time_seconds']);
        $this->assertEquals('0 dtk', $metrics['total_screen_time_formatted']);
        $this->assertEmpty($metrics['top_apps']);
        $this->assertEquals(0, $metrics['alert_counts']['total']);
        $this->assertNull($metrics['last_location']);
    }
}

