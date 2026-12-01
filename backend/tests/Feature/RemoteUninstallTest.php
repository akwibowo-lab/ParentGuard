<?php

namespace Tests\Feature;

use App\Models\AccountAuditLog;
use App\Models\Device;
use App\Models\DeviceCommand;
use App\Models\User;
use App\Services\FcmService;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Tests\TestCase;

class RemoteUninstallTest extends TestCase
{
    use RefreshDatabase;

    public function test_fcm_service_rejects_parentguard_and_essential_packages(): void
    {
        $user = User::factory()->create();
        $device = Device::create([
            'user_id' => $user->id,
            'name' => 'HP Anak',
            'token_hash' => hash('sha256', 'tok-1'),
        ]);

        $fcm = app(FcmService::class);
        $this->assertFalse($fcm->uninstallApp($device, 'id.parentguard'));
        $this->assertFalse($fcm->uninstallApp($device, 'com.android.settings'));
        $this->assertSame(0, DeviceCommand::where('device_id', $device->id)->count());
    }

    public function test_fcm_service_queues_uninstall_for_third_party_app_and_ack_logs_audit(): void
    {
        $user = User::factory()->create();
        $token = 'tok-uninstall-2';
        $device = Device::create([
            'user_id' => $user->id,
            'name' => 'HP Anak',
            'token_hash' => hash('sha256', $token),
        ]);

        $fcm = app(FcmService::class);
        $fcm->uninstallApp($device, 'com.example.game');

        $cmd = DeviceCommand::where('device_id', $device->id)->where('command', 'uninstall_app')->first();
        $this->assertNotNull($cmd);
        $this->assertSame('com.example.game', $cmd->payload['package']);

        $this->withHeader('Authorization', 'Bearer ' . $token)
            ->postJson('/api/device/commands/' . $cmd->id . '/ack', [
                'status' => 'executed',
            ])
            ->assertNoContent();

        $audit = AccountAuditLog::where('user_id', $user->id)
            ->where('action', 'remote_uninstall_result')
            ->first();
        $this->assertNotNull($audit);
        $this->assertSame('com.example.game', $audit->metadata['package']);
        $this->assertSame('executed', $audit->metadata['status']);
    }
}
