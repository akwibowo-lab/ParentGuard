@php
    use App\Filament\Resources\Devices\DeviceResource;

    $geofences = $this->record->geofences()->orderBy('name')->get();
    $latestLocation = $this->record->locations()->latest('recorded_at')->first();
    $hasLatestLocation = $latestLocation !== null;
    $initialCenter = $latestLocation
        ? ['lat' => (float) $latestLocation->latitude, 'lng' => (float) $latestLocation->longitude, 'zoom' => 15]
        : ($geofences->isNotEmpty()
            ? ['lat' => (float) $geofences->first()->latitude, 'lng' => (float) $geofences->first()->longitude, 'zoom' => 15]
            : ['lat' => -6.2088, 'lng' => 106.8456, 'zoom' => 12]);
    $existingZonesJson = $geofences->map(fn ($gf) => [
        'name' => $gf->name,
        'lat' => (float) $gf->latitude,
        'lng' => (float) $gf->longitude,
        'radius' => (int) $gf->radius_meters,
    ])->values();
    $radiusPresets = [
        100 => '100 m',
        200 => '200 m',
        500 => '500 m',
        1000 => '1 km',
        'custom' => 'Kustom',
    ];
@endphp

<x-filament-panels::page>
    <div class="pg-container-narrow pg-stack-lg">
        <form wire:submit="saveGeofence" class="pg-card">
            <div class="pg-card-body">
                <div>
                    <label for="geofenceName" class="pg-label">Nama tempat</label>
                    <input
                        id="geofenceName"
                        type="text"
                        wire:model="name"
                        placeholder="Contoh: Rumah, Sekolah"
                        class="pg-input"
                    />
                    @error('name')
                        <p class="pg-error">{{ $message }}</p>
                    @enderror
                </div>

                <div
                    class="pg-section-divider pg-stack-sm"
                    x-data="{
                        detecting: false,
                        searching: false,
                        showManualCoords: {{ ($errors->has('latitude') || $errors->has('longitude')) ? 'true' : 'false' }},
                        searchQuery: '',
                        searchResults: [],
                        geoError: '',
                        map: null,
                        marker: null,
                        circle: null,
                        init() {
                            this.$nextTick(() => this.bootMap());
                            this.$watch('$wire.radiusPreset', () => this.syncCircleRadius());
                            this.$watch('$wire.customRadius', () => this.syncCircleRadius());
                        },
                        currentRadius() {
                            const preset = this.$wire.radiusPreset;
                            if (preset === 'custom') {
                                const val = parseInt(this.$wire.customRadius, 10);
                                return (!isNaN(val) && val >= 50) ? val : 200;
                            }
                            const parsed = parseInt(preset, 10);
                            return (!isNaN(parsed) && parsed >= 50) ? parsed : 200;
                        },
                        bootMap() {
                            if (!document.getElementById('pg-leaflet-css')) {
                                const link = document.createElement('link');
                                link.id = 'pg-leaflet-css';
                                link.rel = 'stylesheet';
                                link.href = 'https://unpkg.com/leaflet@1.9.4/dist/leaflet.css';
                                document.head.appendChild(link);
                            }
                            if (window.L) {
                                this.renderMap();
                                return;
                            }
                            if (!document.getElementById('pg-leaflet-js')) {
                                const script = document.createElement('script');
                                script.id = 'pg-leaflet-js';
                                script.src = 'https://unpkg.com/leaflet@1.9.4/dist/leaflet.js';
                                script.onload = () => this.renderMap();
                                document.head.appendChild(script);
                            } else {
                                document.getElementById('pg-leaflet-js').addEventListener('load', () => this.renderMap());
                            }
                        },
                        renderMap() {
                            const el = document.getElementById('pg-geofence-map');
                            if (!el || this.map || !window.L) return;

                            const initial = @js($initialCenter);
                            this.map = L.map(el).setView([initial.lat, initial.lng], initial.zoom);
                            L.tileLayer('https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png', {
                                maxZoom: 19,
                                attribution: '&copy; OpenStreetMap'
                            }).addTo(this.map);

                            const existing = @js($existingZonesJson);
                            existing.forEach((z) => {
                                L.circle([z.lat, z.lng], {
                                    radius: z.radius,
                                    color: '#16a34a',
                                    fillColor: '#22c55e',
                                    fillOpacity: 0.14,
                                    weight: 1.5,
                                    dashArray: '4 4'
                                }).addTo(this.map).bindTooltip(z.name + ' (' + z.radius + ' m)');
                            });

                            this.map.on('click', (e) => {
                                this.setPin(e.latlng.lat, e.latlng.lng, false);
                            });

                            const latVal = parseFloat(this.$wire.latitude);
                            const lngVal = parseFloat(this.$wire.longitude);
                            if (!isNaN(latVal) && !isNaN(lngVal)) {
                                this.setPin(latVal, lngVal, true);
                            }
                        },
                        setPin(lat, lng, pan = true) {
                            const fixedLat = Number(lat).toFixed(6);
                            const fixedLng = Number(lng).toFixed(6);
                            this.$wire.set('latitude', fixedLat);
                            this.$wire.set('longitude', fixedLng);

                            if (!this.map || !window.L) return;
                            const latNum = parseFloat(fixedLat);
                            const lngNum = parseFloat(fixedLng);
                            const r = this.currentRadius();

                            if (!this.marker) {
                                this.marker = L.marker([latNum, lngNum], { draggable: true }).addTo(this.map);
                                this.marker.on('dragend', () => {
                                    const pos = this.marker.getLatLng();
                                    this.setPin(pos.lat, pos.lng, false);
                                });
                            } else {
                                this.marker.setLatLng([latNum, lngNum]);
                            }

                            if (!this.circle) {
                                this.circle = L.circle([latNum, lngNum], {
                                    radius: r,
                                    color: '#2563eb',
                                    fillColor: '#3b82f6',
                                    fillOpacity: 0.18,
                                    weight: 2
                                }).addTo(this.map);
                            } else {
                                this.circle.setLatLng([latNum, lngNum]);
                                this.circle.setRadius(r);
                            }

                            if (pan) {
                                this.map.setView([latNum, lngNum], Math.max(this.map.getZoom(), 16));
                            }
                        },
                        syncCircleRadius() {
                            if (this.circle) {
                                this.circle.setRadius(this.currentRadius());
                            }
                        },
                        resetPin() {
                            if (this.marker && this.map) {
                                this.map.removeLayer(this.marker);
                                this.marker = null;
                            }
                            if (this.circle && this.map) {
                                this.map.removeLayer(this.circle);
                                this.circle = null;
                            }
                            this.searchQuery = '';
                            this.searchResults = [];
                        },
                        async searchPlace() {
                            const q = this.searchQuery.trim();
                            if (q.length < 2) return;
                            this.geoError = '';
                            this.searching = true;
                            this.searchResults = [];
                            try {
                                const url = 'https://nominatim.openstreetmap.org/search?format=jsonv2&limit=5&q=' + encodeURIComponent(q);
                                const res = await fetch(url, { headers: { 'Accept-Language': 'id,en' } });
                                if (!res.ok) throw new Error('HTTP ' + res.status);
                                const items = await res.json();
                                if (!Array.isArray(items) || items.length === 0) {
                                    this.geoError = 'Lokasi tidak ditemukan. Coba kata kunci lain atau klik langsung di peta.';
                                } else {
                                    this.searchResults = items;
                                    const first = items[0];
                                    this.setPin(parseFloat(first.lat), parseFloat(first.lon), true);
                                }
                            } catch (e) {
                                this.geoError = 'Gagal mencari alamat. Silakan klik langsung di peta.';
                            } finally {
                                this.searching = false;
                            }
                        },
                        pickSearchResult(item) {
                            this.setPin(parseFloat(item.lat), parseFloat(item.lon), true);
                            this.searchResults = [];
                        },
                        detectLocation() {
                            this.geoError = '';
                            if (!navigator.geolocation) {
                                this.geoError = 'Browser tidak mendukung deteksi lokasi.';
                                return;
                            }
                            this.detecting = true;
                            navigator.geolocation.getCurrentPosition(
                                (pos) => {
                                    this.setPin(pos.coords.latitude, pos.coords.longitude, true);
                                    this.detecting = false;
                                },
                                (err) => {
                                    this.detecting = false;
                                    if (err.code === 1) {
                                        this.geoError = 'Izin akses lokasi ditolak di browser.';
                                    } else if (err.code === 2) {
                                        this.geoError = 'Lokasi saat ini tidak tersedia.';
                                    } else if (err.code === 3) {
                                        this.geoError = 'Waktu deteksi lokasi habis. Coba lagi.';
                                    } else {
                                        this.geoError = 'Gagal mendeteksi lokasi.';
                                    }
                                },
                                { enableHighAccuracy: true, timeout: 10000, maximumAge: 0 }
                            );
                        }
                    }"
                    x-on:pg-geofence-coords.window="setPin($event.detail.lat, $event.detail.lng, true)"
                    x-on:pg-geofence-reset.window="resetPin()"
                >
                    <div class="pg-inline-between" style="flex-wrap: wrap; gap: 0.5rem;">
                        <span class="pg-label" style="margin: 0;">Pilih titik di peta</span>
                        <div style="display: flex; flex-wrap: wrap; gap: 0.5rem;">
                            <button
                                type="button"
                                x-on:click="detectLocation()"
                                x-bind:disabled="detecting"
                                class="pg-btn-secondary"
                            >
                                <span x-show="!detecting">Deteksi lokasi saya</span>
                                <span x-show="detecting" x-cloak>Mendeteksi...</span>
                            </button>
                            @if ($hasLatestLocation)
                                <button type="button" wire:click="useLatestLocation" class="pg-btn-secondary">
                                    Gunakan lokasi HP terakhir
                                </button>
                            @endif
                        </div>
                    </div>

                    <div style="display: flex; gap: 0.5rem;">
                        <input
                            type="search"
                            x-model="searchQuery"
                            @keydown.enter.prevent="searchPlace()"
                            placeholder="Cari nama tempat atau alamat (mis. SDN 01, Rumah...)"
                            aria-label="Cari nama tempat atau alamat"
                            class="pg-input"
                            style="flex: 1;"
                        />
                        <button
                            type="button"
                            x-on:click="searchPlace()"
                            x-bind:disabled="searching"
                            class="pg-btn-secondary"
                            style="min-height: 44px; white-space: nowrap;"
                        >
                            <span x-show="!searching">Cari</span>
                            <span x-show="searching" x-cloak>Mencari...</span>
                        </button>
                    </div>

                    <div x-show="searchResults.length > 1" x-cloak class="pg-card" style="padding: 0.25rem 0;">
                        <template x-for="(item, idx) in searchResults" :key="idx">
                            <button
                                type="button"
                                x-on:click="pickSearchResult(item)"
                                class="pg-row-link"
                                style="width: 100%; text-align: left; background: transparent; border: none; padding: 0.5rem 0.75rem; font-size: 0.8125rem; cursor: pointer;"
                            >
                                <span x-text="item.display_name"></span>
                            </button>
                        </template>
                    </div>

                    <p x-show="geoError" x-text="geoError" x-cloak class="pg-error"></p>

                    <div wire:ignore>
                        <div
                            id="pg-geofence-map"
                            style="width: 100%; height: 300px; border-radius: 10px; border: 1px solid var(--pg-border); z-index: 1;"
                        ></div>
                    </div>

                    <div class="pg-inline-between" style="flex-wrap: wrap; gap: 0.5rem;">
                        <span class="pg-helper" style="margin: 0;">
                            <template x-if="$wire.latitude && $wire.longitude">
                                <span>Titik dipilih: <code x-text="$wire.latitude + ', ' + $wire.longitude"></code> (geser pin atau klik peta untuk ubah)</span>
                            </template>
                            <template x-if="!$wire.latitude || !$wire.longitude">
                                <span>Klik peta atau cari tempat untuk menentukan titik pusat zona aman.</span>
                            </template>
                        </span>
                        <button
                            type="button"
                            x-on:click="showManualCoords = !showManualCoords"
                            style="background: none; border: none; padding: 0; font-size: 0.8125rem; color: var(--pg-muted); text-decoration: underline; cursor: pointer;"
                        >
                            <span x-text="showManualCoords ? 'Sembunyikan koordinat manual' : 'Input koordinat manual'"></span>
                        </button>
                    </div>

                    @if ($errors->has('latitude') || $errors->has('longitude'))
                        <p class="pg-error">{{ $errors->first('latitude') ?: $errors->first('longitude') }}</p>
                    @endif

                    <div x-show="showManualCoords" x-cloak class="pg-grid-2">
                        <div>
                            <label for="latitude" class="pg-label-sm">Latitude</label>
                            <input
                                id="latitude"
                                type="number"
                                step="any"
                                wire:model="latitude"
                                x-on:change="if ($wire.latitude && $wire.longitude) setPin(parseFloat($wire.latitude), parseFloat($wire.longitude), true)"
                                placeholder="-6.2088"
                                class="pg-input"
                            />
                            @error('latitude')
                                <p class="pg-error">{{ $message }}</p>
                            @enderror
                        </div>
                        <div>
                            <label for="longitude" class="pg-label-sm">Longitude</label>
                            <input
                                id="longitude"
                                type="number"
                                step="any"
                                wire:model="longitude"
                                x-on:change="if ($wire.latitude && $wire.longitude) setPin(parseFloat($wire.latitude), parseFloat($wire.longitude), true)"
                                placeholder="106.8456"
                                class="pg-input"
                            />
                            @error('longitude')
                                <p class="pg-error">{{ $message }}</p>
                            @enderror
                        </div>
                    </div>
                </div>

                <div class="pg-section-divider">
                    <span class="pg-label">Radius aman</span>
                    <div class="pg-pill-group">
                        @foreach ($radiusPresets as $value => $label)
                            <button
                                type="button"
                                wire:click="selectRadiusPreset('{{ $value }}')"
                                class="pg-pill-btn {{ (string) $radiusPreset === (string) $value ? 'is-active' : '' }}"
                            >
                                {{ $label }}
                            </button>
                        @endforeach
                    </div>

                    @if ($radiusPreset === 'custom')
                        <div style="margin-top: 1rem; max-width: 16rem;">
                            <label for="customRadius" class="pg-label-sm">Radius kustom (meter)</label>
                            <input id="customRadius" type="number" min="50" max="10000" wire:model.live="customRadius" class="pg-input" />
                            @error('customRadius')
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
                    Simpan zona
                </button>
            </div>
        </form>

        <div class="pg-stack-sm">
            <h2 class="pg-title-sm">Zona aman yang aktif</h2>

            @if ($geofences->isEmpty())
                <div class="pg-card pg-empty-box">
                    Belum ada zona aman. Yang Anda simpan akan muncul di sini.
                </div>
            @else
                <div class="pg-card">
                    @foreach ($geofences as $gf)
                        <div class="pg-row-item {{ $loop->first ? 'pg-row-item-first' : '' }}">
                            <div>
                                <div class="pg-row-title">{{ $gf->name }}</div>
                                <div class="pg-row-sub">{{ $gf->latitude }}, {{ $gf->longitude }} &middot; Radius {{ $gf->radius_meters }} m</div>
                            </div>
                            <button
                                type="button"
                                wire:click="deleteGeofence({{ $gf->id }})"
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
