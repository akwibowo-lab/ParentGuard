<?php

namespace Database\Factories;

use App\Models\Device;
use App\Models\UsageReport;
use Illuminate\Database\Eloquent\Factories\Factory;

/**
 * @extends \Illuminate\Database\Eloquent\Factories\Factory<\App\Models\UsageReport>
 */
class UsageReportFactory extends Factory
{
    protected $model = UsageReport::class;

    public function definition(): array
    {
        return [
            'device_id' => Device::factory(),
            'period_start' => now()->subDay(),
            'period_end' => now(),
            'apps' => [
                ['package' => 'com.google.android.youtube', 'seconds' => 3600],
                ['package' => 'com.whatsapp', 'seconds' => 1800],
            ],
        ];
    }
}
