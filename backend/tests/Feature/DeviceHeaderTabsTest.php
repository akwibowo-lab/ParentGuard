<?php

namespace Tests\Feature;

use App\Http\Middleware\TrackOpenDeviceTabs;
use App\Models\Device;
use App\Models\User;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Illuminate\Support\Facades\Hash;
use Tests\TestCase;

class DeviceHeaderTabsTest extends TestCase
{
    use RefreshDatabase;

    public function test_opening_devices_adds_header_tabs_and_closing_removes_them(): void
    {
        $user = User::factory()->create([
            'web_pin_hash' => Hash::make('1234567'),
        ]);

        $d1 = Device::create([
            'user_id' => $user->id,
            'name' => 'Tablet Adik',
            'token_hash' => hash('sha256', 'tok-1'),
            'locked_packages' => [],
        ]);

        $d2 = Device::create([
            'user_id' => $user->id,
            'name' => 'Adik A54',
            'token_hash' => hash('sha256', 'tok-2'),
            'locked_packages' => [],
        ]);

        $this->actingAs($user)
            ->withSession(['pg_pin_verified' => true])
            ->get("/admin/devices/{$d1->id}")
            ->assertOk()
            ->assertSee('pg-device-tabs', false)
            ->assertSee('Tablet Adik');

        // Buka device kedua -> kedua tab tampil di header
        $this->actingAs($user)
            ->get("/admin/devices/{$d2->id}")
            ->assertOk()
            ->assertSee('Tablet Adik')
            ->assertSee('Adik A54');

        // Tutup tab aktif d2 -> redirect ke /admin/devices dan hanya d1 tersisa
        $this->actingAs($user)
            ->post(route('pg.device-tabs.close', ['device' => $d2->id]), [
                'active_device_id' => $d2->id,
            ])
            ->assertRedirect('/admin/devices');

        $tabs = session(TrackOpenDeviceTabs::SESSION_KEY);
        $this->assertCount(1, $tabs);
        $this->assertSame($d1->id, $tabs[0]['id']);
    }
}
