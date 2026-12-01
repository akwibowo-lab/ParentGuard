<?php

namespace App\Models;

use Carbon\CarbonInterface;
use Illuminate\Database\Eloquent\Factories\HasFactory;
use Illuminate\Database\Eloquent\Model;

class DeviceTimeLimit extends Model
{
    use HasFactory;

    protected $fillable = [
        'device_id',
        'package_name',
        'daily_limit_minutes',
        'weekend_limit_minutes',
        'used_seconds_today',
        'usage_updated_at',
        'is_active',
        'paused_by_block',
    ];

    protected $casts = [
        'daily_limit_minutes' => 'integer',
        'weekend_limit_minutes' => 'integer',
        'used_seconds_today' => 'integer',
        'usage_updated_at' => 'datetime',
        'is_active' => 'boolean',
        'paused_by_block' => 'boolean',
    ];

    public function device()
    {
        return $this->belongsTo(Device::class);
    }

    public function usedMinutesToday(): int
    {
        if (!$this->usage_updated_at || !$this->usage_updated_at->isToday()) {
            return 0;
        }
        return (int) floor(($this->used_seconds_today ?? 0) / 60);
    }

    public function effectiveLimitMinutes(?CarbonInterface $at = null): int
    {
        $target = $at ?? now();
        if ($target->isWeekend() && $this->weekend_limit_minutes !== null && $this->weekend_limit_minutes > 0) {
            return (int) $this->weekend_limit_minutes;
        }

        return (int) $this->daily_limit_minutes;
    }

    public function remainingMinutesToday(): int
    {
        return max(0, $this->effectiveLimitMinutes() - $this->usedMinutesToday());
    }
}

