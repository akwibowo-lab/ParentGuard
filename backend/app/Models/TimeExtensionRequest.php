<?php

namespace App\Models;

use Illuminate\Database\Eloquent\Model;
use Illuminate\Database\Eloquent\Relations\BelongsTo;

class TimeExtensionRequest extends Model
{
    protected $fillable = [
        'device_id',
        'package_name',
        'app_name',
        'requested_minutes',
        'status',
        'responded_at',
    ];

    protected $casts = [
        'requested_minutes' => 'integer',
        'responded_at' => 'datetime',
    ];

    public function device(): BelongsTo
    {
        return $this->belongsTo(Device::class);
    }
}
