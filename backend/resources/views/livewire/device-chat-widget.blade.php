@php
    use App\Filament\Resources\Devices\DeviceResource;

    $tz = auth()->user()?->timezone ?: 'Asia/Jakarta';
    $todayKey = now()->timezone($tz)->format('Y-m-d');
    $yesterdayKey = now()->timezone($tz)->subDay()->format('Y-m-d');
    $lastDateKey = null;
    $isUnpaired = $device ? ($device->unpaired_at !== null) : true;
@endphp

<div>
@if ($device)
    <div
        class="pg-chat-widget-root"
        x-data="{
            scrollBottom(force = false) {
                const el = this.$refs.widgetList;
                if (!el) return;
                const near = (el.scrollHeight - el.scrollTop - el.clientHeight) < 120;
                if (force || near) {
                    el.scrollTop = el.scrollHeight;
                }
            }
        }"
        @keydown.escape.window="if ($wire.open) { $wire.close(); }"
        @pg-chat-widget-scroll.window="$nextTick(() => scrollBottom(true))"
    >
        @if ($open)
            <section
                class="pg-chat-popover"
                role="dialog"
                aria-label="Chat dengan {{ $device->name }}"
                wire:poll.5s="pollMessages"
                x-init="$nextTick(() => scrollBottom(true))"
            >
                <header class="pg-chat-popover-head">
                    <div class="pg-chat-popover-title-wrap">
                        <div class="pg-chat-popover-title">{{ $device->name }}</div>
                        <div class="pg-chat-popover-sub">
                            {{ $isUnpaired ? 'Diputus' : ($device->last_seen_at ? 'Terhubung · Riwayat 30 hari' : 'Menunggu Pairing') }}
                        </div>
                    </div>
                    <div class="pg-chat-popover-head-actions">
                        <a
                            href="{{ DeviceResource::getUrl('chat', ['record' => $device]) }}"
                            class="pg-chat-popover-icon-btn"
                            title="Buka halaman penuh"
                            aria-label="Buka chat {{ $device->name }} di halaman penuh"
                        >
                            <svg width="18" height="18" viewBox="0 0 24 24" fill="none" aria-hidden="true">
                                <path d="M13.5 6H5.25A2.25 2.25 0 0 0 3 8.25v10.5A2.25 2.25 0 0 0 5.25 21h10.5A2.25 2.25 0 0 0 18 18.75V10.5m-10.5 6L21 3m0 0h-5.25M21 3v5.25" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" />
                            </svg>
                        </a>
                        <button
                            type="button"
                            wire:click="close"
                            class="pg-chat-popover-icon-btn"
                            title="Tutup chat"
                            aria-label="Tutup jendela chat"
                        >
                            <svg width="18" height="18" viewBox="0 0 20 20" fill="none" aria-hidden="true">
                                <path d="M5 5L15 15M15 5L5 15" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" />
                            </svg>
                        </button>
                    </div>
                </header>

                @if ($errorMessage)
                    <div class="pg-chat-popover-alert" role="alert">
                        {{ $errorMessage }}
                    </div>
                @endif

                <div class="pg-chat-popover-body" x-ref="widgetList" role="log" aria-live="polite" aria-label="Riwayat pesan">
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

                        <div class="pg-chat-row {{ $isParent ? 'pg-chat-row-parent' : 'pg-chat-row-child' }}">
                            @if ($msg->type === 'time_request')
                                @php
                                    $reqStatus = (string) ($meta['status'] ?? 'pending');
                                    $appName = (string) ($meta['app_name'] ?? ($meta['package'] ?? 'Aplikasi'));
                                    $approvedMinutes = (int) ($meta['minutes'] ?? 0);
                                @endphp
                                <div class="pg-chat-time-card" style="max-width: 100%;">
                                    <div class="pg-chat-time-head">
                                        <span class="pg-badge pg-badge-warning">Minta Tambah Waktu</span>
                                        <span class="pg-chat-time-app">{{ $appName }}</span>
                                    </div>
                                    <p class="pg-chat-body">{{ $msg->body }}</p>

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

                                    <div class="pg-chat-stamp">{{ $localTime?->format('H:i') }}</div>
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
                            <p class="pg-row-title">Belum ada pesan dalam 30 hari terakhir.</p>
                            <p class="pg-subtitle">Kirim pesan pertama ke {{ $device->name }} di bawah.</p>
                        </div>
                    @endforelse
                </div>

                <form
                    wire:submit="sendMessage"
                    class="pg-chat-popover-foot"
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
                        <label for="widgetChatBody" class="pg-label-sm" style="margin: 0;">Pesan</label>
                        <span class="pg-label-sm" style="margin: 0;" x-text="(draft ? draft.length : 0) + ' / 500'">0 / 500</span>
                    </div>
                    <div class="pg-chat-popover-input-row">
                        <textarea
                            id="widgetChatBody"
                            wire:model="body"
                            x-on:keydown="submitOnEnter($event)"
                            rows="1"
                            maxlength="500"
                            placeholder="{{ $isUnpaired ? 'Perangkat diputus.' : 'Ketik pesan...' }}"
                            class="pg-input pg-chat-popover-textarea"
                            @disabled($isUnpaired)
                        ></textarea>
                        <button
                            type="submit"
                            class="pg-btn-primary pg-chat-popover-send"
                            wire:loading.attr="disabled"
                            wire:target="sendMessage"
                            @disabled($isUnpaired)
                        >
                            <span wire:loading.remove wire:target="sendMessage">Kirim</span>
                            <span wire:loading wire:target="sendMessage">...</span>
                        </button>
                    </div>
                    @error('body')
                        <p class="pg-error">{{ $message }}</p>
                    @enderror
                </form>
            </section>
        @endif

        <div @if (! $open) wire:poll.15s @endif>
            <button
                type="button"
                wire:click="toggle"
                class="pg-chat-fab {{ $open ? 'is-open' : '' }}"
                aria-expanded="{{ $open ? 'true' : 'false' }}"
                aria-label="{{ $open ? 'Tutup chat' : ($unreadCount > 0 ? "Buka chat dengan {$device->name} ({$unreadCount} pesan belum dibaca)" : "Buka chat dengan {$device->name}") }}"
                title="{{ $open ? 'Tutup chat' : "Chat dengan {$device->name}" }}"
            >
                @if ($open)
                    <svg class="pg-chat-fab-icon" width="24" height="24" viewBox="0 0 24 24" fill="none" aria-hidden="true">
                        <path d="M6 6L18 18M18 6L6 18" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" />
                    </svg>
                @else
                    <svg class="pg-chat-fab-icon" width="24" height="24" viewBox="0 0 24 24" fill="none" aria-hidden="true">
                        <path
                            d="M7.5 8.25h9m-9 3H12m-9.75 1.51c0 1.6 1.123 2.994 2.707 3.227 1.129.166 2.27.293 3.423.379.35.026.67.21.865.501L12 21l2.755-4.133a1.14 1.14 0 0 1 .865-.501 48.172 48.172 0 0 0 3.423-.379c1.584-.233 2.707-1.626 2.707-3.228V6.741c0-1.602-1.123-2.995-2.707-3.228A48.394 48.394 0 0 0 12 3c-2.392 0-4.744.175-7.043.513C3.373 3.746 2.25 5.14 2.25 6.741v6.018Z"
                            stroke="currentColor"
                            stroke-width="1.8"
                            stroke-linecap="round"
                            stroke-linejoin="round"
                        />
                    </svg>
                    <span class="pg-chat-fab-label">Chat</span>
                    @if ($unreadCount > 0)
                        <span class="pg-chat-fab-badge" aria-hidden="true">{{ $unreadCount > 99 ? '99+' : $unreadCount }}</span>
                    @endif
                @endif
            </button>
        </div>
    </div>
@endif
</div>
