<?php

namespace App\Models;

use Illuminate\Database\Eloquent\Model;
use Illuminate\Database\Eloquent\Relations\BelongsTo;

class Message extends Model
{
    public $timestamps = false;

    protected $fillable = [
        'device_id',
        'sender',
        'type',
        'body',
        'meta',
        'client_uuid',
        'delivered_at',
        'read_at',
        'created_at',
    ];

    protected $casts = [
        'meta' => 'array',
        'delivered_at' => 'datetime',
        'read_at' => 'datetime',
        'created_at' => 'datetime',
    ];

    public function device(): BelongsTo
    {
        return $this->belongsTo(Device::class);
    }
}
