<?php

namespace App\Models;

use Illuminate\Database\Eloquent\Factories\HasFactory;
use Illuminate\Database\Eloquent\Model;

class AppRelease extends Model
{
    use HasFactory;

    protected $fillable = [
        'app_type',
        'version_code',
        'version_name',
        'sha256',
        'size',
        'file_path',
        'notes',
        'channel',
        'mandatory',
    ];

    protected $casts = [
        'version_code' => 'integer',
        'size' => 'integer',
        'mandatory' => 'boolean',
    ];
}
