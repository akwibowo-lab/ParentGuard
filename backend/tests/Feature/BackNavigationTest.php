<?php

namespace Tests\Feature;

use App\Models\Device;
use App\Models\User;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Tests\TestCase;

class BackNavigationTest extends TestCase
{
    use RefreshDatabase;

    public function test_back_button_appears_on_subpages_with_correct_fallback_and_not_on_root(): void
    {
        $user = User::factory()->create([
            'web_pin_hash' => \Illuminate\Support\Facades\Hash::make('1234567'),
        ]);
        $device = Device::create([
            'user_id' => $user->id,
            'name' => 'HP Anak Nav',
            'token_hash' => hash('sha256', 'nav-test-token'),
            'locked_packages' => [],
        ]);

        // Root dashboard tidak menampilkan tombol kembali
        $this->actingAs($user)
            ->withSession(['pg_pin_verified' => true])
            ->get('/admin')
            ->assertOk()
            ->assertDontSee('class="pg-back-btn"', false);

        // Profil -> fallback ke /admin
        $this->actingAs($user)
            ->withSession(['pg_pin_verified' => true])
            ->get('/admin/profile')
            ->assertOk()
            ->assertSee('class="pg-back-btn"', false)
            ->assertSee('data-fallback-url="' . url('/admin') . '"', false);

        // Detail HP & sub-halaman perangkat memakai breadcrumb "← Semua HP Anak" / "← Nama HP"
        $this->actingAs($user)
            ->withSession(['pg_pin_verified' => true])
            ->get("/admin/devices/{$device->id}")
            ->assertOk()
            ->assertDontSee('class="pg-back-btn"', false);

        foreach (['time-limits', 'locked-apps', 'pair', 'web-filter', 'advanced'] as $sub) {
            $this->actingAs($user)
                ->withSession(['pg_pin_verified' => true])
                ->get("/admin/devices/{$device->id}/{$sub}")
                ->assertOk()
                ->assertDontSee('class="pg-back-btn"', false);
        }
    }
}
