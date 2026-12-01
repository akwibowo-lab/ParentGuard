<?php

namespace App\Services;

use App\Models\AccountAuditLog;
use App\Models\Device;
use App\Models\User;
use Illuminate\Support\Collection;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Facades\Hash;
use Illuminate\Validation\ValidationException;

class CoParentService
{
    /**
     * Tambah atau bagikan akses perangkat milik pemilik utama ke akun co-parent.
     *
     * @param  array<int, int|string>  $deviceIds
     * @return array{co_parent: User, created: bool, device_count: int}
     */
    public function addOrShareCoParent(
        User $owner,
        string $name,
        string $email,
        ?string $password,
        array $deviceIds,
        ?string $ip = null,
        ?string $userAgent = null,
    ): array {
        $normalizedEmail = strtolower(trim($email));

        if ($normalizedEmail === strtolower((string) $owner->email)) {
            throw ValidationException::withMessages([
                'coParentEmail' => 'Email co-parent tidak boleh sama dengan email Anda sendiri.',
            ]);
        }

        $ownedDeviceIds = $owner->devices()
            ->whereIn('id', array_map('intval', $deviceIds))
            ->pluck('id')
            ->all();

        if (empty($ownedDeviceIds)) {
            throw ValidationException::withMessages([
                'coParentDeviceIds' => 'Pilih minimal satu perangkat anak milik Anda untuk dibagikan.',
            ]);
        }

        $existing = User::whereRaw('LOWER(email) = ?', [$normalizedEmail])->first();
        $created = false;

        if (! $existing) {
            $trimmedName = trim($name);
            if ($trimmedName === '') {
                throw ValidationException::withMessages([
                    'coParentName' => 'Nama wajib diisi untuk membuat akun admin kedua baru.',
                ]);
            }

            if ($password === null || mb_strlen($password) < 10) {
                throw ValidationException::withMessages([
                    'coParentPassword' => 'Password awal minimal 10 karakter untuk akun baru.',
                ]);
            }

            $coParent = new User([
                'name' => $trimmedName,
                'email' => $normalizedEmail,
                'timezone' => $owner->timezone ?: 'Asia/Jakarta',
                'locale' => $owner->locale ?: 'id',
                'password' => Hash::make($password),
            ]);
            // Pemilik terverifikasi langsung mengaktifkan akses akun keluarga agar bisa segera login.
            $coParent->email_verified_at = now();
            $coParent->save();
            $created = true;
        } else {
            $coParent = $existing;
        }

        $now = now();
        $rows = [];
        foreach ($ownedDeviceIds as $deviceId) {
            $rows[] = [
                'device_id' => $deviceId,
                'user_id' => $coParent->id,
                'role' => 'co_parent',
                'invited_by' => $owner->id,
                'created_at' => $now,
                'updated_at' => $now,
            ];
        }

        DB::table('device_user')->upsert(
            $rows,
            ['device_id', 'user_id'],
            ['role', 'invited_by', 'updated_at'],
        );

        AccountAuditLog::create([
            'user_id' => $owner->id,
            'action' => 'co_parent_added',
            'ip_address' => $ip,
            'user_agent' => $userAgent,
            'metadata' => [
                'co_parent_id' => $coParent->id,
                'co_parent_email' => $coParent->email,
                'created_new_account' => $created,
                'device_ids' => $ownedDeviceIds,
            ],
            'created_at' => now(),
        ]);

        return [
            'co_parent' => $coParent,
            'created' => $created,
            'device_count' => count($ownedDeviceIds),
        ];
    }

    /**
     * Perbarui daftar perangkat milik pemilik utama yang dibagikan ke co-parent tertentu.
     *
     * @param  array<int, int|string>  $deviceIds
     */
    public function syncDevicesForCoParent(
        User $owner,
        User $coParent,
        array $deviceIds,
        ?string $ip = null,
        ?string $userAgent = null,
    ): int {
        $allOwnedIds = $owner->devices()->pluck('id')->all();
        $targetIds = array_values(array_intersect(
            $allOwnedIds,
            array_map('intval', $deviceIds),
        ));

        DB::table('device_user')
            ->where('user_id', $coParent->id)
            ->whereIn('device_id', $allOwnedIds)
            ->delete();

        if (! empty($targetIds)) {
            $now = now();
            $rows = [];
            foreach ($targetIds as $deviceId) {
                $rows[] = [
                    'device_id' => $deviceId,
                    'user_id' => $coParent->id,
                    'role' => 'co_parent',
                    'invited_by' => $owner->id,
                    'created_at' => $now,
                    'updated_at' => $now,
                ];
            }
            DB::table('device_user')->insert($rows);
        }

        AccountAuditLog::create([
            'user_id' => $owner->id,
            'action' => empty($targetIds) ? 'co_parent_revoked' : 'co_parent_devices_updated',
            'ip_address' => $ip,
            'user_agent' => $userAgent,
            'metadata' => [
                'co_parent_id' => $coParent->id,
                'device_ids' => $targetIds,
            ],
            'created_at' => now(),
        ]);

        return count($targetIds);
    }

    /**
     * Cabut seluruh akses co-parent atas perangkat milik pemilik utama.
     */
    public function revokeCoParent(
        User $owner,
        User $coParent,
        ?string $ip = null,
        ?string $userAgent = null,
    ): int {
        $ownedDeviceIds = $owner->devices()->pluck('id')->all();
        if (empty($ownedDeviceIds)) {
            return 0;
        }

        $deleted = DB::table('device_user')
            ->where('user_id', $coParent->id)
            ->whereIn('device_id', $ownedDeviceIds)
            ->delete();

        if ($deleted > 0) {
            AccountAuditLog::create([
                'user_id' => $owner->id,
                'action' => 'co_parent_revoked',
                'ip_address' => $ip,
                'user_agent' => $userAgent,
                'metadata' => [
                    'co_parent_id' => $coParent->id,
                    'co_parent_email' => $coParent->email,
                    'revoked_devices' => $deleted,
                ],
                'created_at' => now(),
            ]);
        }

        return $deleted;
    }

    /**
     * Co-parent melepas aksesnya sendiri terhadap satu perangkat yang dibagikan.
     */
    public function leaveDevice(
        User $coParent,
        Device $device,
        ?string $ip = null,
        ?string $userAgent = null,
    ): bool {
        $deleted = DB::table('device_user')
            ->where('user_id', $coParent->id)
            ->where('device_id', $device->id)
            ->delete();

        if ($deleted > 0) {
            AccountAuditLog::create([
                'user_id' => $coParent->id,
                'action' => 'co_parent_left_device',
                'ip_address' => $ip,
                'user_agent' => $userAgent,
                'metadata' => [
                    'device_id' => $device->id,
                    'device_name' => $device->name,
                ],
                'created_at' => now(),
            ]);
        }

        return $deleted > 0;
    }

    /**
     * Daftar co-parent yang memiliki akses ke perangkat milik pemilik utama.
     *
     * @return Collection<int, array{user: User, devices: Collection<int, Device>}>
     */
    public function listCoParentsForOwner(User $owner): Collection
    {
        $ownedDevices = $owner->devices()
            ->with('coParents')
            ->orderBy('name')
            ->get();

        $grouped = [];
        foreach ($ownedDevices as $device) {
            foreach ($device->coParents as $coParent) {
                if ((int) $coParent->id === (int) $owner->id) {
                    continue;
                }
                if (! isset($grouped[$coParent->id])) {
                    $grouped[$coParent->id] = [
                        'user' => $coParent,
                        'devices' => collect(),
                    ];
                }
                $grouped[$coParent->id]['devices']->push($device);
            }
        }

        return collect(array_values($grouped));
    }

    /**
     * Daftar perangkat milik orang lain yang dibagikan ke user sebagai co-parent.
     *
     * @return Collection<int, Device>
     */
    public function listSharedDevicesForCoParent(User $user): Collection
    {
        return $user->sharedDevices()
            ->where('devices.user_id', '!=', $user->id)
            ->with('user:id,name,email')
            ->orderBy('devices.name')
            ->get();
    }
}
