@php
    $targetDevice = $device ?? $getRecord();
    $routeLocations = $targetDevice->locations()
        ->where('recorded_at', '>=', now()->subHours(24))
        ->orderBy('recorded_at')
        ->limit(100)
        ->get();
    $location = $routeLocations->last() ?? $targetDevice->locations()->latest('recorded_at')->first();
    $routePointsJson = $routeLocations->map(fn ($loc) => [
        'lat' => (float) $loc->latitude,
        'lng' => (float) $loc->longitude,
        'time' => $loc->recorded_at?->timezone(config('app.timezone', 'Asia/Jakarta'))->format('H:i') ?? '',
        'acc' => $loc->accuracy ? round($loc->accuracy) : null,
    ])->values();
@endphp

@if ($location)
    <div class="pg-stack-sm">
        <div class="pg-map-header">
            <div>
                <span style="font-family: ui-monospace, monospace; color: var(--pg-text);">{{ $location->latitude }}, {{ $location->longitude }}</span>
                @if ($location->accuracy)
                    <span style="font-size: 0.75rem; color: var(--pg-muted); margin-left: 0.25rem;">(&plusmn;{{ round($location->accuracy) }}m)</span>
                @endif
                @if ($routeLocations->count() > 1)
                    <span style="font-size: 0.75rem; color: var(--pg-muted); margin-left: 0.35rem;">&middot; Rute {{ $routeLocations->count() }} titik (24j)</span>
                @endif
            </div>
            <a href="https://www.openstreetmap.org/?mlat={{ $location->latitude }}&mlon={{ $location->longitude }}#map=16/{{ $location->latitude }}/{{ $location->longitude }}"
               target="_blank"
               rel="noopener noreferrer"
               style="font-size: 0.75rem; font-weight: 600; color: var(--pg-text); text-decoration: underline; min-height: 44px; display: inline-flex; align-items: center;">
                Buka peta
            </a>
        </div>
        <div
            wire:ignore
            class="pg-map-frame"
            x-data="{
                mapId: 'pg-route-map-{{ $targetDevice->id }}',
                map: null,
                init() {
                    this.$nextTick(() => this.bootMap());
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
                    const el = document.getElementById(this.mapId);
                    if (!el || this.map || !window.L) return;

                    const points = @js($routePointsJson);
                    const latest = { lat: {{ (float) $location->latitude }}, lng: {{ (float) $location->longitude }} };

                    this.map = L.map(el).setView([latest.lat, latest.lng], 16);
                    L.tileLayer('https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png', {
                        maxZoom: 19,
                        attribution: '&copy; OpenStreetMap'
                    }).addTo(this.map);

                    if (points.length > 1) {
                        const latLngs = points.map(p => [p.lat, p.lng]);
                        const line = L.polyline(latLngs, {
                            color: '#2563eb',
                            weight: 3,
                            opacity: 0.75
                        }).addTo(this.map);

                        points.slice(0, -1).forEach((p) => {
                            L.circleMarker([p.lat, p.lng], {
                                radius: 4,
                                color: '#2563eb',
                                fillColor: '#ffffff',
                                fillOpacity: 1,
                                weight: 2
                            }).addTo(this.map).bindTooltip(p.time ? ('Pukul ' + p.time) : 'Riwayat');
                        });

                        this.map.fitBounds(line.getBounds(), { padding: [24, 24], maxZoom: 16 });
                    }

                    L.marker([latest.lat, latest.lng])
                        .addTo(this.map)
                        .bindTooltip('Lokasi terakhir', { direction: 'top' });
                }
            }"
        >
            <div id="pg-route-map-{{ $targetDevice->id }}" style="width: 100%; height: 100%; z-index: 1;"></div>
        </div>
        <p class="pg-helper" style="margin: 0;">
            Diperbarui {{ $location->recorded_at?->locale('id')->diffForHumans() ?? 'baru saja' }}
        </p>
    </div>
@else
    <p class="pg-subtitle" style="margin: 0;">
        Belum ada riwayat lokasi. Tekan Lacak Sekarang untuk meminta pembaruan.
    </p>
@endif
