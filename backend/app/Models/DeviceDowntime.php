<?php

namespace App\Models;

use Carbon\Carbon;
use Illuminate\Database\Eloquent\Factories\HasFactory;
use Illuminate\Database\Eloquent\Model;

class DeviceDowntime extends Model
{
    use HasFactory;

    protected $fillable = [
        'device_id',
        'name',
        'start_time',
        'end_time',
        'days_of_week',
        'blocked_packages',
        'is_active',
    ];

    protected $casts = [
        'days_of_week' => 'array',
        'blocked_packages' => 'array',
        'is_active' => 'boolean',
    ];

    public function device()
    {
        return $this->belongsTo(Device::class);
    }

    /**
     * Memeriksa apakah waktu saat ini (atau waktu tertentu) berada dalam rentang downtime aktif.
     */
    public function isCurrentlyActive(?Carbon $now = null): bool
    {
        if (!$this->is_active) {
            return false;
        }

        $now = $now ?? Carbon::now();
        $dayOfWeek = $now->dayOfWeekIso; // 1 (Senin) .. 7 (Minggu)

        if (!empty($this->days_of_week) && !in_array($dayOfWeek, $this->days_of_week)) {
            return false;
        }

        $currentMinutes = $now->hour * 60 + $now->minute;

        [$startH, $startM] = explode(':', $this->start_time);
        $startMinutes = (int) $startH * 60 + (int) $startM;

        [$endH, $endM] = explode(':', $this->end_time);
        $endMinutes = (int) $endH * 60 + (int) $endM;

        if ($startMinutes <= $endMinutes) {
            // Rentang dalam satu hari yang sama, misal 13:00 - 15:00
            return $currentMinutes >= $startMinutes && $currentMinutes <= $endMinutes;
        } else {
            // Rentang lintas tengah malam, misal 21:00 - 06:00
            return $currentMinutes >= $startMinutes || $currentMinutes <= $endMinutes;
        }
    }
}

