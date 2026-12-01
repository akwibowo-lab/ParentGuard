<?php

namespace App\Models;

use Database\Factories\UserFactory;
use Filament\Models\Contracts\FilamentUser;
use Filament\Models\Contracts\HasAvatar;
use Filament\Panel;
use Illuminate\Contracts\Auth\MustVerifyEmail;
use Illuminate\Database\Eloquent\Attributes\Fillable;
use Illuminate\Database\Eloquent\Attributes\Hidden;
use Illuminate\Database\Eloquent\Builder;
use Illuminate\Database\Eloquent\Factories\HasFactory;
use Illuminate\Database\Eloquent\Relations\BelongsToMany;
use Illuminate\Foundation\Auth\User as Authenticatable;
use Illuminate\Notifications\Notifiable;
use Illuminate\Support\Facades\Storage;
use Laravel\Sanctum\HasApiTokens;

#[Fillable(['name', 'email', 'avatar_path', 'timezone', 'locale', 'password'])]
#[Hidden(['password', 'remember_token', 'web_pin_hash', 'totp_secret', 'recovery_codes_hash'])]
class User extends Authenticatable implements FilamentUser, HasAvatar, MustVerifyEmail
{
    /** @use HasFactory<UserFactory> */
    use HasApiTokens, HasFactory, Notifiable;

    public function canAccessPanel(Panel $panel): bool
    {
        return true;
    }

    public function getFilamentAvatarUrl(): ?string
    {
        if (! $this->avatar_path) {
            return null;
        }

        return Storage::disk('public')->url($this->avatar_path);
    }

    /**
     * Get the attributes that should be cast.
     *
     * @return array<string, string>
     */
    protected function casts(): array
    {
        return [
            'email_verified_at' => 'datetime',
            'password' => 'hashed',
            'totp_secret' => 'encrypted',
            'totp_enabled' => 'boolean',
            'recovery_codes_hash' => 'array',
        ];
    }

    public function devices()
    {
        return $this->hasMany(Device::class);
    }

    public function sharedDevices(): BelongsToMany
    {
        return $this->belongsToMany(Device::class, 'device_user')
            ->withPivot(['role', 'invited_by'])
            ->withTimestamps();
    }

    /**
     * Query builder seluruh perangkat yang boleh diakses user (pemilik utama + co-parent).
     */
    public function accessibleDevices(): Builder
    {
        return Device::query()->accessibleBy($this);
    }

    public function canAccessDevice(Device $device): bool
    {
        return $device->isAccessibleBy($this);
    }

    public function auditLogs()
    {
        return $this->hasMany(AccountAuditLog::class);
    }

    public function pushTokens()
    {
        return $this->hasMany(ParentPushToken::class);
    }
}
