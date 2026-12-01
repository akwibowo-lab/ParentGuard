@php
    use App\Filament\Resources\Devices\DeviceResource;
    use App\Services\AppPolicyService;

    $allAppOptions = $this->record->installedAppOptions();
    $appOptions = app(AppPolicyService::class)->availableAppsForTimeLimit($this->record);
    $limits = $this->record->timeLimits()->where('is_active', true)->orderBy('package_name')->get();
    $pausedLimits = $this->record->timeLimits()->where('is_active', false)->where('paused_by_block', true)->orderBy('package_name')->get();
    $presets = [
        30 => '30 menit',
        60 => '1 jam',
        120 => '2 jam',
        180 => '3 jam',
        'custom' => 'Kustom',
    ];
@endphp

<x-filament-panels::page>
    <div class="pg-container-narrow pg-stack-lg">
        <form wire:submit="saveLimit" class="pg-card">
            <div class="pg-card-body">
                <div>
                    <label for="packageName" class="pg-label">Aplikasi</label>
                    @if (! empty($appOptions))
                        <select id="packageName" wire:model="packageName" class="pg-select">
                            <option value="">Pilih aplikasi</option>
                            @foreach ($appOptions as $pkg => $label)
                                <option value="{{ $pkg }}">{{ $label }}</option>
                            @endforeach
                        </select>
                    @else
                        <input
                            id="packageName"
                            type="text"
                            wire:model="packageName"
                            placeholder="com.google.android.youtube"
                            class="pg-input"
                        />
                    @endif
                    @error('packageName')
                        <p class="pg-error">{{ $message }}</p>
                    @enderror
                </div>

                <div class="pg-section-divider">
                    <span class="pg-label">Batas per hari</span>
                    <div class="pg-pill-group">
                        @foreach ($presets as $value => $label)
                            <button
                                type="button"
                                wire:click="selectPreset('{{ $value }}')"
                                class="pg-pill-btn {{ (string) $presetMinutes === (string) $value ? 'is-active' : '' }}"
                            >
                                {{ $label }}
                            </button>
                        @endforeach
                    </div>

                    @if ($presetMinutes === 'custom')
                        <div style="margin-top: 1rem; max-width: 16rem;">
                            <label for="customMinutes" class="pg-label-sm">Durasi kustom (menit)</label>
                            <input
                                id="customMinutes"
                                type="number"
                                min="1"
                                max="1440"
                                wire:model="customMinutes"
                                class="pg-input"
                            />
                            @error('customMinutes')
                                <p class="pg-error">{{ $message }}</p>
                            @enderror
                        </div>
                    @endif
                </div>
            </div>

            <div class="pg-card-footer">
                <a href="{{ DeviceResource::getUrl('view', ['record' => $this->record]) }}" class="pg-btn-secondary">
                    Batal
                </a>
                <button type="submit" class="pg-btn-primary">
                    Simpan batas
                </button>
            </div>
        </form>

        <div class="pg-stack-sm">
            <h2 class="pg-title-sm">Batas yang aktif</h2>

            @if ($limits->isEmpty())
                <div class="pg-card pg-empty-box">
                    Belum ada batas. Yang Anda simpan akan muncul di sini.
                </div>
            @else
                <div class="pg-card">
                    @foreach ($limits as $limit)
                        @php
                            $usedMin = $limit->usedMinutesToday();
                            $remMin = $limit->remainingMinutesToday();
                            $pct = min(100, (int) round(($usedMin / max(1, $limit->daily_limit_minutes)) * 100));
                            $updatedLabel = $limit->usage_updated_at
                                ? 'diperbarui ' . $limit->usage_updated_at->timezone('Asia/Jakarta')->format('H:i')
                                : 'belum ada laporan hari ini';
                        @endphp
                        <div class="pg-row-item {{ $loop->first ? 'pg-row-item-first' : '' }}">
                            <div style="flex: 1; min-width: 0; padding-right: 1rem;">
                                <div class="pg-row-title">{{ $allAppOptions[$limit->package_name] ?? $limit->package_name }}</div>
                                <div class="pg-row-sub">
                                    Batas {{ $limit->daily_limit_minutes }} mnt · Terpakai {{ $usedMin }} mnt · Sisa {{ $remMin }} mnt · {{ $updatedLabel }}
                                </div>
                                <div style="margin-top: 0.4rem; height: 6px; border-radius: 999px; background: var(--pg-border); overflow: hidden;">
                                    <div style="height: 100%; width: {{ $pct }}%; background: {{ $remMin <= 0 ? '#dc2626' : '#10b981' }};"></div>
                                </div>
                            </div>
                            <button
                                type="button"
                                wire:click="deleteLimit({{ $limit->id }})"
                                class="pg-btn-danger-outline"
                            >
                                Hapus
                            </button>
                        </div>
                    @endforeach
                </div>
            @endif
        </div>
    </div>
</x-filament-panels::page>
