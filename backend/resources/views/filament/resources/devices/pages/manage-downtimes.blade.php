@php
    use App\Filament\Resources\Devices\DeviceResource;
    use App\Filament\Resources\Devices\Pages\ManageDowntimes;

    $downtimes = $this->record->downtimes()->orderBy('start_time')->get();
    $dayOptions = [
        1 => 'Senin',
        2 => 'Selasa',
        3 => 'Rabu',
        4 => 'Kamis',
        5 => 'Jumat',
        6 => 'Sabtu',
        7 => 'Minggu',
    ];
@endphp

<x-filament-panels::page>
    <div class="pg-container-narrow pg-stack-lg">
        <form wire:submit="saveDowntime" class="pg-card">
            <div class="pg-card-body">
                <div>
                    <label for="downtimeName" class="pg-label">Nama jadwal</label>
                    <input
                        id="downtimeName"
                        type="text"
                        wire:model="name"
                        placeholder="Contoh: Sekolah, Les, Jam Tidur"
                        class="pg-input"
                    />
                    @error('name')
                        <p class="pg-error">{{ $message }}</p>
                    @enderror
                </div>

                <div class="pg-section-divider pg-grid-2">
                    <div>
                        <label for="startTime" class="pg-label">Jam mulai</label>
                        <input id="startTime" type="time" wire:model="startTime" class="pg-input" />
                        @error('startTime')
                            <p class="pg-error">{{ $message }}</p>
                        @enderror
                    </div>

                    <div>
                        <label for="endTime" class="pg-label">Jam selesai</label>
                        <input id="endTime" type="time" wire:model="endTime" class="pg-input" />
                        @error('endTime')
                            <p class="pg-error">{{ $message }}</p>
                        @enderror
                    </div>
                </div>

                <div class="pg-section-divider">
                    <div class="pg-inline-between" style="margin-bottom: 0.5rem;">
                        <span class="pg-label" style="margin: 0;">Berlaku pada</span>
                        <div style="display: flex; flex-wrap: wrap; gap: 0.5rem;">
                            <button type="button" wire:click="applyDayPreset('weekdays')" class="pg-helper" style="background: none; border: none; cursor: pointer; text-decoration: underline; margin: 0;">Senin–Jumat</button>
                            <button type="button" wire:click="applyDayPreset('weekends')" class="pg-helper" style="background: none; border: none; cursor: pointer; text-decoration: underline; margin: 0;">Sabtu–Minggu</button>
                            <button type="button" wire:click="applyDayPreset('every_day')" class="pg-helper" style="background: none; border: none; cursor: pointer; text-decoration: underline; margin: 0;">Setiap hari</button>
                        </div>
                    </div>
                    <div class="pg-pill-group">
                        @foreach ($dayOptions as $dayNum => $dayLabel)
                            <button
                                type="button"
                                wire:click="toggleDay({{ $dayNum }})"
                                class="pg-pill-btn {{ in_array($dayNum, $selectedDays, true) ? 'is-active' : '' }}"
                            >
                                {{ $dayLabel }}
                            </button>
                        @endforeach
                    </div>
                    @error('selectedDays')
                        <p class="pg-error">{{ $message }}</p>
                    @enderror
                </div>
            </div>

            <div class="pg-card-footer">
                <a href="{{ DeviceResource::getUrl('view', ['record' => $this->record]) }}" class="pg-btn-secondary">
                    Batal
                </a>
                <button type="submit" class="pg-btn-primary">
                    Simpan jadwal
                </button>
            </div>
        </form>

        <div class="pg-stack-sm">
            <h2 class="pg-title-sm">Jadwal yang aktif</h2>

            @if ($downtimes->isEmpty())
                <div class="pg-card pg-empty-box">
                    Belum ada jadwal. Yang Anda simpan akan muncul di sini.
                </div>
            @else
                <div class="pg-card">
                    @foreach ($downtimes as $dt)
                        <div class="pg-row-item {{ $loop->first ? 'pg-row-item-first' : '' }}">
                            <div>
                                <div class="pg-row-title">{{ $dt->name }}</div>
                                <div class="pg-row-sub">
                                    {{ $dt->start_time }} – {{ $dt->end_time }} &middot; {{ ManageDowntimes::formatDaysLabel($dt->days_of_week) }}
                                </div>
                            </div>
                            <button
                                type="button"
                                wire:click="deleteDowntime({{ $dt->id }})"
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
