@php
    use App\Models\Device;
    use Illuminate\Support\Facades\Auth;

    $activeDevice = null;
    $path = trim(request()->path(), '/');

    // Tampilkan hanya pada halaman perangkat aktif (/admin/devices/{id} dan sub-halamannya), kecuali halaman chat sendiri.
    if (
        Auth::check()
        && preg_match('#^admin/devices/(\d+)(?:/(.+))?$#', $path, $matches)
        && (($matches[2] ?? '') !== 'chat')
    ) {
        $activeDevice = Device::query()
            ->accessibleBy(Auth::id())
            ->select(['id'])
            ->find((int) $matches[1]);
    }
@endphp

@if ($activeDevice)
    @livewire('device-chat-widget', ['deviceId' => $activeDevice->id], key('device-chat-widget-' . $activeDevice->id))
@endif
