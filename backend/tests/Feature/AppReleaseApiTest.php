<?php

namespace Tests\Feature;

use App\Mail\AppUpdateAvailableMail;
use App\Models\AppRelease;
use App\Models\Device;
use App\Models\User;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Illuminate\Http\UploadedFile;
use Illuminate\Support\Facades\Mail;
use Illuminate\Support\Facades\Storage;
use Tests\TestCase;

class AppReleaseApiTest extends TestCase
{
    use RefreshDatabase;

    private function createDevice(): array
    {
        $user = User::factory()->create();
        $token = 'device-token-ota-123';
        $device = Device::create([
            'user_id' => $user->id,
            'name' => 'HP Anak',
            'token_hash' => hash('sha256', $token),
        ]);

        return [$device, $token];
    }

    public function test_latest_returns_unavailable_when_no_release_exists(): void
    {
        [, $token] = $this->createDevice();

        $this->withHeader('Authorization', 'Bearer ' . $token)
            ->getJson('/api/device/app/latest')
            ->assertOk()
            ->assertJson([
                'available' => false,
                'latest' => null,
            ]);
    }

    public function test_latest_returns_highest_version_for_channel_and_updates_current_version(): void
    {
        Storage::fake('local');
        [$device, $token] = $this->createDevice();

        AppRelease::create([
            'version_code' => 2,
            'version_name' => '1.0.1',
            'sha256' => str_repeat('a', 64),
            'size' => 1024,
            'file_path' => 'app-releases/v1.0.1.apk',
            'channel' => 'stable',
            'mandatory' => false,
        ]);
        $latest = AppRelease::create([
            'version_code' => 5,
            'version_name' => '1.1.0',
            'sha256' => str_repeat('b', 64),
            'size' => 2048,
            'file_path' => 'app-releases/v1.1.0.apk',
            'notes' => 'Perbaikan stabilitas',
            'channel' => 'stable',
            'mandatory' => true,
        ]);
        AppRelease::create([
            'version_code' => 9,
            'version_name' => '1.2.0-beta',
            'sha256' => str_repeat('c', 64),
            'size' => 3072,
            'file_path' => 'app-releases/v1.2.0-beta.apk',
            'channel' => 'beta',
            'mandatory' => false,
        ]);

        $this->withHeader('Authorization', 'Bearer ' . $token)
            ->getJson('/api/device/app/latest?channel=stable&current_version_code=1&current_version_name=1.0')
            ->assertOk()
            ->assertJson([
                'available' => true,
                'id' => $latest->id,
                'version_code' => 5,
                'version_name' => '1.1.0',
                'sha256' => str_repeat('b', 64),
                'mandatory' => true,
                'notes' => 'Perbaikan stabilitas',
            ]);

        $device->refresh();
        $this->assertSame(1, $device->app_version_code);
        $this->assertSame('1.0', $device->app_version_name);
    }

    public function test_device_can_download_apk_and_report_ota_status(): void
    {
        Storage::fake('local');
        Storage::disk('local')->put('app-releases/test.apk', 'dummy-apk-bytes');
        [$device, $token] = $this->createDevice();

        $release = AppRelease::create([
            'version_code' => 3,
            'version_name' => '1.0.2',
            'sha256' => hash('sha256', 'dummy-apk-bytes'),
            'size' => 15,
            'file_path' => 'app-releases/test.apk',
            'channel' => 'stable',
        ]);

        $this->withHeader('Authorization', 'Bearer ' . $token)
            ->get('/api/device/app/download/' . $release->id)
            ->assertOk();

        $this->withHeader('Authorization', 'Bearer ' . $token)
            ->postJson('/api/device/app/status', [
                'status' => 'installed',
                'version_code' => 3,
                'version_name' => '1.0.2',
                'message' => 'Berhasil diperbarui',
            ])
            ->assertNoContent();

        $device->refresh();
        $this->assertSame('installed', $device->ota_status);
        $this->assertSame(3, $device->app_version_code);
        $this->assertSame('1.0.2', $device->app_version_name);
    }

    public function test_deploy_endpoint_validates_token_and_sha256(): void
    {
        Storage::fake('local');
        config(['services.deploy.token' => 'secret-deploy-token']);

        $file = UploadedFile::fake()->createWithContent('app-release.apk', 'apk-content-123');
        $sha = hash('sha256', 'apk-content-123');

        $this->withHeader('X-Deploy-Token', 'wrong')
            ->postJson('/api/deploy/app-release', [
                'apk' => $file,
                'version_code' => 2,
                'version_name' => '1.0.1',
            ])
            ->assertForbidden();

        $this->withHeader('X-Deploy-Token', 'secret-deploy-token')
            ->post('/api/deploy/app-release', [
                'apk' => $file,
                'version_code' => 2,
                'version_name' => '1.0.1',
                'sha256' => $sha,
                'channel' => 'stable',
            ])
            ->assertCreated()
            ->assertJson([
                'version_code' => 2,
                'version_name' => '1.0.1',
                'sha256' => $sha,
            ]);
    }

    public function test_manage_app_updates_push_check_update_queues_command(): void
    {
        $user = User::factory()->create(['email_verified_at' => now()]);
        $device = Device::create([
            'user_id' => $user->id,
            'name' => 'HP Anak',
            'token_hash' => hash('sha256', 'tok-ota-ui'),
            'app_version_code' => 1,
        ]);
        AppRelease::create([
            'app_type' => 'child',
            'version_code' => 2,
            'version_name' => '1.0.1',
            'sha256' => str_repeat('a', 64),
            'size' => 1024,
            'file_path' => 'app-releases/test.apk',
            'channel' => 'stable',
        ]);

        $this->actingAs($user);

        \Livewire\Livewire::test(\App\Filament\Pages\ManageAppUpdates::class)
            ->call('checkUpdatesForActiveTab')
            ->call('installUpdatesForActiveTab');

        $this->assertDatabaseHas('device_commands', [
            'device_id' => $device->id,
            'command' => 'check_update',
        ]);
    }

    public function test_deploy_endpoint_notifies_verified_parents_via_email_and_web_notification(): void
    {
        Storage::fake('local');
        Mail::fake();
        config(['services.deploy.token' => 'secret-deploy-token']);

        $verifiedParent = User::factory()->create(['email_verified_at' => now()]);
        $unverifiedParent = User::factory()->create(['email_verified_at' => null]);

        $file = UploadedFile::fake()->createWithContent('app-release.apk', 'apk-notify-bytes');
        $sha = hash('sha256', 'apk-notify-bytes');

        $this->withHeader('X-Deploy-Token', 'secret-deploy-token')
            ->post('/api/deploy/app-release', [
                'apk' => $file,
                'version_code' => 7,
                'version_name' => '1.0.7',
                'sha256' => $sha,
                'channel' => 'stable',
                'notes' => 'Perbaikan OTA dan notifikasi.',
            ])
            ->assertCreated()
            ->assertJson([
                'version_code' => 7,
                'version_name' => '1.0.7',
                'notified' => [
                    'database_sent' => 1,
                    'email_sent' => 1,
                ],
            ]);

        Mail::assertSent(AppUpdateAvailableMail::class, function (AppUpdateAvailableMail $mail) use ($verifiedParent) {
            return $mail->hasTo($verifiedParent->email)
                && $mail->release->version_name === '1.0.7';
        });
        Mail::assertNotSent(AppUpdateAvailableMail::class, fn (AppUpdateAvailableMail $mail) => $mail->hasTo($unverifiedParent->email));

        $this->assertSame(1, $verifiedParent->fresh()->notifications()->count());
        $this->assertSame(0, $unverifiedParent->fresh()->notifications()->count());
    }
}
