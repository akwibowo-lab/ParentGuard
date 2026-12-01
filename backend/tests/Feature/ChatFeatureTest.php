<?php

namespace Tests\Feature;

use App\Models\Device;
use App\Models\DeviceTimeLimit;
use App\Models\Message;
use App\Models\ParentPushToken;
use App\Models\User;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Illuminate\Support\Facades\Artisan;
use Illuminate\Support\Facades\Http;
use Illuminate\Support\Facades\RateLimiter;
use Illuminate\Support\Str;
use Tests\TestCase;

class ChatFeatureTest extends TestCase
{
    use RefreshDatabase;

    private User $parent;
    private Device $device;
    private string $rawToken = 'child-chat-token-001';

    protected function setUp(): void
    {
        parent::setUp();

        Http::fake([
            'https://fcm.googleapis.com/*' => Http::response(['name' => 'projects/test/messages/m1'], 200),
        ]);

        $this->parent = User::factory()->create();
        $this->device = Device::create([
            'user_id' => $this->parent->id,
            'name' => 'HP Anak Chat',
            'token_hash' => hash('sha256', $this->rawToken),
            'fcm_token' => 'child-fcm-token-001',
            'installed_apps' => [
                ['package' => 'com.JindoBlu.FourPlayers', 'name' => '1 2 3 4 Player Games', 'is_system' => false],
            ],
        ]);
    }

    public function test_child_can_start_chat_and_parent_can_reply_with_fcm_collapse_key(): void
    {
        ParentPushToken::create([
            'user_id' => $this->parent->id,
            'token_hash' => hash('sha256', 'parent-fcm-01'),
            'fcm_token' => 'parent-fcm-01',
            'device_name' => 'A53 Ortu',
        ]);

        $res = $this->withToken($this->rawToken)->postJson('/api/device/messages', [
            'body' => "  Aku sudah sampai\x00\x07  ",
            'client_uuid' => 'uuid-child-1',
        ]);

        $res->assertStatus(201)
            ->assertJsonPath('message.sender', 'child')
            ->assertJsonPath('message.body', 'Aku sudah sampai');

        Http::assertSent(function ($req) {
            return str_contains($req->url(), 'fcm.googleapis.com')
                && ($req['message']['android']['collapse_key'] ?? null) === "chat_device_{$this->device->id}"
                && ($req['message']['data']['type'] ?? null) === 'chat_message';
        });

        // Parent fetches messages (auto marks delivered_at) & replies
        $listRes = $this->actingAs($this->parent, 'sanctum')
            ->getJson("/api/parent/devices/{$this->device->id}/messages");

        $listRes->assertOk()
            ->assertJsonCount(1, 'messages')
            ->assertJsonPath('unread_count', 1);
        $this->assertNotNull($listRes->json('messages.0.delivered_at'));

        $replyRes = $this->actingAs($this->parent, 'sanctum')
            ->postJson("/api/parent/devices/{$this->device->id}/messages", [
                'body' => 'Oke, hati-hati ya',
                'client_uuid' => 'uuid-parent-1',
            ]);

        $replyRes->assertStatus(201)
            ->assertJsonPath('message.sender', 'parent');

        Http::assertSent(function ($req) {
            return str_contains($req->url(), 'fcm.googleapis.com')
                && ($req['message']['token'] ?? null) === 'child-fcm-token-001'
                && ($req['message']['android']['collapse_key'] ?? null) === "chat_device_{$this->device->id}";
        });
    }

    public function test_idempotency_with_client_uuid_does_not_duplicate_or_hit_rate_limit(): void
    {
        $first = $this->withToken($this->rawToken)->postJson('/api/device/messages', [
            'body' => 'Jemput aku',
            'client_uuid' => 'uuid-idem-1',
        ]);
        $first->assertStatus(201);

        // Retry with same client_uuid immediately (within 10s burst window) returns 200 & same id
        $second = $this->withToken($this->rawToken)->postJson('/api/device/messages', [
            'body' => 'Jemput aku',
            'client_uuid' => 'uuid-idem-1',
        ]);
        $second->assertStatus(200)
            ->assertJsonPath('message.id', $first->json('message.id'));

        $this->assertSame(1, Message::where('device_id', $this->device->id)->count());
    }

    public function test_child_rate_limit_10s_hourly_and_daily_return_429_with_retry_after(): void
    {
        // 1. Burst limit: 1 message per 10 seconds
        $this->withToken($this->rawToken)->postJson('/api/device/messages', [
            'body' => 'Pesan pertama',
            'client_uuid' => 'uuid-burst-1',
        ])->assertStatus(201);

        $burstFail = $this->withToken($this->rawToken)->postJson('/api/device/messages', [
            'body' => 'Pesan kedua cepat',
            'client_uuid' => 'uuid-burst-2',
        ]);
        $burstFail->assertStatus(429)
            ->assertHeader('Retry-After');
        $this->assertStringContainsString('Tunggu', $burstFail->json('message'));

        // 2. Hourly limit: 30 per hour
        RateLimiter::clear("chat:child:burst:{$this->device->id}");
        for ($i = 0; $i < 29; $i++) {
            RateLimiter::hit("chat:child:hour:{$this->device->id}", 3600);
        }
        $hourFail = $this->withToken($this->rawToken)->postJson('/api/device/messages', [
            'body' => 'Pesan ke 31',
            'client_uuid' => 'uuid-hour-fail',
        ]);
        $hourFail->assertStatus(429)
            ->assertHeader('Retry-After');
        $this->assertStringContainsString('30 pesan per jam', $hourFail->json('message'));

        // 3. Daily limit: 200 per day
        RateLimiter::clear("chat:child:burst:{$this->device->id}");
        RateLimiter::clear("chat:child:hour:{$this->device->id}");
        for ($i = 0; $i < 200; $i++) {
            RateLimiter::hit("chat:child:day:{$this->device->id}", 86400);
        }
        $dayFail = $this->withToken($this->rawToken)->postJson('/api/device/messages', [
            'body' => 'Pesan ke 201',
            'client_uuid' => 'uuid-day-fail',
        ]);
        $dayFail->assertStatus(429)
            ->assertHeader('Retry-After');
        $this->assertStringContainsString('200 pesan per hari', $dayFail->json('message'));
    }

    public function test_validation_rejects_empty_and_over_500_chars(): void
    {
        $this->withToken($this->rawToken)->postJson('/api/device/messages', [
            'body' => "   \x01\x02  ",
            'client_uuid' => 'uuid-empty',
        ])->assertStatus(422);

        $this->withToken($this->rawToken)->postJson('/api/device/messages', [
            'body' => str_repeat('a', 501),
            'client_uuid' => 'uuid-long',
        ])->assertStatus(422);
    }

    public function test_time_request_and_parent_approve_updates_limit_and_sends_time_reply(): void
    {
        $limit = DeviceTimeLimit::create([
            'device_id' => $this->device->id,
            'package_name' => 'com.JindoBlu.FourPlayers',
            'daily_limit_minutes' => 30,
            'is_active' => true,
        ]);

        $reqRes = $this->withToken($this->rawToken)->postJson('/api/device/messages', [
            'type' => 'time_request',
            'package_name' => 'com.JindoBlu.FourPlayers',
            'client_uuid' => 'uuid-treq-1',
        ]);
        $reqRes->assertStatus(201)
            ->assertJsonPath('message.type', 'time_request')
            ->assertJsonPath('message.meta.status', 'pending');

        $msgId = $reqRes->json('message.id');

        $approveRes = $this->actingAs($this->parent, 'sanctum')
            ->postJson("/api/parent/devices/{$this->device->id}/messages/{$msgId}/respond-time", [
                'action' => 'approve_30',
            ]);
        $approveRes->assertOk()
            ->assertJsonPath('request_message.meta.status', 'approved')
            ->assertJsonPath('request_message.meta.minutes', 30)
            ->assertJsonPath('reply_message.type', 'time_reply');

        $this->assertSame(60, $limit->fresh()->daily_limit_minutes);

        // Double respond rejected with 409
        $this->actingAs($this->parent, 'sanctum')
            ->postJson("/api/parent/devices/{$this->device->id}/messages/{$msgId}/respond-time", [
                'action' => 'reject',
            ])->assertStatus(409);
    }

    public function test_authorization_and_unpair_deletes_messages(): void
    {
        $otherUser = User::factory()->create();
        $otherDevice = Device::create([
            'user_id' => $otherUser->id,
            'name' => 'HP Lain',
            'token_hash' => hash('sha256', 'other-token'),
        ]);

        $this->withToken($this->rawToken)->postJson('/api/device/messages', [
            'body' => 'Halo',
            'client_uuid' => 'uuid-auth-1',
        ])->assertStatus(201);

        // Other parent cannot access this device's chat
        $this->actingAs($otherUser, 'sanctum')
            ->getJson("/api/parent/devices/{$this->device->id}/messages")
            ->assertStatus(403);

        // Other device cannot reuse client_uuid
        $this->withToken('other-token')->postJson('/api/device/messages', [
            'body' => 'Steal uuid',
            'client_uuid' => 'uuid-auth-1',
        ])->assertStatus(403);

        // Unpair deletes messages & blocks child token
        $this->actingAs($this->parent, 'sanctum')
            ->postJson("/api/parent/devices/{$this->device->id}/unpair")
            ->assertOk();

        $this->assertSame(0, Message::where('device_id', $this->device->id)->count());
        $this->withToken($this->rawToken)->getJson('/api/device/messages')->assertStatus(401);
    }

    public function test_retention_30_days_prunes_old_messages_and_no_telegram_config_remains(): void
    {
        Message::create([
            'device_id' => $this->device->id,
            'sender' => 'child',
            'type' => 'text',
            'body' => 'Pesan lama 35 hari',
            'client_uuid' => Str::uuid()->toString(),
            'created_at' => now()->subDays(35),
        ]);
        Message::create([
            'device_id' => $this->device->id,
            'sender' => 'child',
            'type' => 'text',
            'body' => 'Pesan baru',
            'client_uuid' => Str::uuid()->toString(),
            'created_at' => now()->subDays(2),
        ]);

        // Query only shows last 30 days
        $this->withToken($this->rawToken)->getJson('/api/device/messages')
            ->assertOk()
            ->assertJsonCount(1, 'messages')
            ->assertJsonPath('messages.0.body', 'Pesan baru');

        Artisan::call('parentguard:prune-messages', ['--days' => 30]);
        $this->assertSame(1, Message::where('device_id', $this->device->id)->count());

        // No Telegram config remains
        $this->assertNull(config('services.telegram'));
        $this->assertNull(config('services.external_alerts.telegram_enabled'));
    }
}
