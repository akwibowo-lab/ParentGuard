@php
    use App\Filament\Resources\Devices\DeviceActions;

    $dnsOptions = ['off' => 'Opportunistic (filter nonaktif)']
        + DeviceActions::VERIFIED_DNS_PRESETS
        + ['custom' => 'Kustom Private DNS Host (DoT)'];
@endphp

<x-filament-panels::page>
    <div class="pg-container-narrow pg-stack-lg">
        {{-- Koneksi & filter --}}
        <div class="pg-card">
            <div class="pg-card-head-bordered">
                <h2 class="pg-title-sm">Koneksi &amp; filter</h2>
                <p class="pg-subtitle">Filter web lewat Private DNS.</p>
            </div>

            <div class="pg-card-body">
                <div>
                    <label for="dnsPreset" class="pg-label">Mode filter DNS</label>
                    <select id="dnsPreset" wire:model.live="dnsPreset" class="pg-select">
                        @foreach ($dnsOptions as $value => $label)
                            <option value="{{ $value }}">{{ $label }}</option>
                        @endforeach
                    </select>
                </div>

                @if ($dnsPreset === 'custom')
                    <div>
                        <label for="dnsHost" class="pg-label">Host Private DNS (DoT)</label>
                        <input
                            id="dnsHost"
                            type="text"
                            wire:model="dnsHost"
                            placeholder="family.cloudflare-dns.com"
                            class="pg-input"
                        />
                        @error('dnsHost')
                            <p class="pg-error">{{ $message }}</p>
                        @enderror
                    </div>
                @endif
            </div>
        </div>

        {{-- Perangkat --}}
        <div class="pg-card">
            <div class="pg-card-head">
                <h2 class="pg-title-sm">Perangkat</h2>
                <p class="pg-subtitle">Keamanan dan pairing.</p>
            </div>

            <div class="pg-row-item">
                <div>
                    @php
                        $usbLocked = $this->record->applied_state['usb_debugging_locked'] ?? null;
                    @endphp
                    <div class="pg-row-title" style="display: flex; align-items: center; gap: 0.5rem;">
                        <span>Opsi pengembang &amp; USB debugging</span>
                        @if ($usbLocked === true)
                            <span class="pg-badge pg-badge-success">Terkunci</span>
                        @elseif ($usbLocked === false)
                            <span class="pg-badge pg-badge-warning">Terbuka</span>
                        @else
                            <span class="pg-badge pg-badge-gray">Belum dilaporkan</span>
                        @endif
                    </div>
                    <div class="pg-row-sub">Kunci atau buka akses ADB USB di HP anak</div>
                </div>
                <div style="display: flex; gap: 0.5rem;">
                    @if ($usbLocked === true)
                        <button type="button" wire:click="mountAction('unlockUsbDebugging')" class="pg-btn-secondary" style="min-height: 44px;">
                            Buka
                        </button>
                    @elseif ($usbLocked === false)
                        <button type="button" wire:click="mountAction('lockUsbDebugging')" class="pg-btn-secondary" style="min-height: 44px;">
                            Kunci
                        </button>
                    @else
                        <button type="button" wire:click="mountAction('unlockUsbDebugging')" class="pg-btn-secondary" style="min-height: 44px;">
                            Buka
                        </button>
                        <button type="button" wire:click="mountAction('lockUsbDebugging')" class="pg-btn-secondary" style="min-height: 44px;">
                            Kunci
                        </button>
                    @endif
                </div>
            </div>

            <div class="pg-row-item">
                <div>
                    @php
                        $frp = $this->record->effectiveDesiredState()['frp'];
                        $frpEnabled = (bool) ($frp['enabled'] ?? false);
                        $frpAccounts = $frp['accounts'] ?? [];
                    @endphp
                    <div class="pg-row-title" style="display: flex; align-items: center; gap: 0.5rem;">
                        <span>Factory Reset Protection (FRP)</span>
                        @if ($frpEnabled)
                            <span class="pg-badge pg-badge-success">Aktif ({{ count($frpAccounts) }} akun)</span>
                        @else
                            <span class="pg-badge pg-badge-gray">Nonaktif</span>
                        @endif
                    </div>
                    <div class="pg-row-sub">Kunci perangkat dengan akun Google orang tua jika di-reset via Recovery</div>
                </div>
                <button type="button" wire:click="mountAction('configureFrp')" class="pg-btn-secondary" style="min-height: 44px;">
                    Atur
                </button>
            </div>

            <div class="pg-row-item">
                <div>
                    <div class="pg-row-title">Token pairing baru</div>
                    <div class="pg-row-sub">Untuk menghubungkan ulang HP</div>
                </div>
                <button type="button" wire:click="mountAction('newPairingToken')" class="pg-btn-secondary">
                    Buat token
                </button>
            </div>
        </div>

        {{-- Zona berbahaya --}}
        <div class="pg-card-danger">
            <div class="pg-card-head">
                <h2 class="pg-title-danger">Zona berbahaya</h2>
                <p class="pg-subtitle">Tindakan ini tidak mudah dibatalkan.</p>
            </div>

            <div class="pg-row-item">
                <div class="pg-row-title">Putuskan hubungan HP</div>
                <button type="button" wire:click="mountAction('unpairDevice')" class="pg-btn-danger-outline">
                    Putus hubungan
                </button>
            </div>

            @if ($this->record->isOwnedBy(auth()->id()))
                <div class="pg-row-item">
                    <div class="pg-row-title">Hapus perangkat dari ParentGuard</div>
                    <button type="button" wire:click="mountAction('deleteDevice')" class="pg-btn-danger-outline">
                        Hapus
                    </button>
                </div>
            @endif
        </div>

        <div class="pg-actions-end">
            <button type="button" wire:click="saveSettings" class="pg-btn-primary">
                Simpan perubahan
            </button>
        </div>
    </div>
</x-filament-panels::page>
