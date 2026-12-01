@php
    use App\Filament\Resources\Devices\DeviceResource;
    $device = $this->record;
@endphp

<x-filament-panels::page>
    <div class="pg-stack-lg" wire:poll.5s="refreshConnectionStatus">
        @if ($this->isConnected)
            <div class="pg-card">
                <div class="pg-card-head pg-stack-sm">
                    <div class="pg-meta-row">
                        <span class="pg-badge pg-badge-success">Terhubung</span>
                        <span>{{ $device->name }}</span>
                    </div>
                    <h2 class="pg-title-sm">HP Anak sudah terhubung</h2>
                    <p class="pg-subtitle">
                        Terakhir sinkron:
                        {{ $device->last_seen_at?->timezone('Asia/Jakarta')->format('d M Y, H:i') }} WIB.
                        Kode pairing sebelumnya sudah hangus otomatis.
                    </p>
                </div>
                <div class="pg-card-body" style="display: flex; flex-wrap: wrap; gap: 0.75rem; padding: 1.25rem;">
                    <x-filament::button
                        tag="a"
                        :href="DeviceResource::getUrl('view', ['record' => $device])"
                        color="primary"
                        style="min-height: 44px;"
                    >
                        Buka Detail HP
                    </x-filament::button>

                    <x-filament::button
                        wire:click="generateNewCode"
                        color="gray"
                        outlined
                        style="min-height: 44px;"
                    >
                        Hubungkan Ulang (Buat Kode Baru)
                    </x-filament::button>
                </div>
            </div>
        @else
            <div class="pg-card">
                <div class="pg-card-head pg-stack-sm">
                    <div class="pg-meta-row">
                        <span class="pg-badge pg-badge-warning">Menunggu Pindai QR</span>
                        <span>Berlaku hingga {{ $this->expiresAtLabel ?? '10 menit' }}</span>
                    </div>
                    <h2 class="pg-title-sm">Pindai QR dari HP Anak</h2>
                    <p class="pg-subtitle">
                        Buka aplikasi ParentGuard di HP anak, masuk ke Dashboard Orang Tua, lalu ketuk "Pindai QR" pada kartu ParentGuard Cloud.
                    </p>
                </div>

                <div class="pg-card-body" style="padding: 1.5rem; display: flex; flex-direction: column; align-items: center; gap: 1.25rem;">
                    @if ($this->qrSvg)
                        <div
                            style="background: #ffffff; padding: 1rem; border-radius: 12px; border: 1px solid #e7e5e4; max-width: 260px; width: 100%;"
                            role="img"
                            aria-label="Kode QR pairing sekali pakai untuk {{ $device->name }}"
                        >
                            {!! $this->qrSvg !!}
                        </div>
                    @endif

                    <div style="text-align: center; width: 100%; max-width: 360px;">
                        <p style="font-size: 0.875rem; color: #78716c; margin-bottom: 0.375rem;">
                            Kode cadangan (jika kamera tidak bisa memindai):
                        </p>
                        <div
                            style="font-family: ui-monospace, SFMono-Regular, Menlo, monospace; font-size: 1.375rem; font-weight: 700; letter-spacing: 0.12em; padding: 0.75rem 1rem; border-radius: 8px; border: 1px solid #d6d3d1; background: rgba(120, 113, 108, 0.08); user-select: all;"
                            data-testid="pairing-manual-code"
                        >
                            {{ $this->formattedCode }}
                        </div>
                        <p style="font-size: 0.75rem; color: #78716c; margin-top: 0.5rem;">
                            Kode sekali pakai ini kadaluarsa dalam 10 menit. Token permanen dibuat otomatis setelah pindai berhasil dan tidak pernah ditampilkan.
                        </p>
                    </div>

                    <div style="display: flex; flex-wrap: wrap; gap: 0.75rem; justify-content: center;">
                        <x-filament::button
                            wire:click="generateNewCode"
                            wire:loading.attr="disabled"
                            color="gray"
                            outlined
                            icon="heroicon-o-arrow-path"
                            style="min-height: 44px;"
                        >
                            Buat kode baru
                        </x-filament::button>

                        <x-filament::button
                            tag="a"
                            :href="DeviceResource::getUrl('view', ['record' => $device])"
                            color="primary"
                            style="min-height: 44px;"
                        >
                            Kembali ke Detail HP
                        </x-filament::button>
                    </div>
                </div>
            </div>
        @endif
    </div>
</x-filament-panels::page>
