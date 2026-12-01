@php
    $path = trim(request()->path(), '/');
    $segments = $path === '' ? [] : explode('/', $path);

    // Tampilkan hanya di sub-halaman non-device (mis. /admin/profile); halaman /admin/devices/* sudah punya breadcrumb "← Semua HP Anak"
    $isSubPage = count($segments) >= 2
        && ($segments[0] ?? '') === 'admin'
        && ! in_array(($segments[1] ?? ''), ['login', 'devices'], true);

    $fallbackUrl = url('/admin');
    $fallbackLabel = 'Beranda';

    if ($isSubPage) {
        if (($segments[1] ?? '') === 'devices') {
            if (count($segments) >= 4 && is_numeric($segments[2] ?? null)) {
                $fallbackUrl = url('/admin/devices/' . $segments[2]);
                $fallbackLabel = 'Detail HP';
            } elseif (count($segments) === 3) {
                $fallbackUrl = url('/admin/devices');
                $fallbackLabel = 'Daftar HP Anak';
            } else {
                $fallbackUrl = url('/admin');
                $fallbackLabel = 'Beranda';
            }
        }
    }
@endphp

@if ($isSubPage)
    <div class="pg-back-bar">
        <button
            type="button"
            class="pg-back-btn"
            data-fallback-url="{{ $fallbackUrl }}"
            aria-label="Kembali ke {{ $fallbackLabel }}"
            onclick="(function(btn){
                var fallback = btn.getAttribute('data-fallback-url');
                if (window.history.length > 1 && document.referrer) {
                    try {
                        var ref = new URL(document.referrer);
                        if (ref.origin === window.location.origin && ref.pathname !== window.location.pathname) {
                            window.history.back();
                            return;
                        }
                    } catch (e) {}
                }
                window.location.assign(fallback);
            })(this)"
        >
            <svg width="20" height="20" viewBox="0 0 20 20" fill="none" aria-hidden="true">
                <path d="M12.5 15L7.5 10L12.5 5" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" />
            </svg>
            <span>{{ __('pg.back') }}</span>
        </button>
    </div>
@endif
