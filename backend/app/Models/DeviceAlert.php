<?php

namespace App\Models;

use Illuminate\Database\Eloquent\Factories\HasFactory;
use Illuminate\Database\Eloquent\Model;

class DeviceAlert extends Model
{
    use HasFactory;

    protected $fillable = ['device_id', 'type', 'message', 'details', 'read_at'];
    protected $casts = [
        'details' => 'array',
        'read_at' => 'datetime',
    ];

    public function device()
    {
        return $this->belongsTo(Device::class);
    }
}

