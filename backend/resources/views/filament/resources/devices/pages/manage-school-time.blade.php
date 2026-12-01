@php
    use App\Filament\Resources\Devices\DeviceResource;

    $dayOptions = [
        1 => 'Senin',
        2 => 'Selasa',
        3 => 'Rabu',
        4 => 'Kamis',
        5 => 'Jumat',
        6 => 'Sabtu',
        7 => 'Minggu',
    ];

    $lockedSet = array_flip($this->record->effectiveDesiredState()['locked_packages']);
    $availableApps = collect($this->record->installed_apps ?? [])
        ->filter(fn ($app) => ! empty($app['package']) && ! isset($lockedSet[$app['package']]))
        ->sortBy(fn ($app) => strtolower((string) ($app['name'] ?? $app['package'])))
        ->values();

    $isSchoolTimeActive = (bool) ($this->record->applied_state['school_time_active'] ?? false);
@endphp

<x-filament-panels::page>
    <div class="pg-container-narrow pg-stack-lg">
        <div class="pg-card">
            <div class="pg-row-item">
                <div>
                    <div class="pg-row-title">Status School Time di HP</div>
                    <div class="pg-row-sub">
                        @if ($isSchoolTimeActive)
                            Perangkat sedang terkunci dalam mode School Time (senyap tanpa suara &amp; getar).
                        @else
                            School Time sedang tidak aktif di perangkat.
                        @endif
                    </div>
                </div>
                <div style="display: flex; align-items: center; gap: 0.75rem;">
                    @if ($isSchoolTimeActive)
                        <span class="pg-badge pg-badge-warning">Sedang School Time</span>
                    @else
                        <span class="pg-badge pg-badge-gray">Tidak aktif</span>
                    @endif
                    <button type="button" wire:click="endSchoolTimeNow" class="pg-btn-secondary">
                        Akhiri sekarang
                    </button>
                </div>
            </div>
        </div>

        <div class="pg-card">
            <div class="pg-card-head-bordered">
                <h2 class="pg-title-sm">Daftar Jadwal School Time</h2>
                <p class="pg-subtitle">Tambahkan beberapa jadwal sesuai hari sekolah (mis. Senin–Kamis &amp; Jumat pulang cepat).</p>
            </div>

            <div class="pg-card-body">
                @if (! empty($schedules))
                    <div class="pg-stack-sm" style="margin-bottom: 1rem;">
                        @foreach ($schedules as $sch)
                            @php
                                $dayLabels = collect($sch['days_of_week'] ?? [])->map(fn ($d) => $dayOptions[$d] ?? $d)->implode(', ');
                            @endphp
                            <div class="pg-row-item" style="border: 1px solid rgba(148, 163, 184, 0.2); border-radius: 0.5rem;">
                                <div>
                                    <div class="pg-row-title">{{ $sch['name'] ?? 'Jadwal' }} ({{ $sch['start_time'] }}–{{ $sch['end_time'] }})</div>
                                    <div class="pg-row-sub">{{ $dayLabels }}</div>
                                </div>
                                <button type="button" wire:click="removeSchedule('{{ $sch['id'] }}')" class="pg-btn-secondary" style="color: #ef4444;">
                                    Hapus
                                </button>
                            </div>
                        @endforeach
                    </div>
                @else
                    <p class="pg-helper" style="margin-bottom: 1rem;">Belum ada jadwal tersimpan. Tambahkan jadwal di bawah.</p>
                @endif

                <div class="pg-section-divider">
                    <label for="scheduleName" class="pg-label">Nama jadwal baru (opsional)</label>
                    <input id="scheduleName" type="text" wire:model="scheduleName" placeholder="cth: Senin–Kamis atau Jumat Pulang Cepat" class="pg-input" />
                </div>

                <div class="pg-section-divider pg-grid-2">
                    <div>
                        <label for="stStart" class="pg-label">Jam mulai</label>
                        <input id="stStart" type="time" wire:model="startTime" class="pg-input" />
                    </div>
                    <div>
                        <label for="stEnd" class="pg-label">Jam selesai</label>
                        <input id="stEnd" type="time" wire:model="endTime" class="pg-input" />
                    </div>
                </div>

                <div class="pg-section-divider">
                    <span class="pg-label">Hari aktif</span>
                    <div class="pg-pill-group">
                        @foreach ($dayOptions as $dayNum => $dayLabel)
                            <button
                                type="button"
                                wire:click="toggleDay({{ $dayNum }})"
                                class="pg-pill-btn {{ in_array($dayNum, $daysOfWeek, true) ? 'is-active' : '' }}"
                            >
                                {{ $dayLabel }}
                            </button>
                        @endforeach
                    </div>
                    @error('daysOfWeek') <p class="pg-error">{{ $message }}</p> @enderror
                </div>
            </div>

            <div class="pg-card-footer">
                <button type="button" wire:click="addSchedule" class="pg-btn-secondary">
                    + Tambah ke Daftar Jadwal
                </button>
            </div>
        </div>

        <form wire:submit="saveSchoolTime" class="pg-card">
            <div class="pg-card-body">
                <div class="pg-row-item" style="padding-left: 0; padding-right: 0;">
                    <div>
                        <div class="pg-row-title">Aktifkan School Time</div>
                        <div class="pg-row-sub">Nonaktif secara default. Aktifkan hanya setelah jadwal dan mode siap.</div>
                    </div>
                    <input type="checkbox" wire:model="enabled" class="rounded border-gray-300" />
                </div>

                <div class="pg-section-divider">
                    <span class="pg-label">Mode School Time</span>
                    <div class="pg-stack-sm" style="margin-top: 0.5rem;">
                        <label style="display: flex; align-items: flex-start; gap: 0.5rem; cursor: pointer;">
                            <input type="radio" wire:model.live="mode" value="full_lock" style="margin-top: 0.25rem;" />
                            <span>
                                <strong>Terkunci penuh (default)</strong><br />
                                <span class="pg-helper" style="margin: 0;">Hanya telepon masuk/keluar, panggilan darurat, dan layar School Time.</span>
                            </span>
                        </label>
                        <label style="display: flex; align-items: flex-start; gap: 0.5rem; cursor: pointer;">
                            <input type="radio" wire:model.live="mode" value="whitelist" style="margin-top: 0.25rem;" />
                            <span>
                                <strong>Whitelist</strong><br />
                                <span class="pg-helper" style="margin: 0;">Hanya aplikasi terpilih di bawah + telepon &amp; darurat yang boleh dibuka.</span>
                            </span>
                        </label>
                    </div>
                </div>

                @if ($mode === 'whitelist')
                    <div class="pg-section-divider">
                        <span class="pg-label">Pilih Aplikasi Whitelist</span>
                        <p class="pg-helper">Aplikasi yang berstatus Diblokir tidak ditampilkan di sini.</p>
                        @if ($availableApps->isEmpty())
                            <p class="pg-helper">Belum ada daftar aplikasi tersinkron dari HP anak.</p>
                        @else
                            <div class="pg-stack-sm" style="max-height: 18rem; overflow-y: auto; margin-top: 0.5rem;">
                                @foreach ($availableApps as $app)
                                    @php $pkg = $app['package']; @endphp
                                    <label style="display: flex; align-items: center; gap: 0.5rem; cursor: pointer;">
                                        <input
                                            type="checkbox"
                                            wire:click="toggleWhitelist('{{ $pkg }}')"
                                            @checked(in_array($pkg, $whitelistPackages, true))
                                        />
                                        <span class="text-sm">{{ $app['name'] ?? $pkg }} <span class="text-xs text-gray-500">({{ $pkg }})</span></span>
                                    </label>
                                @endforeach
                            </div>
                        @endif
                    </div>
                @endif
            </div>

            <div class="pg-card-footer">
                <a href="{{ DeviceResource::getUrl('view', ['record' => $this->record]) }}" class="pg-btn-secondary">
                    Batal
                </a>
                <button type="submit" class="pg-btn-primary">
                    Simpan School Time
                </button>
            </div>
        </form>
    </div>
</x-filament-panels::page>
