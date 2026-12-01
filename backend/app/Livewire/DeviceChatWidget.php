<?php

namespace App\Livewire;

use App\Models\Device;
use App\Models\Message;
use App\Services\ChatService;
use Filament\Notifications\Notification;
use Illuminate\Http\Exceptions\HttpResponseException;
use Illuminate\Support\Collection;
use Illuminate\Support\Facades\Auth;
use Illuminate\Support\Str;
use Livewire\Component;

class DeviceChatWidget extends Component
{
    public int $deviceId;

    public bool $open = false;

    public string $body = '';

    public ?string $errorMessage = null;

    public function mount(int $deviceId): void
    {
        $this->deviceId = $deviceId;
    }

    public function toggle(): void
    {
        $this->open = ! $this->open;
        $this->errorMessage = null;

        if ($this->open) {
            $device = $this->resolveDevice();
            if ($device) {
                $this->markUnreadAsRead($device);
            }
            $this->dispatch('pg-chat-widget-scroll');
        }
    }

    public function close(): void
    {
        $this->open = false;
    }

    public function pollMessages(): void
    {
        if (! $this->open) {
            return;
        }

        $device = $this->resolveDevice();
        if ($device) {
            $this->markUnreadAsRead($device);
        }
    }

    public function sendMessage(ChatService $chat): void
    {
        $this->errorMessage = null;
        $device = $this->resolveDevice();
        if (! $device) {
            return;
        }

        if ($device->unpaired_at !== null) {
            $this->errorMessage = 'Perangkat sudah tidak terhubung. Hubungkan ulang untuk mengirim pesan.';
            return;
        }

        $trimmed = trim($this->body);
        if ($trimmed === '') {
            $this->addError('body', 'Pesan tidak boleh kosong.');
            return;
        }

        if (mb_strlen($trimmed) > 500) {
            $this->addError('body', 'Pesan maksimal 500 karakter.');
            return;
        }

        try {
            $chat->sendMessage(
                device: $device,
                sender: ChatService::SENDER_PARENT,
                type: ChatService::TYPE_TEXT,
                rawBody: $trimmed,
                clientUuid: Str::uuid()->toString(),
            );

            $this->body = '';
            $this->resetValidation('body');
            $this->dispatch('pg-chat-widget-scroll');
        } catch (HttpResponseException $e) {
            $msg = $this->extractExceptionMessage($e, 'Gagal mengirim pesan.');
            $this->errorMessage = $msg;
            Notification::make()
                ->title('Pesan tidak terkirim')
                ->body($msg)
                ->danger()
                ->send();
        }
    }

    public function respondTimeRequest(int $messageId, string $action, ChatService $chat): void
    {
        $this->errorMessage = null;
        $device = $this->resolveDevice();
        if (! $device) {
            return;
        }

        if ($device->unpaired_at !== null) {
            $this->errorMessage = 'Perangkat sudah tidak terhubung.';
            return;
        }

        if (! in_array($action, ['approve_15', 'approve_30', 'reject'], true)) {
            return;
        }

        $message = $device->messages()->whereKey($messageId)->first();
        if (! $message) {
            return;
        }

        try {
            $chat->respondToTimeRequest($device, $message, $action);

            $title = match ($action) {
                'approve_15' => 'Tambahan +15 menit disetujui',
                'approve_30' => 'Tambahan +30 menit disetujui',
                default => 'Permintaan tambah waktu ditolak',
            };

            Notification::make()
                ->title($title)
                ->body('Balasan dikirim ke HP anak dan aturan telah disinkronkan.')
                ->success()
                ->send();

            $this->dispatch('pg-chat-widget-scroll');
        } catch (HttpResponseException $e) {
            $msg = $this->extractExceptionMessage($e, 'Gagal memproses permintaan tambah waktu.');
            $this->errorMessage = $msg;
            Notification::make()
                ->title('Tidak dapat diproses')
                ->body($msg)
                ->warning()
                ->send();
        }
    }

    public function render()
    {
        $device = $this->resolveDevice();
        $messages = collect();
        $unreadCount = 0;

        if ($device) {
            if ($this->open) {
                $messages = $this->loadMessages($device);
            } else {
                $unreadCount = $device->unreadChatCount();
            }
        }

        return view('livewire.device-chat-widget', [
            'device' => $device,
            'messages' => $messages,
            'unreadCount' => $unreadCount,
        ]);
    }

    private function resolveDevice(): ?Device
    {
        $userId = Auth::id();
        if (! $userId) {
            return null;
        }

        return Device::query()
            ->accessibleBy($userId)
            ->find($this->deviceId);
    }

    /**
     * @return Collection<int, Message>
     */
    private function loadMessages(Device $device): Collection
    {
        return $device->messages()
            ->where('created_at', '>=', now()->subDays(30))
            ->orderByDesc('id')
            ->limit(100)
            ->get()
            ->sortBy('id')
            ->values();
    }

    private function markUnreadAsRead(Device $device): void
    {
        $now = now();
        $cutoff = $now->copy()->subDays(30);

        $device->messages()
            ->where('sender', ChatService::SENDER_CHILD)
            ->where('created_at', '>=', $cutoff)
            ->whereNull('delivered_at')
            ->update(['delivered_at' => $now]);

        $device->messages()
            ->where('sender', ChatService::SENDER_CHILD)
            ->where('created_at', '>=', $cutoff)
            ->whereNull('read_at')
            ->update(['read_at' => $now]);
    }

    private function extractExceptionMessage(HttpResponseException $e, string $fallback): string
    {
        $response = $e->getResponse();
        if (method_exists($response, 'getData')) {
            $data = $response->getData(true);
            if (is_array($data) && ! empty($data['message'])) {
                return (string) $data['message'];
            }
        }

        return $fallback;
    }
}
