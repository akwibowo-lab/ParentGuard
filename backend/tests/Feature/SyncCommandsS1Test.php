<?php

namespace Tests\Feature;

use App\Models\Device;
use App\Models\DeviceCommand;
use App\Models\User;
use App\Services\FcmService;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Illuminate\Support\Facades\Http;
use Tests\TestCase;

class SyncCommandsS1Test extends TestCase
{
    use RefreshDatabase;

    private function makeDevice(array $overrides = []): array
    {
        $user = User::factory()->create();
        $plainToken = 'test-token-s1-' . uniqid();
        $device = Device::create(array_merge([
            'user_id' => $user->id,
            'name' => 'HP Anak S1',
            'token_hash' => hash('sha256', $plainToken),
        ], $overrides));

        return [$device, $plainToken];
    }

    public function test_real_fcm_status_reflects_token_and_error_state(): void
    {
        [$device] = $this->makeDevice();
        $this->assertFalse(FcmService::realStatus($device)['active']);
        $this->assertSame('Menunggu token HP', FcmService::realStatus($device)['label']);

        $device->update(['fcm_token' => 'fcm-abc', 'fcm_last_error' => 'FCM ditolak (UNREGISTERED)']);
        $status = FcmService::realStatus($device->fresh());
        $this->assertFalse($status['active']);
        $this->assertSame('FCM bermasalah', $status['label']);
        $this->assertStringContainsString('UNREGISTERED', $status['detail']);

        $device->update(['fcm_last_error' => null]);
        $okStatus = FcmService::realStatus($device->fresh());
        $this->assertTrue($okStatus['active']);
        $this->assertSame('FCM aktif', $okStatus['label']);
    }

    public function test_command_lifecycle_queued_sent_executed_and_failed(): void
    {
        [$device, $plainToken] = $this->makeDevice();
        $fcm = app(FcmService::class);

        // Tanpa token FCM -> masuk antrean (queued)
        $fcm->lockDevice($device);
        $cmd = DeviceCommand::firstOrFail();
        $this->assertSame('queued', $cmd->status);
        $this->assertNull($cmd->sent_at);
        $this->assertNull($cmd->executed_at);

        // HP polling -> status menjadi sent + sent_at terisi
        $res = $this->withHeaders(['Authorization' => "Bearer {$plainToken}"])
            ->getJson('/api/device/commands');
        $res->assertOk()->assertJsonCount(1, 'commands');

        $cmd->refresh();
        $this->assertSame('sent', $cmd->status);
        $this->assertNotNull($cmd->sent_at);

        // HP ack executed -> status executed + executed_at terisi
        $this->withHeaders(['Authorization' => "Bearer {$plainToken}"])
            ->postJson("/api/device/commands/{$cmd->id}/ack", ['status' => 'executed'])
            ->assertNoContent();

        $cmd->refresh();
        $this->assertSame('executed', $cmd->status);
        $this->assertNotNull($cmd->executed_at);

        // Perintah kedua gagal dieksekusi di HP
        $fcm->syncRules($device);
        $cmd2 = DeviceCommand::latest('id')->firstOrFail();
        $this->withHeaders(['Authorization' => "Bearer {$plainToken}"])
            ->postJson("/api/device/commands/{$cmd2->id}/ack", [
                'status' => 'failed',
                'error_message' => 'Izin DPM tidak aktif',
            ])
            ->assertNoContent();

        $cmd2->refresh();
        $this->assertSame('failed', $cmd2->status);
        $this->assertNotNull($cmd2->failed_at);
        $this->assertSame('Izin DPM tidak aktif', $cmd2->error_message);
    }

    public function test_fcm_dispatch_marks_command_sent_and_clears_error(): void
    {
        Http::fake([
            'fcm.googleapis.com/*' => Http::response(['name' => 'projects/p/messages/1'], 200),
        ]);

        [$device] = $this->makeDevice([
            'fcm_token' => 'valid-fcm-token',
            'fcm_last_error' => 'Error lama',
        ]);

        $fcm = app(FcmService::class);
        $this->assertTrue($fcm->locateNow($device));
        $this->assertSame('fcm', $fcm->lastDeliveryChannel());

        $device->refresh();
        $this->assertNull($device->fcm_last_error);

        $cmd = DeviceCommand::firstOrFail();
        $this->assertSame('sent', $cmd->status);
        $this->assertTrue($cmd->dispatched_via_fcm);
        $this->assertNotNull($cmd->sent_at);
    }
}
