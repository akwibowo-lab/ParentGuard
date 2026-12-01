<?php

namespace App\Models;

use Illuminate\Database\Eloquent\Model;
use Illuminate\Database\Eloquent\Relations\BelongsTo;

class ParentPushToken extends Model
{
    protected $fillable = [
        'user_id',
        'token_hash',
        'fcm_token',
        'device_name',
        'app_version',
        'last_used_at',
    ];

    protected $hidden = [
        'fcm_token',
    ];

    protected $casts = [
        'last_used_at' => 'datetime',
    ];

    public function user(): BelongsTo
    {
        return $this->belongsTo(User::class);
    }
}
