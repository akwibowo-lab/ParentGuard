<?php

namespace Database\Factories;

use App\Models\Device;
use App\Models\User;
use Illuminate\Database\Eloquent\Factories\Factory;
use Illuminate\Support\Str;

/**
 * @extends \Illuminate\Database\Eloquent\Factories\Factory<\App\Models\Device>
 */
class DeviceFactory extends Factory
{
    protected $model = Device::class;

    public function definition(): array
    {
        $plainToken = Str::random(40);

        return [
            'user_id' => User::factory(),
            'name' => 'HP ' . fake()->firstName(),
            'token_hash' => hash('sha256', $plainToken),
            'fcm_token' => 'fcm_' . Str::random(32),
            'locked_packages' => [],
            'last_seen_at' => now(),
        ];
    }

    /**
     * Set a known plain token for testing auth.
     */
    public function withToken(string $plainToken): static
    {
        return $this->state(fn (array $attributes) => [
            'token_hash' => hash('sha256', $plainToken),
        ]);
    }
}
