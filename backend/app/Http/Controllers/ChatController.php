<?php

namespace App\Http\Controllers;

use App\Models\Device;
use App\Models\Message;
use App\Models\ParentAuditLog;
use App\Services\ChatService;
use Illuminate\Http\Request;

class ChatController extends Controller
{
    public function __construct(
        private readonly ChatService $chat,
    ) {}

    // --- CHILD DEVICE ENDPOINTS (Bearer device token) ---

    public function childIndex(Request $r)
    {
        $device = $this->resolveActiveDevice($r);

        return $this->fetchMessages($r, $device, ChatService::SENDER_CHILD);
    }

    public function childStore(Request $r)
    {
        $device = $this->resolveActiveDevice($r);

        $data = $r->validate([
            'type' => 'nullable|in:text,time_request',
            'body' => 'nullable|string|max:1000',
            'client_uuid' => 'required|string|max:64',
            'package_name' => 'nullable|string|max:255',
        ]);

        $res = $this->chat->sendMessage(
            device: $device,
            sender: ChatService::SENDER_CHILD,
            type: $data['type'] ?? ChatService::TYPE_TEXT,
            rawBody: (string) ($data['body'] ?? ''),
            clientUuid: trim($data['client_uuid']),
            packageName: $data['package_name'] ?? null,
        );

        $device->update(['last_seen_at' => now()]);

        return response()->json([
            'message' => $res['message'],
        ], $res['created'] ? 201 : 200);
    }

    public function childMarkRead(Request $r)
    {
        $device = $this->resolveActiveDevice($r);

        $data = $r->validate([
            'up_to_id' => 'nullable|integer|min:1',
        ]);

        $count = $this->markAsRead($device, ChatService::SENDER_PARENT, $data['up_to_id'] ?? null);

        return response()->json(['marked' => $count]);
    }

    // --- PARENT ADMIN ENDPOINTS (Sanctum + EnsureParentFullAccess) ---

    public function parentIndex(Request $r, Device $device)
    {
        $this->authorizeParentDevice($r, $device);

        return $this->fetchMessages($r, $device, ChatService::SENDER_PARENT);
    }

    public function parentStore(Request $r, Device $device)
    {
        $this->authorizeParentDevice($r, $device);

        $data = $r->validate([
            'body' => 'required|string|max:1000',
            'client_uuid' => 'required|string|max:64',
        ]);

        $res = $this->chat->sendMessage(
            device: $device,
            sender: ChatService::SENDER_PARENT,
            type: ChatService::TYPE_TEXT,
            rawBody: $data['body'],
            clientUuid: trim($data['client_uuid']),
        );

        return response()->json([
            'message' => $res['message'],
        ], $res['created'] ? 201 : 200);
    }

    public function parentMarkRead(Request $r, Device $device)
    {
        $this->authorizeParentDevice($r, $device);

        $data = $r->validate([
            'up_to_id' => 'nullable|integer|min:1',
        ]);

        $count = $this->markAsRead($device, ChatService::SENDER_CHILD, $data['up_to_id'] ?? null);

        return response()->json(['marked' => $count]);
    }

    public function respondTimeRequest(Request $r, Device $device, Message $message)
    {
        $this->authorizeParentDevice($r, $device);

        $data = $r->validate([
            'action' => 'required|in:approve_15,approve_30,reject',
        ]);

        $res = $this->chat->respondToTimeRequest($device, $message, $data['action']);

        $summary = match ($data['action']) {
            'approve_15' => 'Menyetujui +15 mnt via Chat',
            'approve_30' => 'Menyetujui +30 mnt via Chat',
            default => 'Menolak permintaan waktu via Chat',
        };
        ParentAuditLog::record($device, $r->user(), 'chat_time_response', $summary);

        return response()->json($res);
    }

    // --- HELPERS ---

    private function fetchMessages(Request $r, Device $device, string $viewerSender)
    {
        $sinceId = max(0, (int) $r->query('since_id', 0));
        $limit = min(100, max(1, (int) $r->query('limit', 50)));
        $cutoff = now()->subDays(30);

        $query = $device->messages()
            ->where('created_at', '>=', $cutoff);

        if ($sinceId > 0) {
            $messages = $query->where('id', '>', $sinceId)
                ->orderBy('id')
                ->limit($limit)
                ->get();
        } else {
            // Ambil N pesan terbaru lalu urutkan kronologis (id ASC)
            $messages = $query->orderByDesc('id')
                ->limit($limit)
                ->get()
                ->sortBy('id')
                ->values();
        }

        // Tandai delivered_at untuk pesan dari lawan bicara yang belum delivered
        $otherSender = $viewerSender === ChatService::SENDER_CHILD
            ? ChatService::SENDER_PARENT
            : ChatService::SENDER_CHILD;

        $undeliveredIds = $messages
            ->where('sender', $otherSender)
            ->whereNull('delivered_at')
            ->pluck('id');

        if ($undeliveredIds->isNotEmpty()) {
            $now = now();
            Message::whereIn('id', $undeliveredIds)->update(['delivered_at' => $now]);
            foreach ($messages as $m) {
                if ($undeliveredIds->contains($m->id)) {
                    $m->delivered_at = $now;
                }
            }
        }

        $unreadCount = $device->messages()
            ->where('sender', $otherSender)
            ->where('created_at', '>=', $cutoff)
            ->whereNull('read_at')
            ->count();

        return response()->json([
            'messages' => $messages,
            'unread_count' => $unreadCount,
        ]);
    }

    private function markAsRead(Device $device, string $otherSender, ?int $upToId): int
    {
        $query = $device->messages()
            ->where('sender', $otherSender)
            ->whereNull('read_at');

        if ($upToId !== null) {
            $query->where('id', '<=', $upToId);
        }

        return $query->update(['read_at' => now()]);
    }

    private function resolveActiveDevice(Request $r): Device
    {
        $token = $r->bearerToken();
        if (empty($token)) {
            $rawAuth = $r->server('HTTP_AUTHORIZATION') ?: $r->server('REDIRECT_HTTP_AUTHORIZATION') ?: '';
            if (stripos($rawAuth, 'Bearer ') === 0) {
                $token = substr($rawAuth, 7);
            }
        }
        if (empty($token)) {
            $token = $r->header('X-Device-Token');
        }
        $token = is_string($token) ? trim($token) : '';
        abort_if($token === '', 401, 'Device token diperlukan');

        $device = Device::where('token_hash', hash('sha256', $token))->first();
        abort_if(! $device || ! is_null($device->unpaired_at), 401, 'Pairing tidak valid atau telah diputus.');

        return $device;
    }

    private function authorizeParentDevice(Request $r, Device $device): void
    {
        abort_unless($device->isAccessibleBy($r->user()), 403);
        abort_if(! is_null($device->unpaired_at), 403, 'Perangkat sudah tidak terhubung.');
    }
}
