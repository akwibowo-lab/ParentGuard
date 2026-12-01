<?php

namespace Database\Seeders;

use App\Models\Device;
use App\Models\User;
use Illuminate\Database\Seeder;
use Illuminate\Support\Facades\Hash;

class TestPairingSeeder extends Seeder
{
    public function run(): void
    {
        $user = User::firstOrCreate(
            ['email' => 'admin@parentguard.test'],
            [
                'name' => 'Orang Tua Uji',
                'password' => Hash::make('password123'),
            ]
        );

        $token = 'pg_test_pairing_token_0123456789abcdef';
        $device = Device::firstOrCreate(
            ['name' => 'HP Anak Uji AVD'],
            [
                'user_id' => $user->id,
                'token_hash' => hash('sha256', $token),
                'locked_packages' => [],
            ]
        );

        echo "PAIRING_TOKEN: {$token} | DEVICE_ID: {$device->id}\n";
    }
}

