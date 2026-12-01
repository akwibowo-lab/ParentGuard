@php
    use App\Filament\Resources\Devices\DeviceResource;

    $appliedWf = $this->record->applied_state['web_filter'] ?? null;
    $chromeInstalled = is_array($appliedWf) ? ($appliedWf['chrome_installed'] ?? true) : true;
    $suspendedBrowsers = is_array($appliedWf) ? ($appliedWf['other_browsers_suspended'] ?? []) : [];
    $desiredVersion = (int) $this->record->desired_version;
    $appliedVersion = (int) $this->record->applied_version;
    $previewJson = json_encode($this->previewChromePolicy(), JSON_PRETTY_PRINT | JSON_UNESCAPED_SLASHES);
@endphp

<x-filament-panels::page>
    <div class="pg-container-narrow pg-stack-lg">
        @if (! $chromeInstalled)
            <div class="pg-card" style="border-color: #ef4444;">
                <div class="pg-row-item">
                    <div>
                        <div class="pg-row-title" style="color: #dc2626;">Google Chrome tidak terdeteksi / nonaktif di HP anak</div>
                        <div class="pg-row-sub">Kebijakan filter situs web memerlukan Google Chrome terpasang dan aktif.</div>
                    </div>
                </div>
            </div>
        @endif

        <div class="pg-card">
            <div class="pg-row-item">
                <div>
                    <div class="pg-row-title">Status penerapan di HP</div>
                    <div class="pg-row-sub">
                        Target server v{{ $desiredVersion }} ·
                        @if (is_array($appliedWf))
                            Diterapkan di HP v{{ $appliedVersion }} (mode: {{ $appliedWf['mode'] ?? 'off' }}, {{ count($appliedWf['domains'] ?? []) }} domain)
                            @if (! empty($suspendedBrowsers))
                                · Browser lain disuspend: {{ implode(', ', $suspendedBrowsers) }}
                            @endif
                        @else
                            Belum ada laporan penerapan dari HP
                        @endif
                    </div>
                </div>
                <span class="pg-badge {{ is_array($appliedWf) && $desiredVersion <= $appliedVersion ? 'pg-badge-success' : 'pg-badge-warning' }}">
                    {{ is_array($appliedWf) && $desiredVersion <= $appliedVersion ? 'Sinkron' : 'Menunggu HP sinkron' }}
                </span>
            </div>
        </div>

        <form wire:submit="saveWebFilter" class="pg-card">
            <div class="pg-card-body pg-stack-md">
                <div>
                    <label for="wfMode" class="pg-label">Mode filter situs</label>
                    <select id="wfMode" wire:model.live="mode" class="pg-select">
                        <option value="off">Nonaktif (semua situs diizinkan)</option>
                        <option value="block">Blokir (blokir hanya domain di daftar)</option>
                        <option value="allow">Whitelist (hanya izinkan domain di daftar)</option>
                    </select>
                </div>

                @if ($mode === 'allow')
                    <div style="padding: 0.75rem 1rem; border-radius: 0.5rem; background: rgba(245, 158, 11, 0.12); border: 1px solid rgba(245, 158, 11, 0.4);">
                        <div class="pg-row-title">Peringatan Mode Whitelist</div>
                        <div class="pg-row-sub">Semua situs selain daftar di bawah akan diblokir di Chrome (`URLBlocklist = ["*"]`).</div>
                        <button type="button" wire:click="addEssentialDomains" class="pg-btn-secondary" style="margin-top: 0.5rem;">
                            Tambah domain esensial (Google, Classroom, Wikipedia, Kemdikbud)
                        </button>
                    </div>
                @endif

                <div class="pg-section-divider">
                    <label for="newDomain" class="pg-label">Tambah domain (otomatis mencakup subdomain)</label>
                    <div style="display: flex; gap: 0.5rem;">
                        <input
                            id="newDomain"
                            type="text"
                            wire:model="newDomain"
                            placeholder="contoh: tiktok.com"
                            class="pg-input"
                        />
                        <button type="button" wire:click="addDomain" class="pg-btn-secondary">Tambah</button>
                    </div>
                    @error('newDomain')
                        <p class="pg-error">{{ $message }}</p>
                    @enderror
                </div>

                <div>
                    <label for="bulkDomains" class="pg-label-sm">Impor daftar teks (pisahkan dengan baris baru atau koma)</label>
                    <div style="display: flex; gap: 0.5rem; align-items: flex-start;">
                        <textarea id="bulkDomains" wire:model="bulkDomains" rows="2" class="pg-input" placeholder="example.com&#10;badsite.org"></textarea>
                        <button type="button" wire:click="importBulkDomains" class="pg-btn-secondary">Impor</button>
                    </div>
                </div>

                @if (! empty($domains))
                    <div class="pg-stack-sm">
                        <div class="pg-label-sm">Daftar domain ({{ count($domains) }})</div>
                        <div style="display: flex; flex-wrap: wrap; gap: 0.5rem;">
                            @foreach ($domains as $d)
                                <span class="pg-badge pg-badge-gray" style="display: inline-flex; align-items: center; gap: 0.35rem;">
                                    {{ $d }}
                                    <button type="button" wire:click="removeDomain('{{ $d }}')" style="font-weight: 700; cursor: pointer;">×</button>
                                </span>
                            @endforeach
                        </div>
                    </div>
                @endif

                <div class="pg-section-divider pg-stack-sm">
                    <div class="pg-label">Kebijakan pendukung Chrome &amp; browser lain</div>
                    <label style="display: flex; align-items: center; gap: 0.5rem;">
                        <input type="checkbox" wire:model.live="disableIncognito" />
                        <span>Matikan mode Incognito (`IncognitoModeAvailability = 1`)</span>
                    </label>
                    <label style="display: flex; align-items: center; gap: 0.5rem;">
                        <input type="checkbox" wire:model.live="disableDoh" />
                        <span>Matikan DNS-over-HTTPS bawaan Chrome (`DnsOverHttpsMode = "off"`) agar filter DNS tidak dilewati</span>
                    </label>
                    <label style="display: flex; align-items: center; gap: 0.5rem;">
                        <input type="checkbox" wire:model.live="forceSafeSearch" />
                        <span>Paksa Google SafeSearch (`ForceGoogleSafeSearch = true`)</span>
                    </label>
                    <label style="display: flex; align-items: center; gap: 0.5rem;">
                        <input type="checkbox" wire:model.live="suspendOtherBrowsers" />
                        <span>Suspend / sembunyikan browser lain (Samsung Internet, Opera, Firefox, Edge, dll.)</span>
                    </label>
                </div>

                <div class="pg-section-divider">
                    <div class="pg-label-sm">Pratinjau kebijakan Chrome yang akan dikirim</div>
                    <pre style="font-size: 0.75rem; padding: 0.75rem; border-radius: 0.5rem; background: var(--pg-bg); overflow-x: auto;">{{ $previewJson }}</pre>
                </div>

                <div class="pg-row-sub" style="padding-top: 0.5rem;">
                    <strong>Catatan batas:</strong> Filter ini hanya berlaku di Google Chrome (dan browser lain dapat disuspend). Tidak mencakup browser di dalam aplikasi lain (WebView) atau aplikasi yang memakai jaringan sendiri.
                </div>
            </div>

            <div class="pg-card-footer">
                <a href="{{ DeviceResource::getUrl('view', ['record' => $this->record]) }}" class="pg-btn-secondary">Batal</a>
                <button type="submit" class="pg-btn-primary">Simpan filter situs</button>
            </div>
        </form>
    </div>
</x-filament-panels::page>
