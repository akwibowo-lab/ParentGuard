<?php

namespace Tests\Feature;

use App\Models\Device;
use App\Models\User;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Tests\TestCase;

class FrpPolicyTest extends TestCase
{
    use RefreshDatabase;

    public function test_frp_is_disabled_by_default_and_requires_accounts(): void
    {
        $user = User::factory()->create();
        $device = Device::create([
            'user_id' => $user->id,
            'name' => 'HP Anak',
            'token_hash' => hash('sha256', 'tok-frp-1'),
        ]);

        $frp = $device->effectiveDesiredState()['frp'];
        $this->assertFalse($frp['enabled']);
        $this->assertSame([], $frp['accounts']);

        $device->bumpDesiredState([
            'frp' => [
                'enabled' => true,
                'accounts' => [],
            ],
        ]);
        $device->refresh();
        $this->assertFalse($device->effectiveDesiredState()['frp']['enabled']);

        $device->bumpDesiredState([
            'frp' => [
                'enabled' => true,
                'accounts' => [' Ortu@Gmail.com '],
            ],
        ]);
        $device->refresh();
        $this->assertTrue($device->effectiveDesiredState()['frp']['enabled']);
        $this->assertSame(['ortu@gmail.com'], $device->effectiveDesiredState()['frp']['accounts']);
    }
}
