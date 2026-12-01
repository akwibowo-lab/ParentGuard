<?php

namespace App\Models;

use Illuminate\Database\Eloquent\Factories\HasFactory;
use Illuminate\Database\Eloquent\Model;
use Illuminate\Database\Eloquent\Relations\BelongsTo;

class ParentAuditLog extends Model
{
    use HasFactory;

    public $timestamps = false;

    protected $fillable = [
        'device_id',
        'user_id',
        'action',
        'summary',
        'meta',
        'created_at',
    ];

    protected $casts = [
        'meta' => 'array',
        'created_at' => 'datetime',
    ];

    public function device(): BelongsTo
    {
        return $this->belongsTo(Device::class);
    }

    public function user(): BelongsTo
    {
        return $this->belongsTo(User::class);
    }

    public static function record(
        Device $device,
        ?User $user,
        string $action,
        string $summary,
        array $meta = [],
    ): self {
        return self::create([
            'device_id' => $device->id,
            'user_id' => $user?->id,
            'action' => substr($action, 0, 64),
            'summary' => substr($summary, 0, 255),
            'meta' => $meta ?: null,
            'created_at' => now(),
        ]);
    }
}
