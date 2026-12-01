@php
    use App\Filament\Resources\Devices\DeviceResource;
    use App\Services\FcmService;

    $device = $this->record;
    $timeLimitCount = $device->timeLimits()->where('is_active', true)->count();
    $downtimeCount = $device->downtimes()->where('is_active', true)->count();
    $lockedCount = count($device->locked_packages ?? []);
    $geofenceCount = $device->geofences()->where('is_active', true)->count();

    $dnsActive = ($device->dns_mode ?? 'opportunistic') === 'specified';
    $wfConfig = $device->effectiveDesiredState()['web_filter'];
    $wfMode = $wfConfig['mode'] ?? 'off';
    $wfLabel = match ($wfMode) {
        'block' => 'Blokir ' . count($wfConfig['domains'] ?? []) . ' situs',
        'allow' => 'Whitelist ' . count($wfConfig['domains'] ?? []) . ' situs',
        default => 'Nonaktif',
    };
    $alertCount = $device->alerts()->where('created_at', '>=', now()->subDays(7))->count();
    $fcmStatus = FcmService::realStatus($device);
    $recentCommands = $device->commands()->latest('id')->limit(5)->get();
    $pendingExtensions = $device->timeExtensionRequests()->where('status', 'pending')->latest('id')->get();
@endphp

<x-filament-panels::page>
    <div class="pg-stack-lg" x-data @pg-synced.window="setTimeout(() => $wire.clearJustSynced(), 5000)">
        @if ($pendingExtensions->isNotEmpty())
            <div class="pg-card">
                <div class="pg-card-head">
                    <h2 class="pg-title-sm">Permintaan Perpanjangan Waktu</h2>
                    <p class="pg-subtitle">Anak meminta tambahan waktu untuk aplikasi yang sudah mencapai batas harian.</p>
                </div>
                @foreach ($pendingExtensions as $ext)
                    <div class="pg-row-item {{ $loop->first ? 'pg-row-item-first' : '' }}" style="flex-wrap: wrap; gap: 0.75rem;">
                        <div>
                            <div class="pg-row-title">{{ $ext->app_name ?: $ext->package_name }} (+{{ $ext->requested_minutes }} menit)</div>
                            <div class="pg-row-sub">
                                {{ $ext->package_name }} &middot; {{ $ext->created_at?->locale('id')->diffForHumans() }}
                            </div>
                        </div>
                        <div style="display: flex; gap: 0.5rem;">
                            <button
                                type="button"
                                wire:click="rejectTimeExtension({{ $ext->id }})"
                                class="pg-btn-secondary"
                                style="min-height: 44px;"
                            >
                                Tolak
                            </button>
                            <button
                                type="button"
                                wire:click="approveTimeExtension({{ $ext->id }})"
                                class="pg-btn-primary"
                                style="min-height: 44px;"
                            >
                                Setujui (+{{ $ext->requested_minutes }} mnt)
                            </button>
                        </div>
                    </div>
                @endforeach
            </div>
        @endif

        <div class="pg-detail-grid" style="align-items: stretch;">
            {{-- Kolom Kiri: Aturan harian + Lokasi --}}
            <div class="pg-stack-lg" style="display: flex; flex-direction: column; height: 100%;">
                <div class="pg-card">
                    <div class="pg-card-head">
                        <h2 class="pg-title-sm">Aturan harian</h2>
                        <p class="pg-subtitle">Atur sekali, berjalan otomatis.</p>
                    </div>

                    <a href="{{ DeviceResource::getUrl('time-limits', ['record' => $device]) }}" class="pg-row-link">
                        <span class="pg-row-title">Batas waktu layar</span>
                        <span class="pg-row-right">
                            <span>{{ $timeLimitCount > 0 ? "{$timeLimitCount} aplikasi" : 'Belum diatur' }}</span>
                            <x-filament::icon icon="heroicon-m-chevron-right" class="pg-chevron" />
                        </span>
                    </a>

                    <a href="{{ DeviceResource::getUrl('downtimes', ['record' => $device]) }}" class="pg-row-link">
                        <span class="pg-row-title">Jadwal istirahat &amp; belajar</span>
                        <span class="pg-row-right">
                            <span>{{ $downtimeCount > 0 ? "{$downtimeCount} jadwal" : 'Belum diatur' }}</span>
                            <x-filament::icon icon="heroicon-m-chevron-right" class="pg-chevron" />
                        </span>
                    </a>

                    @php
                        $stCfg = $device->effectiveDesiredState()['school_time'] ?? ['enabled' => false];
                        $stActive = (bool) ($device->applied_state['school_time_active'] ?? false);
                    @endphp
                    <a href="{{ DeviceResource::getUrl('school-time', ['record' => $device]) }}" class="pg-row-link">
                        <span class="pg-row-title">School Time (Jam Sekolah)</span>
                        <span class="pg-row-right">
                            <span>{{ $stActive ? 'Sedang aktif' : (!empty($stCfg['enabled']) ? ($stCfg['start_time'] . '–' . $stCfg['end_time']) : 'Nonaktif') }}</span>
                            <x-filament::icon icon="heroicon-m-chevron-right" class="pg-chevron" />
                        </span>
                    </a>

                    <a href="{{ DeviceResource::getUrl('locked-apps', ['record' => $device]) }}" class="pg-row-link">
                        <span class="pg-row-title">Kontrol Aplikasi</span>
                        <span class="pg-row-right">
                            <span>{{ $lockedCount }} diblokir</span>
                            <x-filament::icon icon="heroicon-m-chevron-right" class="pg-chevron" />
                        </span>
                    </a>

                    <a href="{{ DeviceResource::getUrl('geofences', ['record' => $device]) }}" class="pg-row-link">
                        <span class="pg-row-title">Zona aman</span>
                        <span class="pg-row-right">
                            <span>{{ $geofenceCount > 0 ? "{$geofenceCount} lokasi" : 'Belum diatur' }}</span>
                            <x-filament::icon icon="heroicon-m-chevron-right" class="pg-chevron" />
                        </span>
                    </a>

                    <a href="{{ DeviceResource::getUrl('web-filter', ['record' => $device]) }}" class="pg-row-link">
                        <span class="pg-row-title">Filter situs web (Chrome)</span>
                        <span class="pg-row-right">
                            <span>{{ $wfLabel }}</span>
                            <x-filament::icon icon="heroicon-m-chevron-right" class="pg-chevron" />
                        </span>
                    </a>
                </div>

                <div class="pg-card" style="flex: 1;">
                    <div class="pg-card-head pg-stack-sm">
                        <h2 class="pg-title-sm">Lokasi</h2>
                        @include('filament.resources.devices.components.location-map', ['device' => $device])
                    </div>
                </div>
            </div>

            {{-- Kolom Kanan: Perlindungan + Riwayat perintah --}}
            <div class="pg-stack-lg" style="display: flex; flex-direction: column; height: 100%;">

                <div class="pg-card">
                    <div class="pg-card-head">
                        <h2 class="pg-title-sm">Perlindungan</h2>
                    </div>

                    <div class="pg-row-item">
                        <span class="pg-row-title">Terakhir sinkron</span>
                        <span class="pg-subtitle" style="margin: 0;">
                            {{ $device->last_seen_at ? $device->last_seen_at->locale('id')->diffForHumans() : 'Belum pernah' }}
                        </span>
                    </div>

                    <div class="pg-row-item">
                        <div>
                            <span class="pg-row-title">{{ __('pg.instant_cmd_title') }}</span>
                            <div class="pg-row-sub">
                                {{ $fcmStatus['active'] ? __('pg.instant_cmd_active_desc') : $fcmStatus['detail'] }}
                            </div>
                        </div>
                        <span class="pg-badge {{ $fcmStatus['active'] ? 'pg-badge-success' : 'pg-badge-warning' }}">
                            {{ $fcmStatus['active'] ? __('pg.instant_cmd_active') : __('pg.instant_cmd_inactive') }}
                        </span>
                    </div>

                    <div class="pg-row-item">
                        <span class="pg-row-title">Filter web</span>
                        <span class="pg-badge {{ $dnsActive ? 'pg-badge-success' : 'pg-badge-gray' }}">
                            {{ $dnsActive ? 'Aktif' : 'Nonaktif' }}
                        </span>
                    </div>

                    @php
                        $frpState = $device->effectiveDesiredState()['frp'] ?? ['enabled' => false, 'accounts' => []];
                        $frpActive = !empty($frpState['enabled']) && !empty($frpState['accounts']);
                    @endphp
                    <button type="button" wire:click="mountAction('configure_frp')" class="pg-row-link pg-row-btn">
                        <div>
                            <span class="pg-row-title">Factory Reset Protection (FRP)</span>
                            @if ($frpActive)
                                <div class="pg-row-sub">{{ implode(', ', $frpState['accounts']) }}</div>
                            @else
                                <div class="pg-row-sub">Belum diaktifkan</div>
                            @endif
                        </div>
                        <span class="pg-badge {{ $frpActive ? 'pg-badge-success' : 'pg-badge-danger' }}">
                            {{ $frpActive ? 'Aktif' : 'Tidak Aktif' }}
                        </span>
                    </button>

                    <button type="button" wire:click="mountAction('viewAlerts')" class="pg-row-link pg-row-btn">
                        <span class="pg-row-title">Peringatan keamanan</span>
                        <span class="pg-row-right">
                            <span>{{ $alertCount > 0 ? "{$alertCount} baru" : '0 baru' }}</span>
                            <x-filament::icon icon="heroicon-m-chevron-right" class="pg-chevron" />
                        </span>
                    </button>
                </div>

                @if ($recentCommands->isNotEmpty())
                    <div class="pg-card" style="flex: 1;">
                        <div class="pg-card-head">
                            <h2 class="pg-title-sm">{{ __('pg.recent_commands_title') }}</h2>
                        </div>
                        @foreach ($recentCommands as $cmd)
                            @php
                                $status = $cmd->status ?? ($cmd->executed_at ? 'executed' : ($cmd->dispatched_via_fcm ? 'sent' : 'queued'));
                                [$cmdLabel, $cmdBadge] = match ($status) {
                                    'executed' => [__('pg.cmd_status_executed'), 'pg-badge-success'],
                                    'failed' => [__('pg.cmd_status_failed'), 'pg-badge-danger'],
                                    'sent' => [__('pg.cmd_status_sent'), 'pg-badge-warning'],
                                    default => [__('pg.cmd_status_queued'), 'pg-badge-gray'],
                                };
                                $cmdKey = 'pg.commands.' . $cmd->command;
                                $cmdTitle = __($cmdKey) !== $cmdKey ? __($cmdKey) : ucwords(str_replace('_', ' ', (string) $cmd->command));
                                $cmdTime = $cmd->executed_at ?? $cmd->failed_at ?? $cmd->sent_at ?? $cmd->created_at;
                            @endphp
                            <div class="pg-row-item">
                                <div>
                                    <div class="pg-row-title">{{ $cmdTitle }}</div>
                                    <div class="pg-row-sub">
                                        {{ $cmdTime?->timezone(auth()->user()?->timezone ?: 'Asia/Jakarta')->format('d M H:i:s') }}
                                        @if (in_array($status, ['queued', 'sent'], true))
                                            · {{ __('pg.cmd_waiting_sync') }}
                                        @elseif ($status === 'failed' && $cmd->error_message)
                                            · {{ $cmd->error_message }}
                                        @endif
                                    </div>
                                </div>
                                <span class="pg-badge {{ $cmdBadge }}">{{ $cmdLabel }}</span>
                            </div>
                        @endforeach
                    </div>
                @endif
            </div>
        </div>

        {{-- Bawah: Tautan Pengaturan lanjutan --}}
        <a href="{{ DeviceResource::getUrl('advanced', ['record' => $device]) }}" class="pg-card pg-row-link" style="border-top: 1px solid var(--pg-border);">
            <div style="display: flex; flex-wrap: wrap; align-items: center; gap: 0.25rem 0.75rem;">
                <span class="pg-row-title" style="font-weight: 600;">Pengaturan lanjutan</span>
                <span class="pg-subtitle" style="margin: 0;">DNS pribadi, USB debugging, token pairing</span>
            </div>
            <x-filament::icon icon="heroicon-m-chevron-right" class="pg-chevron" />
        </a>
    </div>
</x-filament-panels::page>
