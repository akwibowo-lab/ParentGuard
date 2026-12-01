<?php

namespace Tests\Feature;

use App\Filament\Resources\Devices\Pages\ManageWebFilter;
use App\Models\Device;
use App\Models\User;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Tests\TestCase;

class WebFilterTest extends TestCase
{
    use RefreshDatabase;

    public function test_domain_normalization_and_deduplication(): void
    {
        $this->assertSame('tiktok.com', ManageWebFilter::normalizeDomain('https://TikTok.com/explore?a=1'));
        $this->assertSame('sub.domain.org', ManageWebFilter::normalizeDomain('*.sub.domain.org.'));
        $this->assertNull(ManageWebFilter::normalizeDomain('invalid'));
    }

    public function test_web_filter_desired_state_syncs_and_records_applied_chrome_status(): void
    {
        $user = User::factory()->create();
        $plainToken = 'test-token-wf-' . uniqid();
        $device = Device::create([
            'user_id' => $user->id,
            'name' => 'HP Anak WF',
            'token_hash' => hash('sha256', $plainToken),
        ]);

        $version = $device->bumpDesiredState([
            'web_filter' => [
                'mode' => 'allow',
                'domains' => ['kemdikbud.go.id', 'classroom.google.com'],
                'disable_incognito' => true,
                'disable_doh' => true,
                'force_safe_search' => true,
                'suspend_other_browsers' => true,
            ],
        ]);

        $res = $this->withHeaders(['Authorization' => "Bearer {$plainToken}"])
            ->postJson('/api/device/sync', [
                'applied_version' => $version,
                'source' => 'sync',
                'applied_state' => [
                    'locked_packages' => [],
                    'web_filter' => [
                        'mode' => 'allow',
                        'domains' => ['kemdikbud.go.id', 'classroom.google.com'],
                        'chrome_installed' => true,
                        'other_browsers_suspended' => ['com.sec.android.app.sbrowser'],
                    ],
                ],
            ]);

        $res->assertOk()
            ->assertJsonPath('desired_version', $version)
            ->assertJsonPath('desired_state.web_filter.mode', 'allow')
            ->assertJsonPath('desired_state.web_filter.force_safe_search', true)
            ->assertJsonPath('in_sync', true);

        $device->refresh();
        $this->assertTrue($device->applied_state['web_filter']['chrome_installed']);
        $this->assertSame(['com.sec.android.app.sbrowser'], $device->applied_state['web_filter']['other_browsers_suspended']);
    }
}
