<?php

namespace App\Models;

use Illuminate\Database\Eloquent\Factories\HasFactory;
use Illuminate\Database\Eloquent\Model;

class UsageReport extends Model
{
    use HasFactory;

    protected $fillable = ['device_id', 'period_start', 'period_end', 'apps'];
    protected $casts = ['apps' => 'array', 'period_start' => 'datetime', 'period_end' => 'datetime'];

    public function device()
    {
        return $this->belongsTo(Device::class);
    }
}
