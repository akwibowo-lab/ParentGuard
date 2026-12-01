<?php

namespace App\Services;

use App\Models\AccountAuditLog;
use App\Models\User;
use Illuminate\Http\UploadedFile;
use Illuminate\Support\Carbon;
use Illuminate\Support\Collection;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Facades\Hash;
use Illuminate\Support\Facades\Storage;
use Illuminate\Support\Str;
use Illuminate\Validation\ValidationException;

class ProfileService
{
    public const MAX_AVATAR_BYTES = 2 * 1024 * 1024; // 2 MB
    public const MAX_AVATAR_DIMENSION = 512;

    /** @var array<string, string> */
    private const ALLOWED_MIMES = [
        'image/jpeg' => 'jpg',
        'image/png' => 'png',
        'image/webp' => 'webp',
    ];

    public function updateProfile(
        User $user,
        string $name,
        string $email,
        string $timezone,
        string $locale,
        ?string $ip = null,
        ?string $userAgent = null,
    ): bool {
        $emailNormalized = strtolower(trim($email));
        $emailChanged = $emailNormalized !== strtolower($user->email);

        $user->name = trim($name);
        $user->timezone = $timezone ?: 'Asia/Jakarta';
        $user->locale = in_array($locale, ['id', 'en'], true) ? $locale : 'id';

        if ($emailChanged) {
            $oldEmail = $user->email;
            $user->email = $emailNormalized;
            $user->email_verified_at = null;
            $user->save();

            $this->recordAudit($user, 'email_changed', $ip, $userAgent, [
                'old_email' => $oldEmail,
                'new_email' => $emailNormalized,
            ]);

            try {
                $user->sendEmailVerificationNotification();
            } catch (\Throwable) {
                // Jangan gagalkan update jika mail transport belum dikonfigurasi di lokal
            }

            return true;
        }

        $user->save();
        $this->recordAudit($user, 'profile_updated', $ip, $userAgent);

        return false;
    }

    public function uploadAvatar(
        User $user,
        UploadedFile $file,
        ?string $ip = null,
        ?string $userAgent = null,
    ): string {
        $size = $file->getSize();
        if ($size === false || $size <= 0 || $size > self::MAX_AVATAR_BYTES) {
            throw ValidationException::withMessages([
                'avatar' => 'Ukuran foto maksimal 2 MB.',
            ]);
        }

        $realPath = $file->getRealPath();
        if (! $realPath || ! is_file($realPath)) {
            throw ValidationException::withMessages([
                'avatar' => 'Berkas foto tidak dapat dibaca.',
            ]);
        }

        $finfo = finfo_open(FILEINFO_MIME_TYPE);
        $detectedMime = $finfo ? (string) finfo_file($finfo, $realPath) : '';
        if ($finfo) {
            finfo_close($finfo);
        }

        if (! isset(self::ALLOWED_MIMES[$detectedMime])) {
            throw ValidationException::withMessages([
                'avatar' => 'Format foto harus JPG, PNG, atau WebP yang valid.',
            ]);
        }

        $reencoded = $this->reencodeImage($realPath, $detectedMime);
        if ($reencoded === null) {
            throw ValidationException::withMessages([
                'avatar' => 'Isi berkas foto rusak atau tidak valid.',
            ]);
        }

        $ext = self::ALLOWED_MIMES[$detectedMime];
        $newPath = 'avatars/' . Str::uuid()->toString() . '.' . $ext;

        Storage::disk('public')->put($newPath, $reencoded);

        $oldPath = $user->avatar_path;
        $user->forceFill(['avatar_path' => $newPath])->save();

        if ($oldPath && $oldPath !== $newPath) {
            Storage::disk('public')->delete($oldPath);
        }

        $this->recordAudit($user, 'avatar_updated', $ip, $userAgent);

        return $newPath;
    }

    public function deleteAvatar(User $user, ?string $ip = null, ?string $userAgent = null): void
    {
        if ($user->avatar_path) {
            Storage::disk('public')->delete($user->avatar_path);
            $user->forceFill(['avatar_path' => null])->save();
            $this->recordAudit($user, 'avatar_deleted', $ip, $userAgent);
        }
    }

    public function changePassword(
        User $user,
        string $currentPassword,
        string $newPassword,
        ?string $currentSessionId = null,
        ?string $ip = null,
        ?string $userAgent = null,
    ): void {
        if (! Hash::check($currentPassword, $user->password)) {
            throw ValidationException::withMessages([
                'currentPassword' => 'Password saat ini tidak sesuai.',
            ]);
        }

        if (mb_strlen($newPassword) < 10) {
            throw ValidationException::withMessages([
                'newPassword' => 'Password baru minimal 10 karakter.',
            ]);
        }

        $user->forceFill([
            'password' => $newPassword,
            'remember_token' => Str::random(60),
        ])->save();

        $this->revokeOtherSessionsAndTokens($user, $currentSessionId);
        $this->recordAudit($user, 'password_changed', $ip, $userAgent);
    }

    public function logoutOtherSessions(
        User $user,
        string $currentPassword,
        ?string $currentSessionId = null,
        ?string $ip = null,
        ?string $userAgent = null,
    ): int {
        if (! Hash::check($currentPassword, $user->password)) {
            throw ValidationException::withMessages([
                'logoutPassword' => 'Password saat ini tidak sesuai.',
            ]);
        }

        $revokedCount = $this->revokeOtherSessionsAndTokens($user, $currentSessionId);
        $this->recordAudit($user, 'sessions_revoked', $ip, $userAgent, [
            'revoked_sessions' => $revokedCount,
        ]);

        return $revokedCount;
    }

    /**
     * @return Collection<int, array{id: string, ip_address: string, device_label: string, last_active: string, is_current: bool}>
     */
    public function activeSessions(User $user, ?string $currentSessionId = null): Collection
    {
        $tz = $user->timezone ?: 'Asia/Jakarta';

        return DB::table('sessions')
            ->where('user_id', $user->id)
            ->orderByDesc('last_activity')
            ->get()
            ->map(function (object $row) use ($currentSessionId, $tz): array {
                return [
                    'id' => (string) $row->id,
                    'ip_address' => (string) ($row->ip_address ?: 'Tidak diketahui'),
                    'device_label' => $this->summarizeUserAgent((string) ($row->user_agent ?? '')),
                    'last_active' => Carbon::createFromTimestamp((int) $row->last_activity)
                        ->timezone($tz)
                        ->format('d M Y, H:i'),
                    'is_current' => $currentSessionId !== null && $row->id === $currentSessionId,
                ];
            });
    }

    private function revokeOtherSessionsAndTokens(User $user, ?string $currentSessionId): int
    {
        $query = DB::table('sessions')->where('user_id', $user->id);
        if ($currentSessionId !== null && $currentSessionId !== '') {
            $query->where('id', '!=', $currentSessionId);
        }
        $deletedSessions = $query->delete();

        $user->tokens()->delete();

        return $deletedSessions;
    }

    private function reencodeImage(string $path, string $mime): ?string
    {
        $source = match ($mime) {
            'image/jpeg' => @imagecreatefromjpeg($path),
            'image/png' => @imagecreatefrompng($path),
            'image/webp' => function_exists('imagecreatefromwebp') ? @imagecreatefromwebp($path) : false,
            default => false,
        };

        if (! $source) {
            return null;
        }

        $width = imagesx($source);
        $height = imagesy($source);
        if ($width <= 0 || $height <= 0) {
            imagedestroy($source);
            return null;
        }

        $target = $source;
        if ($width > self::MAX_AVATAR_DIMENSION || $height > self::MAX_AVATAR_DIMENSION) {
            $ratio = min(self::MAX_AVATAR_DIMENSION / $width, self::MAX_AVATAR_DIMENSION / $height);
            $newW = max(1, (int) round($width * $ratio));
            $newH = max(1, (int) round($height * $ratio));
            $resized = imagecreatetruecolor($newW, $newH);
            if ($mime !== 'image/jpeg') {
                imagealphablending($resized, false);
                imagesavealpha($resized, true);
            }
            imagecopyresampled($resized, $source, 0, 0, 0, 0, $newW, $newH, $width, $height);
            imagedestroy($source);
            $target = $resized;
        }

        ob_start();
        $ok = match ($mime) {
            'image/jpeg' => imagejpeg($target, null, 85),
            'image/png' => imagepng($target, null, 6),
            'image/webp' => function_exists('imagewebp') ? imagewebp($target, null, 85) : false,
            default => false,
        };
        $binary = ob_get_clean();
        imagedestroy($target);

        return ($ok && is_string($binary) && $binary !== '') ? $binary : null;
    }

    private function summarizeUserAgent(string $ua): string
    {
        if (trim($ua) === '') {
            return 'Perangkat tidak dikenal';
        }

        $os = match (true) {
            str_contains($ua, 'Android') => 'Android',
            str_contains($ua, 'iPhone') || str_contains($ua, 'iPad') => 'iOS',
            str_contains($ua, 'Windows') => 'Windows',
            str_contains($ua, 'Macintosh') => 'macOS',
            str_contains($ua, 'Linux') => 'Linux',
            default => 'Perangkat lain',
        };

        $browser = match (true) {
            str_contains($ua, 'Edg/') => 'Edge',
            str_contains($ua, 'Chrome/') => 'Chrome',
            str_contains($ua, 'Firefox/') => 'Firefox',
            str_contains($ua, 'Safari/') => 'Safari',
            default => 'Browser',
        };

        return "{$browser} di {$os}";
    }

    private function recordAudit(
        User $user,
        string $action,
        ?string $ip,
        ?string $userAgent,
        ?array $metadata = null,
    ): void {
        AccountAuditLog::create([
            'user_id' => $user->id,
            'action' => $action,
            'ip_address' => $ip ? Str::limit($ip, 45, '') : null,
            'user_agent' => $userAgent ? Str::limit($userAgent, 255, '') : null,
            'metadata' => $metadata,
            'created_at' => now(),
        ]);
    }
}
