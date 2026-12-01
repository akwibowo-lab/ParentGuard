<?php

namespace App\Filament\Resources\Devices\Pages;

use App\Filament\Resources\Devices\DeviceResource;
use App\Models\Message;
use App\Services\ChatService;
use Filament\Notifications\Notification;
use Filament\Resources\Pages\Concerns\InteractsWithRecord;
use Filament\Resources\Pages\Page;
use Illuminate\Contracts\Support\Htmlable;
use Illuminate\Http\Exceptions\HttpResponseException;
use Illuminate\Support\Collection;
use Illuminate\Support\HtmlString;
use Illuminate\Support\Str;

class DeviceChat extends Page
{
    use InteractsWithRecord;

    protected static string $resource = DeviceResource::class;

    protected string $view = 'filament.resources.devices.pages.device-chat';

    public string $body = '';

    public ?string $errorMessage = null;

    public function mount(int|string $record): void
    {
        $this->record = $this->resolveRecord($record);
        $this->markUnreadAsRead();
    }

    public function getTitle(): string | Htmlable
    {
        return 'Chat: ' . $this->record->name;
    }

    public function getSubheading(): string | Htmlable | null
    {
        $isUnpaired = $this->record->unpaired_at !== null;
        $statusLabel = $isUnpaired
            ? 'Diputus'
            : ($this->record->last_seen_at ? 'Terhubung' : 'Menunggu Pairing');
        $badgeClass = $isUnpaired
            ? 'pg-badge pg-badge-danger'
            : ($this->record->last_seen_at ? 'pg-badge pg-badge-success' : 'pg-badge pg-badge-warning');

        return new HtmlString(sprintf(
            '<div class="pg-meta-row"><span class="%s">%s</span><span>Riwayat pesan 30 hari terakhir</span></div>',
            $badgeClass,
            e($statusLabel),
        ));
    }

    public function getBreadcrumbs(): array
    {
        return [
            DeviceResource::getUrl('view', ['record' => $this->record]) => '← ' . $this->record->name,
        ];
    }

    public function pollMessages(): void
    {
        $this->record->refresh();
        $this->markUnreadAsRead();
    }

    /**
     * @return Collection<int, Message>
     */
    public function getMessagesProperty(): Collection
    {
        return $this->record->messages()
            ->where('created_at', '>=', now()->subDays(30))
            ->orderByDesc('id')
            ->limit(100)
            ->get()
            ->sortBy('id')
            ->values();
    }

    public function sendMessage(ChatService $chat): void
    {
        $this->errorMessage = null;

        if ($this->record->unpaired_at !== null) {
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
                device: $this->record,
                sender: ChatService::SENDER_PARENT,
                type: ChatService::TYPE_TEXT,
                rawBody: $trimmed,
                clientUuid: Str::uuid()->toString(),
            );

            $this->body = '';
            $this->resetValidation('body');
            $this->dispatch('pg-chat-scroll');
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

        if ($this->record->unpaired_at !== null) {
            $this->errorMessage = 'Perangkat sudah tidak terhubung.';
            return;
        }

        if (! in_array($action, ['approve_15', 'approve_30', 'reject'], true)) {
            return;
        }

        $message = $this->record->messages()->whereKey($messageId)->first();
        if (! $message) {
            return;
        }

        try {
            $chat->respondToTimeRequest($this->record, $message, $action);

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

            $this->dispatch('pg-chat-scroll');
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

    private function markUnreadAsRead(): void
    {
        $now = now();
        $cutoff = $now->copy()->subDays(30);

        $this->record->messages()
            ->where('sender', ChatService::SENDER_CHILD)
            ->where('created_at', '>=', $cutoff)
            ->whereNull('delivered_at')
            ->update(['delivered_at' => $now]);

        $this->record->messages()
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
