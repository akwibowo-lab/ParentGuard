<?php

namespace App\Http\Middleware;

use App\Models\Device;
use Closure;
use Illuminate\Http\Request;
use Illuminate\Support\Facades\Auth;
use Symfony\Component\HttpFoundation\Response;

/**
 * Catat tab HP anak yang dibuka di session untuk navigasi cepat di topbar.
 */
class TrackOpenDeviceTabs
{
    public const SESSION_KEY = 'pg_open_device_tabs';
    private const MAX_TABS = 8;

    public function handle(Request $request, Closure $next): Response
    {
        $user = Auth::user();
        if ($user && preg_match('#^admin/devices/(\d+)(?:/|$)#', $request->path(), $m)) {
            $deviceId = (int) $m[1];
            $device = Device::query()
                ->accessibleBy($user->id)
                ->select(['id', 'name'])
                ->find($deviceId);

            if ($device) {
                $tabs = $request->session()->get(self::SESSION_KEY, []);
                if (! is_array($tabs)) {
                    $tabs = [];
                }

                $found = false;
                foreach ($tabs as &$tab) {
                    if ((int) ($tab['id'] ?? 0) === $device->id) {
                        $tab['name'] = $device->name;
                        $found = true;
                        break;
                    }
                }
                unset($tab);

                if (! $found) {
                    $tabs[] = ['id' => $device->id, 'name' => $device->name];
                    if (count($tabs) > self::MAX_TABS) {
                        $tabs = array_slice($tabs, -self::MAX_TABS);
                    }
                }

                $request->session()->put(self::SESSION_KEY, array_values($tabs));
            }
        }

        return $next($request);
    }
}
