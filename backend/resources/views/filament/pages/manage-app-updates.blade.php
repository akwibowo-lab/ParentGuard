<x-filament-panels::page>
    <div class="pg-container-narrow pg-stack-lg">
        <div style="display: flex; gap: 0.5rem; border-bottom: 1px solid rgba(148, 163, 184, 0.2); padding-bottom: 0.75rem;">
            <button
                type="button"
                wire:click="setTab('child')"
                class="{{ $activeTab === 'child' ? 'pg-btn-primary' : 'pg-btn-secondary' }}"
                style="min-height: 44px;">
                ParentGuard Anak
            </button>
            <button
                type="button"
                wire:click="setTab('admin')"
                class="{{ $activeTab === 'admin' ? 'pg-btn-primary' : 'pg-btn-secondary' }}"
                style="min-height: 44px;">
                ParentGuard Admin
            </button>
        </div>

        @php
            $hasPendingUpdates = $this->hasPendingUpdates;
        @endphp

        <div style="display: flex; flex-wrap: wrap; gap: 0.5rem;">
            <button
                type="button"
                wire:click="checkUpdatesForActiveTab"
                class="pg-btn-primary"
                style="min-height: 44px; background-color: #dc2626; border-color: #dc2626; color: #ffffff;">
                Periksa Update
            </button>
            <button
                type="button"
                wire:click="installUpdatesForActiveTab"
                @disabled(! $hasPendingUpdates)
                class="pg-btn-primary"
                style="min-height: 44px; {{ $hasPendingUpdates
                    ? 'background-color: #16a34a; border-color: #16a34a; color: #ffffff;'
                    : 'background-color: rgba(148, 163, 184, 0.22); border-color: rgba(148, 163, 184, 0.25); color: rgba(148, 163, 184, 0.65); cursor: not-allowed;' }}">
                Install
            </button>
        </div>

        @if ($activeTab === 'child')
            <div class="pg-card" wire:poll.5s>
                <div class="pg-card-head-bordered">
                    <h2 class="pg-title-sm">Versi Terpasang per Perangkat Anak</h2>
                </div>
                <div style="overflow-x: auto; padding: 0.5rem 1rem 1rem;">
                    <table style="width: 100%; border-collapse: collapse; text-align: left; font-size: 0.875rem;">
                        <thead>
                            <tr style="border-bottom: 1px solid rgba(148, 163, 184, 0.25); color: #94a3b8; font-size: 0.75rem; text-transform: uppercase;">
                                <th style="padding: 0.65rem 0.75rem;">Perangkat</th>
                                <th style="padding: 0.65rem 0.75rem;">Versi Terpasang</th>
                                <th style="padding: 0.65rem 0.75rem;">Status OTA</th>
                                <th style="padding: 0.65rem 0.75rem;">Diperbarui</th>
                            </tr>
                        </thead>
                        <tbody>
                            @forelse ($this->devices as $device)
                                <tr style="border-bottom: 1px solid rgba(148, 163, 184, 0.14);">
                                    <td style="padding: 0.75rem; font-weight: 600;">{{ $device->name }}</td>
                                    <td style="padding: 0.75rem;">
                                        @if ($device->app_version_name || $device->app_version_code)
                                            v{{ $device->app_version_name ?? $device->app_version_code }}
                                        @else
                                            <span class="pg-helper" style="margin: 0;">Belum dilaporkan</span>
                                        @endif
                                    </td>
                                    <td style="padding: 0.75rem;">
                                        @php
                                            $otaLabel = match ($device->ota_status) {
                                                'up_to_date' => 'Up to date',
                                                'downloading' => 'Mengunduh...',
                                                'downloaded' => 'Siap dipasang',
                                                'installing' => 'Memasang...',
                                                'installed' => 'Terpasang',
                                                'failed' => 'Gagal',
                                                default => '—',
                                            };
                                            $otaBadge = match ($device->ota_status) {
                                                'up_to_date', 'installed' => 'pg-badge pg-badge-success',
                                                'failed' => 'pg-badge pg-badge-danger',
                                                'downloading', 'downloaded', 'installing' => 'pg-badge pg-badge-warning',
                                                default => '',
                                            };
                                        @endphp
                                        @if ($otaBadge)
                                            <span class="{{ $otaBadge }}">{{ $otaLabel }}</span>
                                        @else
                                            {{ $otaLabel }}
                                        @endif
                                        @if ($device->ota_message)
                                            <span class="pg-helper" style="margin: 0; margin-left: 0.35rem;">{{ $device->ota_message }}</span>
                                        @endif
                                    </td>
                                    <td style="padding: 0.75rem; color: #94a3b8;">
                                        {{ $device->ota_updated_at?->diffForHumans() ?? '—' }}
                                    </td>
                                </tr>
                            @empty
                                <tr>
                                    <td colspan="4" style="padding: 1rem; text-align: center; color: #94a3b8;">Belum ada perangkat anak terdaftar.</td>
                                </tr>
                            @endforelse
                        </tbody>
                    </table>
                </div>
            </div>
        @else
            <div class="pg-card" wire:poll.5s>
                <div class="pg-card-head-bordered">
                    <h2 class="pg-title-sm">Perangkat Admin Terdaftar</h2>
                </div>
                <div style="overflow-x: auto; padding: 0.5rem 1rem 1rem;">
                    <table style="width: 100%; border-collapse: collapse; text-align: left; font-size: 0.875rem;">
                        <thead>
                            <tr style="border-bottom: 1px solid rgba(148, 163, 184, 0.25); color: #94a3b8; font-size: 0.75rem; text-transform: uppercase;">
                                <th style="padding: 0.65rem 0.75rem;">Perangkat</th>
                                <th style="padding: 0.65rem 0.75rem;">Versi Terpasang</th>
                                <th style="padding: 0.65rem 0.75rem;">Terakhir Aktif</th>
                            </tr>
                        </thead>
                        <tbody>
                            @forelse ($this->adminDevices as $adminDev)
                                <tr style="border-bottom: 1px solid rgba(148, 163, 184, 0.14);">
                                    <td style="padding: 0.75rem; font-weight: 600;">{{ $adminDev->device_name ?: 'Perangkat Admin' }}</td>
                                    <td style="padding: 0.75rem;">
                                        @if ($adminDev->app_version)
                                            <span class="pg-badge pg-badge-success">v{{ $adminDev->app_version }}</span>
                                        @else
                                            <span class="pg-helper" style="margin: 0;">Belum dilaporkan</span>
                                        @endif
                                    </td>
                                    <td style="padding: 0.75rem; color: #94a3b8;">
                                        {{ ($adminDev->last_used_at ?? $adminDev->updated_at)?->diffForHumans() ?? '—' }}
                                    </td>
                                </tr>
                            @empty
                                <tr>
                                    <td colspan="3" style="padding: 1rem; text-align: center; color: #94a3b8;">Belum ada perangkat admin terdaftar (login & izinkan notifikasi di app ParentGuard Admin).</td>
                                </tr>
                            @endforelse
                        </tbody>
                    </table>
                </div>
            </div>
        @endif

        @php
            $tabReleases = $activeTab === 'admin' ? $this->adminReleases : $this->childReleases;
        @endphp

        <div class="pg-card">
            <div class="pg-card-head-bordered">
                <h2 class="pg-title-sm">Riwayat Rilis APK ({{ $activeTab === 'admin' ? 'ParentGuard Admin' : 'ParentGuard Anak' }})</h2>
            </div>
            <div style="overflow-x: auto; padding: 0.5rem 1rem 1rem;">
                <table style="width: 100%; border-collapse: collapse; text-align: left; font-size: 0.875rem;">
                    <thead>
                        <tr style="border-bottom: 1px solid rgba(148, 163, 184, 0.25); color: #94a3b8; font-size: 0.75rem; text-transform: uppercase;">
                            <th style="padding: 0.65rem 0.75rem;">Versi</th>
                            <th style="padding: 0.65rem 0.75rem;">Kanal</th>
                            <th style="padding: 0.65rem 0.75rem;">Ukuran</th>
                            <th style="padding: 0.65rem 0.75rem;">SHA-256</th>
                            <th style="padding: 0.65rem 0.75rem;">Catatan</th>
                            <th style="padding: 0.65rem 0.75rem;">Aksi</th>
                        </tr>
                    </thead>
                    <tbody>
                        @forelse ($tabReleases as $release)
                            <tr style="border-bottom: 1px solid rgba(148, 163, 184, 0.14);">
                                <td style="padding: 0.75rem; font-weight: 600;">
                                    v{{ $release->version_name }}
                                    @if ($release->mandatory)
                                        <span class="pg-badge pg-badge-danger" style="margin-left: 0.25rem;">Wajib</span>
                                    @endif
                                </td>
                                <td style="padding: 0.75rem;">{{ $release->channel }}</td>
                                <td style="padding: 0.75rem;">{{ number_format($release->size / 1048576, 2) }} MB</td>
                                <td style="padding: 0.75rem; font-family: monospace; font-size: 0.75rem;">{{ substr($release->sha256, 0, 12) }}…</td>
                                <td style="padding: 0.75rem; color: #94a3b8;">{{ $release->notes ?? '—' }}</td>
                                <td style="padding: 0.75rem;">
                                    <button type="button" wire:click="deleteRelease({{ $release->id }})" wire:confirm="Hapus rilis ini?" style="color: #ef4444; background: none; border: none; cursor: pointer; font-size: 0.8125rem;">
                                        Hapus
                                    </button>
                                </td>
                            </tr>
                        @empty
                            <tr>
                                <td colspan="6" style="padding: 1rem; text-align: center; color: #94a3b8;">Belum ada rilis APK untuk {{ $activeTab === 'admin' ? 'ParentGuard Admin' : 'ParentGuard Anak' }}.</td>
                            </tr>
                        @endforelse
                    </tbody>
                </table>
            </div>
        </div>

        <div class="pg-card">
            <div class="pg-card-head-bordered">
                <h2 class="pg-title-sm">Unggah Rilis {{ $activeTab === 'admin' ? 'ParentGuard Admin' : 'ParentGuard Anak' }}</h2>
                <p class="pg-subtitle">
                    Rilis resmi otomatis diunggah saat tag <code>{{ $activeTab === 'admin' ? 'admin-v*' : 'v*' }}</code> di-push ke GitHub. Form di bawah hanya untuk unggah manual jika diperlukan.
                </p>
            </div>

            <form wire:submit="uploadRelease">
                <div class="pg-card-body">
                    <div>
                        <label for="apkUpload" class="pg-label">File APK (.apk)</label>
                        <input id="apkUpload" type="file" wire:model="apkUpload" accept=".apk,application/vnd.android.package-archive" class="pg-input" />
                        @error('apkUpload') <p class="pg-error">{{ $message }}</p> @enderror
                    </div>

                    <div class="pg-section-divider pg-grid-2">
                        <div>
                            <label for="versionCode" class="pg-label">Version Code</label>
                            <input id="versionCode" type="number" min="1" wire:model="versionCode" placeholder="cth: 2" class="pg-input" />
                            @error('versionCode') <p class="pg-error">{{ $message }}</p> @enderror
                        </div>
                        <div>
                            <label for="versionName" class="pg-label">Version Name</label>
                            <input id="versionName" type="text" wire:model="versionName" placeholder="cth: 1.0.1" class="pg-input" />
                            @error('versionName') <p class="pg-error">{{ $message }}</p> @enderror
                        </div>
                    </div>

                    <div class="pg-section-divider pg-grid-2">
                        <div>
                            <label for="channel" class="pg-label">Kanal Rilis</label>
                            <select id="channel" wire:model="channel" class="pg-input">
                                <option value="stable">Stabil (Utama)</option>
                                <option value="beta">Uji (Beta)</option>
                            </select>
                        </div>
                        <div style="display: flex; align-items: center; gap: 0.5rem; padding-top: 1.75rem;">
                            <input id="mandatory-toggle" type="checkbox" wire:model="mandatory" />
                            <label for="mandatory-toggle" class="pg-label" style="margin: 0;">Pembaruan Wajib (Mandatory)</label>
                        </div>
                    </div>

                    <div class="pg-section-divider">
                        <label for="notes" class="pg-label">Catatan Rilis</label>
                        <textarea id="notes" wire:model="notes" rows="2" placeholder="Ringkasan perbaikan/fitur pada versi ini..." class="pg-input"></textarea>
                    </div>
                </div>

                <div class="pg-card-footer">
                    <button type="submit" wire:loading.attr="disabled" class="pg-btn-primary">
                        Unggah Rilis APK
                    </button>
                </div>
            </form>
        </div>
    </div>
</x-filament-panels::page>
