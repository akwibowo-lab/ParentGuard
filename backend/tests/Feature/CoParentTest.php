<?php

namespace Tests\Feature;

use App\Filament\Pages\ManageAppUpdates;
use App\Filament\Pages\Profile;
use App\Filament\Resources\Devices\Pages\DeviceAdvancedSettings;
use App\Filament\Resources\Devices\Pages\DeviceChat;
use App\Filament\Resources\Devices\Pages\ListDevices;
use App\Filament\Resources\Devices\Pages\ManageTimeLimits;
use App\Filament\Resources\Devices\Pages\ViewDevice;
use App\Models\AccountAuditLog;
use App\Models\Device;
use App\Models\Message;
use App\Models\ParentPushToken;
use App\Models\User;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Illuminate\Support\Facades\Hash;
use Illuminate\Support\Facades\Http;
use Illuminate\Support\Str;
use Livewire\Livewire;
use Tests\TestCase;

class CoParentTest extends TestCase
{
    use RefreshDatabase;

    private User $owner;
    private Device $deviceA;
    private Device $deviceB;
    private User $stranger;
    private Device $strangerDevice;

    protected function setUp(): void
    {
        parent::setUp();

        Http::fake([
            'https://fcm.googleapis.com/*' => Http::response(['name' => 'projects/test/messages/ok'], 200),
        ]);

        $this->owner = User::factory()->create([
            'name' => 'Ayah',
            'email' => 'ayah@example.com',
            'password' => Hash::make('OwnerSecret123!'),
        ]);

        $this->deviceA = Device::create([
            'user_id' => $this->owner->id,
            'name' => 'HP Kakak',
            'token_hash' => hash('sha256', 'tok-kakak'),
            'fcm_token' => 'fcm-kakak',
            'last_seen_at' => now(),
        ]);

        $this->deviceB = Device::create([
            'user_id' => $this->owner->id,
            'name' => 'Tab Adik',
            'token_hash' => hash('sha256', 'tok-adik'),
            'fcm_token' => 'fcm-adik',
            'last_seen_at' => now(),
        ]);

        $this->stranger = User::factory()->create([
            'name' => 'Tetangga',
            'email' => 'tetangga@example.com',
        ]);

        $this->strangerDevice = Device::create([
            'user_id' => $this->stranger->id,
            'name' => 'HP Tetangga',
            'token_hash' => hash('sha256', 'tok-tetangga'),
        ]);
    }

    public function test_owner_can_create_co_parent_account_from_profile_and_share_devices(): void
    {
        // Wrong owner password is rejected
        Livewire::actingAs($this->owner)
            ->test(Profile::class)
            ->set('coParentName', 'Ibu')
            ->set('coParentEmail', 'ibu@example.com')
            ->set('coParentPassword', 'WifeSecret1234!')
            ->set('coParentPasswordConfirmation', 'WifeSecret1234!')
            ->set('coParentOwnerPassword', 'WrongPass!')
            ->set('coParentDeviceIds', [(string) $this->deviceA->id])
            ->call('addCoParent')
            ->assertHasErrors(['coParentOwnerPassword']);

        // Mismatched new password confirmation is rejected
        Livewire::actingAs($this->owner)
            ->test(Profile::class)
            ->set('coParentName', 'Ibu')
            ->set('coParentEmail', 'ibu@example.com')
            ->set('coParentPassword', 'WifeSecret1234!')
            ->set('coParentPasswordConfirmation', 'DifferentPass123!')
            ->set('coParentOwnerPassword', 'OwnerSecret123!')
            ->set('coParentDeviceIds', [(string) $this->deviceA->id])
            ->call('addCoParent')
            ->assertHasErrors(['coParentPassword']);

        // Valid submission creates verified co-parent account and attaches selected devices
        Livewire::actingAs($this->owner)
            ->test(Profile::class)
            ->set('coParentName', 'Ibu')
            ->set('coParentEmail', 'ibu@example.com')
            ->set('coParentPassword', 'WifeSecret1234!')
            ->set('coParentPasswordConfirmation', 'WifeSecret1234!')
            ->set('coParentOwnerPassword', 'OwnerSecret123!')
            ->set('coParentDeviceIds', [(string) $this->deviceA->id])
            ->call('addCoParent')
            ->assertHasNoErrors();

        $wife = User::where('email', 'ibu@example.com')->first();
        $this->assertNotNull($wife);
        $this->assertNotNull($wife->email_verified_at);
        $this->assertTrue(Hash::check('WifeSecret1234!', $wife->password));
        $this->assertTrue($this->deviceA->isAccessibleBy($wife));
        $this->assertFalse($this->deviceB->isAccessibleBy($wife));
        $this->assertFalse($this->strangerDevice->isAccessibleBy($wife));

        $this->assertDatabaseHas('account_audit_logs', [
            'user_id' => $this->owner->id,
            'action' => 'co_parent_added',
        ]);
    }

    public function test_co_parent_can_access_manage_and_chat_shared_devices_in_filament_without_leaking_others(): void
    {
        $wife = User::factory()->create([
            'name' => 'Ibu',
            'email' => 'ibu@example.com',
            'web_pin_hash' => Hash::make('7654321'),
        ]);
        $this->deviceA->coParents()->attach($wife->id, ['role' => 'co_parent', 'invited_by' => $this->owner->id]);

        // ListDevices shows only shared deviceA, not deviceB or strangerDevice
        Livewire::actingAs($wife)
            ->test(ListDevices::class)
            ->assertCanSeeTableRecords([$this->deviceA])
            ->assertCanNotSeeTableRecords([$this->deviceB, $this->strangerDevice]);

        // ViewDevice & ManageTimeLimits & DeviceChat work for shared device
        Livewire::actingAs($wife)
            ->test(ViewDevice::class, ['record' => $this->deviceA->getKey()])
            ->assertSuccessful()
            ->assertSee('HP Kakak');

        Livewire::actingAs($wife)
            ->test(ManageTimeLimits::class, ['record' => $this->deviceA->getKey()])
            ->set('packageName', 'com.game.fun')
            ->set('presetMinutes', 45)
            ->call('saveLimit')
            ->assertHasNoErrors();

        $this->assertDatabaseHas('device_time_limits', [
            'device_id' => $this->deviceA->id,
            'package_name' => 'com.game.fun',
            'daily_limit_minutes' => 45,
        ]);

        Livewire::actingAs($wife)
            ->test(DeviceChat::class, ['record' => $this->deviceA->getKey()])
            ->set('body', 'Sudah makan siang nak?')
            ->call('sendMessage')
            ->assertHasNoErrors();

        $this->assertDatabaseHas('messages', [
            'device_id' => $this->deviceA->id,
            'sender' => 'parent',
            'body' => 'Sudah makan siang nak?',
        ]);

        // ManageAppUpdates shows shared device
        Livewire::actingAs($wife)
            ->test(ManageAppUpdates::class)
            ->assertSee('HP Kakak')
            ->assertDontSee('HP Tetangga');

        // Delete device action is hidden for co-parent (owner-only)
        Livewire::actingAs($wife)
            ->test(DeviceAdvancedSettings::class, ['record' => $this->deviceA->getKey()])
            ->assertDontSee('Hapus perangkat dari ParentGuard');
    }

    public function test_co_parent_api_authorization_is_consistent_across_commands_and_chat(): void
    {
        $wife = User::factory()->create([
            'email' => 'ibu@example.com',
            'password' => Hash::make('WifeSecret1234!'),
        ]);
        $this->deviceA->coParents()->attach($wife->id, ['role' => 'co_parent', 'invited_by' => $this->owner->id]);

        // Sanctum API login works independently for co-parent
        $loginRes = $this->postJson('/api/parent/auth/login', [
            'email' => 'ibu@example.com',
            'password' => 'WifeSecret1234!',
        ])->assertOk();
        $token = $loginRes->json('token');

        // List devices returns only deviceA with is_owner=false
        $this->withToken($token)
            ->getJson('/api/parent/devices')
            ->assertOk()
            ->assertJsonCount(1)
            ->assertJsonPath('0.id', $this->deviceA->id)
            ->assertJsonPath('0.is_owner', false);

        // Show, command, chat work on shared deviceA
        $this->withToken($token)
            ->getJson("/api/parent/devices/{$this->deviceA->id}")
            ->assertOk()
            ->assertJsonPath('device.id', $this->deviceA->id);

        $this->withToken($token)
            ->postJson("/api/parent/devices/{$this->deviceA->id}/command", ['cmd' => 'locate_now'])
            ->assertOk();

        $this->withToken($token)
            ->postJson("/api/parent/devices/{$this->deviceA->id}/messages", [
                'body' => 'Halo dari Ibu',
                'client_uuid' => Str::uuid()->toString(),
            ])
            ->assertStatus(201);

        // Permanent delete is forbidden for co-parent (owner-only)
        $this->withToken($token)
            ->deleteJson("/api/parent/devices/{$this->deviceA->id}")
            ->assertStatus(403);

        // Unshared deviceB & stranger device are forbidden (403)
        $this->withToken($token)
            ->getJson("/api/parent/devices/{$this->deviceB->id}")
            ->assertStatus(403);

        $this->withToken($token)
            ->getJson("/api/parent/devices/{$this->strangerDevice->id}/messages")
            ->assertStatus(403);
    }

    public function test_child_chat_and_alerts_notify_both_owner_and_co_parent_and_revoke_blocks_access(): void
    {
        $wife = User::factory()->create(['email' => 'ibu@example.com']);
        $this->deviceA->coParents()->attach($wife->id, ['role' => 'co_parent', 'invited_by' => $this->owner->id]);

        ParentPushToken::create([
            'user_id' => $this->owner->id,
            'token_hash' => hash('sha256', 'fcm-ayah'),
            'fcm_token' => 'fcm-ayah',
        ]);
        ParentPushToken::create([
            'user_id' => $wife->id,
            'token_hash' => hash('sha256', 'fcm-ibu'),
            'fcm_token' => 'fcm-ibu',
        ]);

        // Child sends chat -> FCM sent to both owner and co-parent
        $this->withToken('tok-kakak')
            ->postJson('/api/device/messages', [
                'body' => 'Jemput aku ya',
                'client_uuid' => Str::uuid()->toString(),
            ])
            ->assertStatus(201);

        Http::assertSent(fn ($req) => ($req['message']['token'] ?? null) === 'fcm-ayah');
        Http::assertSent(fn ($req) => ($req['message']['token'] ?? null) === 'fcm-ibu');

        // Child sends alert -> Filament DB notification sent to both
        $this->withToken('tok-kakak')
            ->postJson('/api/device/alert', [
                'type' => 'tamper_detected',
                'message' => 'Percobaan matikan perlindungan',
            ])
            ->assertStatus(201);

        $this->assertGreaterThanOrEqual(1, $this->owner->notifications()->count());
        $this->assertGreaterThanOrEqual(1, $wife->notifications()->count());

        // Owner revokes co-parent via Profile
        Livewire::actingAs($this->owner)
            ->test(Profile::class)
            ->call('revokeCoParent', $wife->id)
            ->assertHasNoErrors();

        $this->assertFalse($this->deviceA->isAccessibleBy($wife));

        $this->actingAs($wife, 'sanctum')
            ->getJson("/api/parent/devices/{$this->deviceA->id}/messages")
            ->assertStatus(403);
    }

    public function test_co_parent_can_update_device_list_and_leave_shared_device(): void
    {
        $wife = User::factory()->create(['email' => 'ibu@example.com']);
        $this->deviceA->coParents()->attach($wife->id, ['role' => 'co_parent', 'invited_by' => $this->owner->id]);

        // Owner adds deviceB as well
        Livewire::actingAs($this->owner)
            ->test(Profile::class)
            ->set("coParentEditDevices.{$wife->id}", [(string) $this->deviceA->id, (string) $this->deviceB->id])
            ->call('updateCoParentDevices', $wife->id)
            ->assertHasNoErrors();

        $this->assertTrue($this->deviceB->isAccessibleBy($wife));

        // Co-parent detaches self from deviceB
        Livewire::actingAs($wife)
            ->test(Profile::class)
            ->assertSee('HP Kakak')
            ->assertSee('Tab Adik')
            ->call('leaveSharedDevice', $this->deviceB->id)
            ->assertHasNoErrors();

        $this->assertTrue($this->deviceA->isAccessibleBy($wife));
        $this->assertFalse($this->deviceB->isAccessibleBy($wife));
    }
}
