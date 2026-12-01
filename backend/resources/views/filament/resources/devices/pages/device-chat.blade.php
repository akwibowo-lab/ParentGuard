@php
    $device = $this->record;
    $messages = $this->messages;
    $tz = auth()->user()?->timezone ?: 'Asia/Jakarta';
    $isUnpaired = $device->unpaired_at !== null;
    $lastDateKey = null;
    $todayKey = now()->timezone($tz)->format('Y-m-d');
    $yesterdayKey = now()->timezone($tz)->subDay()->format('Y-m-d');
@endphp

<x-filament-panels::page>
    <div
        class="pg-container-narrow pg-stack-md"
        wire:poll.5s="pollMessages"
        x-data="{
            lastCount: {{ $messages->count() }},
            scrollToBottom(force = false) {
                const el = this.$refs.chatList;
                if (!el) return;
                const nearBottom = (el.scrollHeight - el.scrollTop - el.clientHeight) < 120;
                if (force || nearBottom) {
                    el.scrollTop = el.scrollHeight;
                }
            },
            init() {
                this.$nextTick(() => this.scrollToBottom(true));
                new MutationObserver(() => {
                    const count = this.$refs.chatList ? this.$refs.chatList.querySelectorAll('[data-msg-id]').length : 0;
                    if (count !== this.lastCount) {
                        this.lastCount = count;
                        this.scrollToBottom(false);
                    }
                }).observe(this.$refs.chatList, { childList: true, subtree: true });
            }
        }"
        @pg-chat-scroll.window="$nextTick(() => scrollToBottom(true))"
    >
        @if ($errorMessage)
            <div class="pg-notice pg-notice-warning" role="alert">
                {{ $errorMessage }}
            </div>
        @endif

        <div class="pg-card pg-chat-shell">
            <div class="pg-chat-header">
                <div>
                    <h2 class="pg-title-sm">Percakapan dengan {{ $device->name }}</h2>
                    <p class="pg-subtitle" style="margin-top: 0.125rem;">
                        Pembaruan otomatis setiap 5 detik. Pesan teks polos hingga 500 karakter.
                    </p>
                </div>
                <span class="pg-badge pg-badge-gray" wire:loading.remove wire:target="pollMessages">
                    {{ $messages->count() }} pesan
                </span>
                <span class="pg-badge pg-badge-gray" wire:loading wire:target="pollMessages">
                    Memuat...
                </span>
            </div>

            <div class="pg-chat-messages" x-ref="chatList" role="log" aria-live="polite" aria-label="Riwayat pesan chat">
                @forelse ($messages as $msg)
                    @php
                        $localTime = $msg->created_at?->timezone($tz);
                        $dateKey = $localTime?->format('Y-m-d');
                        $dateLabel = match ($dateKey) {
                            $todayKey => 'Hari ini',
                            $yesterdayKey => 'Kemarin',
                            default => $localTime?->locale('id')->translatedFormat('d M Y') ?? '',
                        };
                        $isParent = $msg->sender === 'parent';
                        $meta = is_array($msg->meta) ? $msg->meta : [];
                    @endphp

                    @if ($dateKey && $dateKey !== $lastDateKey)
                        @php $lastDateKey = $dateKey; @endphp
                        <div class="pg-chat-date-sep">
                            <span>{{ $dateLabel }}</span>
                        </div>
                    @endif

                    <div
                        data-msg-id="{{ $msg->id }}"
                        class="pg-chat-row {{ $isParent ? 'pg-chat-row-parent' : 'pg-chat-row-child' }}"
                    >
                        @if ($msg->type === 'time_request')
                            @php
                                $reqStatus = (string) ($meta['status'] ?? 'pending');
                                $appName = (string) ($meta['app_name'] ?? ($meta['package'] ?? 'Aplikasi'));
                                $approvedMinutes = (int) ($meta['minutes'] ?? 0);
                            @endphp
                            <div class="pg-chat-time-card">
                                <div class="pg-chat-time-head">
                                    <span class="pg-badge pg-badge-warning">Permintaan Tambah Waktu</span>
                                    <span class="pg-chat-time-app">{{ $appName }}</span>
                                </div>
                                <p class="pg-chat-body">{{ $msg->body }}</p>

                                @if (isset($meta['daily_limit_minutes']))
                                    <p class="pg-chat-meta-note">
                                        Batas harian saat diminta: {{ (int) $meta['daily_limit_minutes'] }} menit
                                    </p>
                                @endif

                                @if ($reqStatus === 'pending' && ! $isUnpaired)
                                    <div class="pg-chat-time-actions">
                                        <button
                                            type="button"
                                            wire:click="respondTimeRequest({{ $msg->id }}, 'approve_15')"
                                            wire:loading.attr="disabled"
                                            wire:target="respondTimeRequest"
                                            class="pg-btn-primary pg-chat-action-btn"
                                        >
                                            Setujui +15 mnt
                                        </button>
                                        <button
                                            type="button"
                                            wire:click="respondTimeRequest({{ $msg->id }}, 'approve_30')"
                                            wire:loading.attr="disabled"
                                            wire:target="respondTimeRequest"
                                            class="pg-btn-secondary pg-chat-action-btn"
                                        >
                                            Setujui +30 mnt
                                        </button>
                                        <button
                                            type="button"
                                            wire:click="respondTimeRequest({{ $msg->id }}, 'reject')"
                                            wire:loading.attr="disabled"
                                            wire:target="respondTimeRequest"
                                            class="pg-btn-danger-outline pg-chat-action-btn"
                                        >
                                            Tolak
                                        </button>
                                    </div>
                                @elseif ($reqStatus === 'approved')
                                    <div class="pg-chat-time-status">
                                        <span class="pg-badge pg-badge-success">Disetujui +{{ $approvedMinutes }} menit</span>
                                    </div>
                                @elseif ($reqStatus === 'rejected')
                                    <div class="pg-chat-time-status">
                                        <span class="pg-badge pg-badge-danger">Ditolak</span>
                                    </div>
                                @endif

                                <div class="pg-chat-stamp">
                                    {{ $localTime?->format('H:i') }}
                                </div>
                            </div>
                        @else
                            <div class="pg-chat-bubble {{ $isParent ? 'pg-chat-bubble-parent' : 'pg-chat-bubble-child' }}">
                                @if ($msg->type === 'time_reply')
                                    <div class="pg-chat-reply-tag">
                                        {{ ($meta['status'] ?? '') === 'approved' ? 'Perpanjangan Disetujui' : 'Perpanjangan Ditolak' }}
                                    </div>
                                @endif
                                <p class="pg-chat-body">{{ $msg->body }}</p>
                                <div class="pg-chat-stamp {{ $isParent ? 'pg-chat-stamp-parent' : '' }}">
                                    <span>{{ $localTime?->format('H:i') }}</span>
                                    @if ($isParent)
                                        <span>
                                            @if ($msg->read_at)
                                                · Dibaca
                                            @elseif ($msg->delivered_at)
                                                · Diterima
                                            @else
                                                · Terkirim
                                            @endif
                                        </span>
                                    @endif
                                </div>
                            </div>
                        @endif
                    </div>
                @empty
                    <div class="pg-chat-empty">
                        <p class="pg-row-title">Belum ada percakapan dalam 30 hari terakhir.</p>
                        <p class="pg-subtitle">
                            Kirim pesan pertama ke {{ $device->name }} melalui kolom di bawah, atau tunggu anak mengirim pesan dari aplikasinya.
                        </p>
                    </div>
                @endforelse
            </div>

            <form
                wire:submit="sendMessage"
                class="pg-chat-composer"
                x-data="{
                    draft: $wire.entangle('body'),
                    submitOnEnter(e) {
                        if (e.key === 'Enter' && !e.shiftKey) {
                            e.preventDefault();
                            if ((this.draft || '').trim().length > 0) {
                                $wire.sendMessage();
                            }
                        }
                    }
                }"
            >
                <div class="pg-chat-composer-label-row">
                    <label for="chatBody" class="pg-label-sm" style="margin: 0;">
                        Tulis pesan ke {{ $device->name }}
                    </label>
                    <span class="pg-label-sm" style="margin: 0;" x-text="(draft ? draft.length : 0) + ' / 500'">
                        0 / 500
                    </span>
                </div>

                <div class="pg-chat-composer-row">
                    <textarea
                        id="chatBody"
                        wire:model="body"
                        x-on:keydown="submitOnEnter($event)"
                        rows="2"
                        maxlength="500"
                        placeholder="{{ $isUnpaired ? 'Perangkat sudah tidak terhubung.' : 'Ketik pesan untuk anak... (Enter kirim, Shift+Enter baris baru)' }}"
                        class="pg-input pg-chat-textarea"
                        @disabled($isUnpaired)
                    ></textarea>
                    <button
                        type="submit"
                        class="pg-btn-primary pg-chat-send-btn"
                        wire:loading.attr="disabled"
                        wire:target="sendMessage"
                        @disabled($isUnpaired)
                    >
                        <span wire:loading.remove wire:target="sendMessage">Kirim</span>
                        <span wire:loading wire:target="sendMessage">Mengirim...</span>
                    </button>
                </div>

                @error('body')
                    <p class="pg-error">{{ $message }}</p>
                @enderror
            </form>
        </div>
    </div>
</x-filament-panels::page>
