<?php

use App\Http\Middleware\TrackOpenDeviceTabs;
use Illuminate\Http\Request;
use Illuminate\Support\Facades\Route;

Route::redirect('/', '/admin');

Route::post('/admin/device-tabs/{device}/close', function (Request $request, int $device) {
    $tabs = $request->session()->get(TrackOpenDeviceTabs::SESSION_KEY, []);
    $remaining = array_values(array_filter(
        is_array($tabs) ? $tabs : [],
        fn ($t): bool => (int) ($t['id'] ?? 0) !== $device,
    ));
    $request->session()->put(TrackOpenDeviceTabs::SESSION_KEY, $remaining);

    $activeDeviceId = (int) $request->input('active_device_id', 0);
    if ($activeDeviceId === $device) {
        return redirect()->to('/admin/devices');
    }

    return back();
})->middleware('auth')->name('pg.device-tabs.close');
