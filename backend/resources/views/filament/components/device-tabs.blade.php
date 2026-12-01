@php
    use App\Http\Middleware\TrackOpenDeviceTabs;
    use App\Models\Message;
    use Illuminate\Support\Facades\Auth;

    $tabs = Auth::check() ? session(TrackOpenDeviceTabs::SESSION_KEY, []) : [];
    $activeDeviceId = null;
    if (preg_match('#^admin/devices/(\d+)(?:/|$)#', request()->path(), $m)) {
        $activeDeviceId = (int) $m[1];
    }

    $unreadByDevice = [];
    if (Auth::check() && ! empty($tabs)) {
        $tabIds = array_values(array_filter(array_map(fn ($t) => (int) ($t['id'] ?? 0), $tabs)));
        if (! empty($tabIds)) {
            $unreadByDevice = Message::query()
                ->selectRaw('device_id, COUNT(*) as total')
                ->whereIn('device_id', $tabIds)
                ->where('sender', 'child')
                ->where('created_at', '>=', now()->subDays(30))
                ->whereNull('read_at')
                ->groupBy('device_id')
                ->pluck('total', 'device_id')
                ->all();
        }
    }
@endphp

@if (Auth::check() && ! empty($tabs))
    <nav class="pg-device-tabs" aria-label="Tab perangkat terbuka">
        @foreach ($tabs as $tab)
            @php
                $tabId = (int) ($tab['id'] ?? 0);
                $tabName = (string) ($tab['name'] ?? 'Perangkat');
                $isActive = $activeDeviceId === $tabId;
                $tabUnread = (int) ($unreadByDevice[$tabId] ?? 0);
            @endphp
            <div class="pg-device-tab {{ $isActive ? 'is-active' : '' }}">
                <a
                    href="{{ url('/admin/devices/' . $tabId) }}"
                    class="pg-device-tab-link"
                    title="{{ $tabName }}"
                >
                    <x-filament::icon icon="heroicon-o-device-phone-mobile" class="pg-device-tab-icon" />
                    <span class="pg-device-tab-name">{{ $tabName }}</span>
                    @if ($tabUnread > 0)
                        <span class="pg-badge pg-badge-danger" style="padding: 0.1rem 0.45rem; font-size: 0.7rem;">
                            {{ $tabUnread }}
                        </span>
                    @endif
                </a>
                <form method="POST" action="{{ route('pg.device-tabs.close', ['device' => $tabId]) }}" style="display: inline-flex; margin: 0;">
                    @csrf
                    <input type="hidden" name="active_device_id" value="{{ $activeDeviceId ?? '' }}" />
                    <button
                        type="submit"
                        class="pg-device-tab-close"
                        aria-label="Tutup tab {{ $tabName }}"
                        title="Tutup tab"
                    >
                        <svg width="14" height="14" viewBox="0 0 20 20" fill="none" aria-hidden="true">
                            <path d="M6 6L14 14M14 6L6 14" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" />
                        </svg>
                    </button>
                </form>
            </div>
        @endforeach
    </nav>
@endif
