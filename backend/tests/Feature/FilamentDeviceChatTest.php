<?php

namespace Tests\Feature;

use App\Filament\Resources\Devices\DeviceResource;
use App\Filament\Resources\Devices\Pages\DeviceChat;
use App\Filament\Resources\Devices\Pages\ListDevices;
use App\Filament\Resources\Devices\Pages\ViewDevice;
use App\Livewire\DeviceChatWidget;
use App\Models\Device;
use App\Models\DeviceTimeLimit;
use App\Models\Message;
use App\Models\TimeExtensionRequest;
use App\Models\User;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Illuminate\Support\Facades\Hash;
use Illuminate\Support\Facades\Http;
use Illuminate\Support\Str;
use Livewire\Livewire;
use Tests\TestCase;

class FilamentDeviceChatTest extends TestCase
{
    use RefreshDatabase;

    private User $parent;
    private Device $device;

    protected function setUp(): void
    {
        parent::setUp();

        Http::fake([
            'https://fcm.googleapis.com/*' => Http::response(['name' => 'projects/test/messages/m1'], 200),
        ]);

        $this->parent = User::factory()->create();
        $this->device = Device::create([
            'user_id' => $this->parent->id,
            'name' => 'HP Kakak',
            'token_hash' => hash('sha256', 'chat-web-token'),
            'fcm_token' => 'child-fcm-web-01',
            'last_seen_at' => now(),
            'installed_apps' => [
                ['package' => 'com.youtube.kids', 'name' => 'YouTube Kids', 'is_system' => false],
            ],
        ]);
    }

    public function test_opening_device_chat_marks_child_messages_read_and_filters_30_day_history(): void
    {
        $oldMsg = Message::create([
            'device_id' => $this->device->id,
            'sender' => 'child',
            'type' => 'text',
            'body' => 'Pesan lama 35 hari lalu',
            'client_uuid' => Str::uuid()->toString(),
            'created_at' => now()->subDays(35),
        ]);

        $recentMsg = Message::create([
            'device_id' => $this->device->id,
            'sender' => 'child',
            'type' => 'text',
            'body' => 'Aku sudah sampai sekolah',
            'client_uuid' => Str::uuid()->toString(),
            'created_at' => now()->subMinutes(5),
        ]);

        $this->actingAs($this->parent);
        $this->assertSame('1 pesan', DeviceResource::getNavigationBadge());
        $this->assertSame('danger', DeviceResource::getNavigationBadgeColor());

        Livewire::actingAs($this->parent)
            ->test(ListDevices::class)
            ->assertSee('1 baru');

        Livewire::actingAs($this->parent)
            ->test(DeviceChat::class, ['record' => $this->device->getKey()])
            ->assertSuccessful()
            ->assertSee('wire:poll.5s', false)
            ->assertSee('Aku sudah sampai sekolah')
            ->assertDontSee('Pesan lama 35 hari lalu');

        $this->assertNotNull($recentMsg->fresh()->read_at);
        $this->assertNotNull($recentMsg->fresh()->delivered_at);
        $this->assertNull($oldMsg->fresh()->read_at);
        $this->assertSame('1', DeviceResource::getNavigationBadge());
    }

    public function test_parent_can_send_text_message_and_validation_enforces_500_chars(): void
    {
        Livewire::actingAs($this->parent)
            ->test(DeviceChat::class, ['record' => $this->device->getKey()])
            ->set('body', '   ')
            ->call('sendMessage')
            ->assertHasErrors(['body'])
            ->set('body', str_repeat('a', 501))
            ->call('sendMessage')
            ->assertHasErrors(['body'])
            ->set('body', 'Hati-hati di jalan ya')
            ->call('sendMessage')
            ->assertHasNoErrors()
            ->assertSet('body', '')
            ->assertSee('Hati-hati di jalan ya');

        $this->assertDatabaseHas('messages', [
            'device_id' => $this->device->id,
            'sender' => 'parent',
            'type' => 'text',
            'body' => 'Hati-hati di jalan ya',
        ]);

        Http::assertSent(fn ($req) => str_contains($req->url(), 'fcm.googleapis.com')
            && ($req['message']['android']['collapse_key'] ?? null) === "chat_device_{$this->device->id}");
    }

    public function test_parent_can_approve_and_reject_time_request_cards_in_web_chat(): void
    {
        $limit = DeviceTimeLimit::create([
            'device_id' => $this->device->id,
            'package_name' => 'com.youtube.kids',
            'daily_limit_minutes' => 30,
            'is_active' => true,
        ]);

        $extReq = TimeExtensionRequest::create([
            'device_id' => $this->device->id,
            'package_name' => 'com.youtube.kids',
            'app_name' => 'YouTube Kids',
            'requested_minutes' => 15,
            'status' => 'pending',
        ]);

        $reqMsg = Message::create([
            'device_id' => $this->device->id,
            'sender' => 'child',
            'type' => 'time_request',
            'body' => 'Minta tambah waktu untuk YouTube Kids',
            'meta' => [
                'package' => 'com.youtube.kids',
                'app_name' => 'YouTube Kids',
                'minutes' => null,
                'status' => 'pending',
                'request_id' => $extReq->id,
                'daily_limit_minutes' => 30,
            ],
            'client_uuid' => Str::uuid()->toString(),
            'created_at' => now(),
        ]);

        Livewire::actingAs($this->parent)
            ->test(DeviceChat::class, ['record' => $this->device->getKey()])
            ->assertSee('Setujui +15 mnt')
            ->assertSee('Setujui +30 mnt')
            ->assertSee('Tolak')
            ->call('respondTimeRequest', $reqMsg->id, 'approve_15')
            ->assertSee('Disetujui +15 menit');

        $this->assertSame(45, $limit->fresh()->daily_limit_minutes);
        $this->assertSame('approved', $extReq->fresh()->status);
        $this->assertSame('approved', $reqMsg->fresh()->meta['status']);
        $this->assertDatabaseHas('messages', [
            'device_id' => $this->device->id,
            'sender' => 'parent',
            'type' => 'time_reply',
        ]);

        // Second pending request -> test reject path
        $reqMsg2 = Message::create([
            'device_id' => $this->device->id,
            'sender' => 'child',
            'type' => 'time_request',
            'body' => 'Minta lagi',
            'meta' => [
                'package' => 'com.youtube.kids',
                'app_name' => 'YouTube Kids',
                'minutes' => null,
                'status' => 'pending',
            ],
            'client_uuid' => Str::uuid()->toString(),
            'created_at' => now(),
        ]);

        Livewire::actingAs($this->parent)
            ->test(DeviceChat::class, ['record' => $this->device->getKey()])
            ->call('respondTimeRequest', $reqMsg2->id, 'reject')
            ->assertSee('Ditolak');

        $this->assertSame(45, $limit->fresh()->daily_limit_minutes);
        $this->assertSame('rejected', $reqMsg2->fresh()->meta['status']);
    }

    public function test_unrelated_parent_cannot_open_device_chat_and_floating_fab_only_shows_on_active_device_pages(): void
    {
        $owner = User::factory()->create([
            'web_pin_hash' => Hash::make('1234567'),
        ]);
        $ownedDevice = Device::create([
            'user_id' => $owner->id,
            'name' => 'HP Uji FAB',
            'token_hash' => hash('sha256', 'fab-token'),
            'last_seen_at' => now(),
        ]);
        Message::create([
            'device_id' => $ownedDevice->id,
            'sender' => 'child',
            'type' => 'text',
            'body' => 'Halo ayah',
            'client_uuid' => Str::uuid()->toString(),
            'created_at' => now(),
        ]);

        // Dashboard (/admin) and devices list (/admin/devices) must NOT render the floating chat bubble
        $this->actingAs($owner)
            ->withSession(['pg_pin_verified' => true])
            ->get('/admin')
            ->assertOk()
            ->assertDontSee('pg-chat-fab', false);

        $this->actingAs($owner)
            ->withSession(['pg_pin_verified' => true])
            ->get('/admin/devices')
            ->assertOk()
            ->assertDontSee('pg-chat-fab', false);

        // Active device page (/admin/devices/{id}) renders sticky chat widget with unread count
        $this->actingAs($owner)
            ->withSession(['pg_pin_verified' => true])
            ->get("/admin/devices/{$ownedDevice->id}")
            ->assertOk()
            ->assertSee('pg-chat-fab', false)
            ->assertSee('pg-chat-fab-badge', false);

        // Floating widget toggles open in-place, marks read, sends message, and closes cleanly
        Livewire::actingAs($owner)
            ->test(DeviceChatWidget::class, ['deviceId' => $ownedDevice->id])
            ->assertSet('open', false)
            ->assertSee('pg-chat-fab-badge', false)
            ->call('toggle')
            ->assertSet('open', true)
            ->assertSee('Halo ayah')
            ->assertSee('wire:poll.5s', false)
            ->set('body', 'Sebentar ayah jemput')
            ->call('sendMessage')
            ->assertHasNoErrors()
            ->assertSee('Sebentar ayah jemput')
            ->call('toggle')
            ->assertSet('open', false);

        $this->assertSame(0, $ownedDevice->unreadChatCount());

        // Chat page itself must NOT render the floating chat widget
        $this->actingAs($owner)
            ->withSession(['pg_pin_verified' => true])
            ->get("/admin/devices/{$ownedDevice->id}/chat")
            ->assertOk()
            ->assertDontSee('pg-chat-fab', false);

        // Unrelated parent cannot open device chat or see widget messages
        $otherParent = User::factory()->create([
            'web_pin_hash' => Hash::make('1234567'),
        ]);

        Livewire::actingAs($otherParent)
            ->test(DeviceChatWidget::class, ['deviceId' => $ownedDevice->id])
            ->call('toggle')
            ->assertDontSee('Halo ayah');

        Livewire::actingAs($otherParent)
            ->test(DeviceChat::class, ['record' => $this->device->getKey()])
            ->assertNotFound();

        $this->actingAs($otherParent)
            ->withSession(['pg_pin_verified' => true])
            ->get("/admin/devices/{$this->device->id}/chat")
            ->assertNotFound();
    }
}
