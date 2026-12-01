<?php

namespace Tests\Feature;

use App\Filament\Resources\Devices\Pages\ManageSchoolTime;
use App\Models\Device;
use App\Models\DeviceCommand;
use App\Models\User;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Livewire\Livewire;
use Tests\TestCase;

class SchoolTimeTest extends TestCase
{
    use RefreshDatabase;

    public function test_school_time_is_disabled_by_default_and_excludes_blocked_apps(): void
    {
        $user = User::factory()->create();
        $device = Device::create([
            'user_id' => $user->id,
            'name' => 'HP Anak',
            'token_hash' => hash('sha256', 'tok-st-1'),
            'locked_packages' => ['com.blocked.app'],
            'desired_state' => [
                'locked_packages' => ['com.blocked.app'],
                'school_time' => [
                    'enabled' => true,
                    'mode' => 'whitelist',
                    'whitelist_packages' => ['com.blocked.app', 'com.allowed.study'],
                ],
            ],
        ]);

        $st = $device->effectiveDesiredState()['school_time'];
        $this->assertTrue($st['enabled']);
        $this->assertSame('whitelist', $st['mode']);
        $this->assertSame(['com.allowed.study'], $st['whitelist_packages']);

        $freshDevice = Device::create([
            'user_id' => $user->id,
            'name' => 'HP Baru',
            'token_hash' => hash('sha256', 'tok-st-2'),
        ]);
        $this->assertFalse($freshDevice->effectiveDesiredState()['school_time']['enabled']);
        $this->assertSame('full_lock', $freshDevice->effectiveDesiredState()['school_time']['mode']);
    }

    public function test_manage_school_time_saves_config_and_dispatches_end_command(): void
    {
        $user = User::factory()->create(['email_verified_at' => now()]);
        $device = Device::create([
            'user_id' => $user->id,
            'name' => 'HP Anak',
            'token_hash' => hash('sha256', 'tok-st-3'),
            'locked_packages' => ['com.blocked.game'],
            'installed_apps' => [
                ['package' => 'com.blocked.game', 'name' => 'Game'],
                ['package' => 'com.duolingo', 'name' => 'Duolingo'],
            ],
        ]);

        $this->actingAs($user);

        Livewire::test(ManageSchoolTime::class, ['record' => $device->id])
            ->set('enabled', true)
            ->set('mode', 'whitelist')
            ->set('startTime', '07:00')
            ->set('endTime', '12:00')
            ->set('whitelistPackages', ['com.blocked.game', 'com.duolingo'])
            ->call('saveSchoolTime')
            ->call('endSchoolTimeNow');

        $device->refresh();
        $st = $device->effectiveDesiredState()['school_time'];
        $this->assertTrue($st['enabled']);
        $this->assertSame(['com.duolingo'], $st['whitelist_packages']);

        $this->assertDatabaseHas('device_commands', [
            'device_id' => $device->id,
            'command' => 'end_school_time',
        ]);
    }
}
