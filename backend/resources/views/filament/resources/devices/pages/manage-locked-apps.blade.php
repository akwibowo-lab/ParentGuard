@php
    use App\Filament\Resources\Devices\DeviceResource;

    $installedApps = collect($this->record->installed_apps ?? [])
        ->filter(fn ($app) => ! empty($app['package']) && is_string($app['package']))
        ->sortBy(fn ($app) => strtolower((string) ($app['name'] ?: $app['package'])))
        ->values();

    $appOptions = $this->record->installedAppOptions();
    $lockedPackages = $this->record->locked_packages ?? [];
    $lockedMap = array_flip($lockedPackages);
    $limitsByPkg = $this->record->timeLimits()->get()->keyBy('package_name');

    $desiredVersion = (int) $this->record->desired_version;
    $appliedVersion = (int) $this->record->applied_version;
    $appliedLocked = $this->record->applied_state['locked_packages'] ?? null;
    $pendingDiff = is_array($appliedLocked)
        ? array_merge(array_diff($lockedPackages, $appliedLocked), array_diff($appliedLocked, $lockedPackages))
        : [];
@endphp

<x-filament-panels::page>
    <div class="pg-container-narrow pg-stack-lg">
        <div class="pg-card">
            <div class="pg-row-item">
                <div>
                    <div class="pg-row-title">Status sinkronisasi kebijakan</div>
                    <div class="pg-row-sub">
                        Target server v{{ $desiredVersion }} ({{ count($lockedPackages) }} diblokir) ·
                        @if ($appliedLocked !== null)
                            Diterapkan di HP v{{ $appliedVersion }} ({{ count($appliedLocked) }} diblokir)
                        @else
                            Belum ada laporan applied dari HP
                        @endif
                    </div>
                </div>
                @if ($appliedLocked !== null && $desiredVersion <= $appliedVersion && empty($pendingDiff))
                    <span class="pg-badge pg-badge-success">Sinkron</span>
                @else
                    <span class="pg-badge pg-badge-warning">Menunggu HP sinkron</span>
                @endif
            </div>
        </div>

        <div class="pg-card" x-data="{ tab: 'policy', query: '', uninstallQuery: '' }">
            <div class="pg-card-head-bordered pg-stack-sm">
                <div class="pg-segmented" role="tablist" aria-label="Tab kontrol aplikasi">
                    <button
                        type="button"
                        role="tab"
                        :aria-selected="tab === 'policy'"
                        @click="tab = 'policy'"
                        class="pg-seg-btn"
                        :class="tab === 'policy' ? 'is-active' : ''"
                    >
                        Satu kebijakan per aplikasi
                    </button>
                    <button
                        type="button"
                        role="tab"
                        :aria-selected="tab === 'uninstall'"
                        @click="tab = 'uninstall'"
                        class="pg-seg-btn"
                        :class="tab === 'uninstall' ? 'is-active' : ''"
                    >
                        Uninstall aplikasi
                    </button>
                </div>

                <div x-show="tab === 'policy'">
                    <h2 class="pg-title-sm">Satu kebijakan per aplikasi</h2>
                    <p class="pg-subtitle">Pilih Bebas, Batas waktu, atau Diblokir. Memblokir aplikasi yang punya batas akan menonaktifkan batas sementara.</p>
                </div>

                <div x-show="tab === 'uninstall'" x-cloak>
                    <h2 class="pg-title-sm">Uninstall Aplikasi Jarak Jauh</h2>
                    <p class="pg-subtitle">Hanya aplikasi pihak ketiga yang dapat di-uninstall. Aplikasi sistem dan ParentGuard ditolak otomatis.</p>
                </div>

                @if ($installedApps->isNotEmpty())
                    <input
                        x-show="tab === 'policy'"
                        type="search"
                        x-model="query"
                        placeholder="Cari nama aplikasi atau package..."
                        aria-label="Cari nama aplikasi atau package"
                        class="pg-input"
                    />
                    <input
                        x-show="tab === 'uninstall'"
                        x-cloak
                        type="search"
                        x-model="uninstallQuery"
                        placeholder="Cari aplikasi untuk di-uninstall..."
                        aria-label="Cari aplikasi untuk di-uninstall"
                        class="pg-input"
                    />
                @endif
            </div>

            {{-- Tab 1: Satu kebijakan per aplikasi --}}
            <div x-show="tab === 'policy'">
                @if ($installedApps->isNotEmpty())
                    <div style="max-height: 34rem; overflow-y: auto;">
                        @foreach ($installedApps as $app)
                            @php
                                $pkg = $app['package'];
                                $name = trim((string) ($app['name'] ?? '')) ?: $pkg;
                                $initial = mb_strtoupper(mb_substr($name, 0, 1));
                                $searchKey = strtolower($name . ' ' . $pkg);
                                $limit = $limitsByPkg->get($pkg);
                                $isBlocked = isset($lockedMap[$pkg]);
                                $isLimited = ! $isBlocked && $limit && $limit->is_active;
                                $pausedMin = ($isBlocked && $limit && $limit->paused_by_block) ? $limit->daily_limit_minutes : null;
                                $activeMin = $isLimited ? $limit->daily_limit_minutes : null;
                                $status = $isBlocked ? 'blocked' : ($isLimited ? 'limit' : 'free');
                            @endphp
                            <div
                                x-show="query === '' || '{{ addslashes($searchKey) }}'.includes(query.toLowerCase())"
                                class="pg-row-item {{ $loop->first ? 'pg-row-item-first' : '' }}"
                                style="flex-wrap: wrap; gap: 0.75rem;"
                            >
                                <div style="display: inline-flex; align-items: center; gap: 0.75rem; min-width: 0; flex: 1 1 200px;">
                                    <span class="pg-app-avatar" aria-hidden="true">{{ $initial }}</span>
                                    <div style="min-width: 0;">
                                        <div class="pg-row-title" style="overflow: hidden; text-overflow: ellipsis; white-space: nowrap;">{{ $name }}</div>
                                        <div class="pg-row-sub" style="font-family: ui-monospace, monospace; overflow: hidden; text-overflow: ellipsis; white-space: nowrap;">
                                            {{ $pkg }}
                                        </div>
                                        @if ($pausedMin !== null)
                                            <div class="pg-row-sub" style="color: #b45309;">
                                                Batas {{ $pausedMin }} mnt tersimpan (dipulihkan saat blokir dibuka)
                                            </div>
                                        @endif
                                    </div>
                                </div>

                                <div class="pg-segmented" role="group" aria-label="Kebijakan untuk {{ $name }}">
                                    <button
                                        type="button"
                                        class="pg-seg-btn {{ $status === 'free' ? 'is-active' : '' }}"
                                        wire:click="setAppPolicy('{{ addslashes($pkg) }}', 'free')"
                                    >
                                        Bebas
                                    </button>
                                    <button
                                        type="button"
                                        class="pg-seg-btn {{ $status === 'limit' ? 'is-active' : '' }}"
                                        x-on:click="
                                            const raw = window.prompt('Batas waktu harian (menit) untuk {{ addslashes($name) }}:', '{{ $activeMin ?? ($pausedMin ?? 60) }}');
                                            if (raw !== null) {
                                                const parsed = parseInt(raw, 10);
                                                if (!isNaN(parsed) && parsed >= 1 && parsed <= 1440) {
                                                    $wire.setAppPolicy('{{ addslashes($pkg) }}', 'limit', parsed);
                                                }
                                            }
                                        "
                                    >
                                        {{ $activeMin ? "Batas ({$activeMin}m)" : 'Batas' }}
                                    </button>
                                    <button
                                        type="button"
                                        class="pg-seg-btn {{ $status === 'blocked' ? 'is-active is-danger' : '' }}"
                                        @if ($isLimited)
                                            x-on:click="
                                                if (window.confirm('Aplikasi {{ addslashes($name) }} punya batas waktu {{ $activeMin }} menit/hari. Memblokir akan menonaktifkan batas sementara dan memulihkannya saat blokir dibuka. Lanjutkan?')) {
                                                    $wire.setAppPolicy('{{ addslashes($pkg) }}', 'blocked');
                                                }
                                            "
                                        @elseif ($isBlocked && $pausedMin !== null)
                                            wire:click="unlockApp('{{ addslashes($pkg) }}')"
                                            title="Klik untuk buka blokir dan pulihkan batas {{ $pausedMin }} menit"
                                        @else
                                            wire:click="setAppPolicy('{{ addslashes($pkg) }}', 'blocked')"
                                        @endif
                                    >
                                        Diblokir
                                    </button>
                                </div>
                            </div>
                        @endforeach
                    </div>
                @else
                    <form wire:submit="lockSelectedApp">
                        <div class="pg-card-body">
                            <div>
                                <label for="packageToLock" class="pg-label">Package aplikasi</label>
                                <p class="pg-helper">Daftar aplikasi belum dikirim dari HP anak. Masukkan nama package secara manual.</p>
                                <input
                                    id="packageToLock"
                                    type="text"
                                    wire:model="packageToLock"
                                    placeholder="com.zhiliaoapp.musically"
                                    class="pg-input"
                                />
                                @error('packageToLock')
                                    <p class="pg-error">{{ $message }}</p>
                                @enderror
                            </div>
                        </div>

                        <div class="pg-card-footer">
                            <a href="{{ DeviceResource::getUrl('view', ['record' => $this->record]) }}" class="pg-btn-secondary">
                                Kembali
                            </a>
                            <button type="submit" class="pg-btn-primary">
                                Blokir aplikasi
                            </button>
                        </div>
                    </form>

                    @if (! empty($lockedPackages))
                        <div class="pg-card-head-bordered">
                            <h3 class="pg-title-sm">Aplikasi yang diblokir</h3>
                        </div>
                        @foreach ($lockedPackages as $pkg)
                            <div class="pg-row-item {{ $loop->first ? 'pg-row-item-first' : '' }}">
                                <div>
                                    <div class="pg-row-title">{{ $appOptions[$pkg] ?? $pkg }}</div>
                                    <div class="pg-row-sub" style="font-family: ui-monospace, monospace;">{{ $pkg }}</div>
                                </div>
                                <button
                                    type="button"
                                    wire:click="unlockApp('{{ $pkg }}')"
                                    class="pg-btn-secondary"
                                    style="min-height: 44px;"
                                >
                                    Buka blokir
                                </button>
                            </div>
                        @endforeach
                    @endif
                @endif
            </div>

            {{-- Tab 2: Uninstall aplikasi --}}
            <div x-show="tab === 'uninstall'" x-cloak>
                @php
                    $uninstallableApps = $installedApps->filter(
                        fn ($app) => empty($app['is_system']) && ($app['package'] ?? '') !== 'id.parentguard'
                    )->values();
                @endphp
                @if ($uninstallableApps->isNotEmpty())
                    <div style="max-height: 34rem; overflow-y: auto;">
                        @foreach ($uninstallableApps as $app)
                            @php
                                $pkg = $app['package'];
                                $name = trim((string) ($app['name'] ?? '')) ?: $pkg;
                                $initial = mb_strtoupper(mb_substr($name, 0, 1));
                                $searchKey = strtolower($name . ' ' . $pkg);
                            @endphp
                            <div
                                x-show="uninstallQuery === '' || '{{ addslashes($searchKey) }}'.includes(uninstallQuery.toLowerCase())"
                                class="pg-row-item {{ $loop->first ? 'pg-row-item-first' : '' }}"
                                style="flex-wrap: wrap; gap: 0.75rem;"
                            >
                                <div style="display: inline-flex; align-items: center; gap: 0.75rem; min-width: 0; flex: 1 1 200px;">
                                    <span class="pg-app-avatar" aria-hidden="true">{{ $initial }}</span>
                                    <div style="min-width: 0;">
                                        <div class="pg-row-title" style="overflow: hidden; text-overflow: ellipsis; white-space: nowrap;">{{ $name }}</div>
                                        <div class="pg-row-sub" style="font-family: ui-monospace, monospace; overflow: hidden; text-overflow: ellipsis; white-space: nowrap;">
                                            {{ $pkg }}
                                        </div>
                                    </div>
                                </div>

                                <button
                                    type="button"
                                    class="pg-btn-danger-outline"
                                    style="min-height: 44px;"
                                    x-on:click="
                                        const typed = window.prompt('Ketik ulang nama paket persis untuk uninstall {{ addslashes($name) }}:\n{{ addslashes($pkg) }}');
                                        if (typed !== null) {
                                            $wire.uninstallApp('{{ addslashes($pkg) }}', typed);
                                        }
                                    "
                                >
                                    Uninstall
                                </button>
                            </div>
                        @endforeach
                    </div>
                @else
                    <form wire:submit="submitManualUninstall">
                        <div class="pg-card-body pg-stack-sm">
                            <div>
                                <label for="uninstallPackageInput" class="pg-label">Package aplikasi</label>
                                <input
                                    id="uninstallPackageInput"
                                    type="text"
                                    wire:model="uninstallPackageInput"
                                    placeholder="com.zhiliaoapp.musically"
                                    class="pg-input"
                                />
                                @error('uninstallPackageInput')
                                    <p class="pg-error">{{ $message }}</p>
                                @enderror
                            </div>
                            <div>
                                <label for="uninstallConfirmInput" class="pg-label">Ketik ulang nama paket untuk konfirmasi</label>
                                <input
                                    id="uninstallConfirmInput"
                                    type="text"
                                    wire:model="uninstallConfirmInput"
                                    placeholder="com.zhiliaoapp.musically"
                                    class="pg-input"
                                />
                                @error('uninstallConfirmInput')
                                    <p class="pg-error">{{ $message }}</p>
                                @enderror
                            </div>
                        </div>

                        <div class="pg-card-footer">
                            <button type="submit" class="pg-btn-danger-outline">
                                Uninstall Aplikasi
                            </button>
                        </div>
                    </form>
                @endif
            </div>
        </div>
    </div>
</x-filament-panels::page>
