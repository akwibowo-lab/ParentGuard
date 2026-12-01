<?php

namespace Tests\Feature;

use App\Models\User;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Illuminate\Support\Facades\Hash;
use Tests\TestCase;

class PwaAssetsTest extends TestCase
{
    use RefreshDatabase;

    public function test_filament_panel_includes_ios_safari_pwa_meta_tags_and_service_worker_registration(): void
    {
        $loginRes = $this->get('/admin/login');
        $loginRes->assertOk()
            ->assertSee('manifest.webmanifest', false)
            ->assertSee('apple-touch-icon', false)
            ->assertSee('name="apple-mobile-web-app-capable" content="yes"', false)
            ->assertSee('name="apple-mobile-web-app-status-bar-style"', false)
            ->assertSee('viewport-fit=cover', false)
            ->assertSee("serviceWorker.register('/sw.js'", false)
            ->assertDontSee('user-scalable=no', false)
            ->assertDontSee('maximum-scale=1', false);

        $user = User::factory()->create([
            'web_pin_hash' => Hash::make('1234567'),
        ]);
        $dashRes = $this->actingAs($user)
            ->withSession(['pg_pin_verified' => true])
            ->get('/admin');
        $dashRes->assertOk()
            ->assertSee('manifest.webmanifest', false)
            ->assertSee('icons/apple-touch-icon.png', false)
            ->assertSee('viewport-fit=cover', false);
    }

    public function test_manifest_icons_and_service_worker_files_are_valid(): void
    {
        $manifestPath = public_path('manifest.webmanifest');
        $this->assertFileExists($manifestPath);

        $manifest = json_decode((string) file_get_contents($manifestPath), true);
        $this->assertIsArray($manifest);
        $this->assertSame('ParentGuard', $manifest['name'] ?? null);
        $this->assertSame('/admin', $manifest['start_url'] ?? null);
        $this->assertSame('standalone', $manifest['display'] ?? null);
        $this->assertNotEmpty($manifest['icons'] ?? []);

        foreach ($manifest['icons'] as $icon) {
            $iconPath = public_path(ltrim((string) ($icon['src'] ?? ''), '/'));
            $this->assertFileExists($iconPath);
            $this->assertGreaterThan(500, filesize($iconPath));
        }

        $this->assertFileExists(public_path('icons/apple-touch-icon.png'));
        $this->assertFileExists(public_path('apple-touch-icon.png'));
        $this->assertFileExists(public_path('offline.html'));

        $swPath = public_path('sw.js');
        $this->assertFileExists($swPath);
        $swContent = (string) file_get_contents($swPath);
        $this->assertStringContainsString("'/api/'", $swContent);
        $this->assertStringContainsString("'/livewire/'", $swContent);
        $this->assertStringContainsString("'/offline.html'", $swContent);
    }
}
