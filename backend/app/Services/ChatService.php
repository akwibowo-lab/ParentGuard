<?php

namespace App\Services;

use App\Models\Device;
use App\Models\Message;
use App\Models\TimeExtensionRequest;
use Illuminate\Http\Exceptions\HttpResponseException;
use Illuminate\Support\Facades\RateLimiter;
use Illuminate\Support\Str;

class ChatService
{
    public const SENDER_PARENT = 'parent';
    public const SENDER_CHILD = 'child';

    public const TYPE_TEXT = 'text';
    public const TYPE_TIME_REQUEST = 'time_request';
    public const TYPE_TIME_REPLY = 'time_reply';

    public function __construct(
        private readonly FcmService $fcm,
        private readonly ParentPushService $parentPush,
    ) {}

    /**
     * Bersihkan teks pesan: buang kontrol karakter (kecuali newline), trim, validasi 1..500 char.
     */
    public function sanitizeBody(string $raw): string
    {
        $clean = preg_replace('/[\x00-\x08\x0B\x0C\x0E-\x1F\x7F]/u', '', $raw) ?? '';
        $clean = trim($clean);

        if ($clean === '') {
            throw new HttpResponseException(response()->json([
                'message' => 'Pesan tidak boleh kosong.',
            ], 422));
        }

        if (mb_strlen($clean) > 500) {
            throw new HttpResponseException(response()->json([
                'message' => 'Pesan maksimal 500 karakter.',
            ], 422));
        }

        return $clean;
    }

    /**
     * Rate limiter murah berbasis cache (tanpa query DB per cek).
     */
    public function enforceRateLimit(Device $device, string $sender): void
    {
        if ($sender === self::SENDER_CHILD) {
            $checks = [
                [
                    'key' => "chat:child:burst:{$device->id}",
                    'max' => 1,
                    'decay' => 10,
                    'msg' => fn (int $s): string => "Terlalu cepat. Tunggu {$s} detik sebelum kirim lagi.",
                ],
                [
                    'key' => "chat:child:hour:{$device->id}",
                    'max' => 30,
                    'decay' => 3600,
                    'msg' => fn (int $s): string => "Batas 30 pesan per jam tercapai. Tunggu {$s} detik lagi.",
                ],
                [
                    'key' => "chat:child:day:{$device->id}",
                    'max' => 200,
                    'decay' => 86400,
                    'msg' => fn (int $s): string => 'Batas 200 pesan per hari tercapai. Coba lagi besok.',
                ],
            ];

            foreach ($checks as $check) {
                if (RateLimiter::tooManyAttempts($check['key'], $check['max'])) {
                    $retryAfter = max(1, RateLimiter::availableIn($check['key']));
                    throw new HttpResponseException(
                        response()->json([
                            'message' => ($check['msg'])($retryAfter),
                            'retry_after' => $retryAfter,
                        ], 429, ['Retry-After' => (string) $retryAfter])
                    );
                }
            }

            foreach ($checks as $check) {
                RateLimiter::hit($check['key'], $check['decay']);
            }

            return;
        }

        // Orang tua: longgar (60 pesan per menit per perangkat per akun)
        $actorId = auth()->id() ?? $device->user_id;
        $parentKey = "chat:parent:burst:{$actorId}:{$device->id}";
        if (RateLimiter::tooManyAttempts($parentKey, 60)) {
            $retryAfter = max(1, RateLimiter::availableIn($parentKey));
            throw new HttpResponseException(
                response()->json([
                    'message' => "Terlalu banyak pesan. Tunggu {$retryAfter} detik.",
                    'retry_after' => $retryAfter,
                ], 429, ['Retry-After' => (string) $retryAfter])
            );
        }
        RateLimiter::hit($parentKey, 60);
    }

    /**
     * Kirim pesan teks atau time_request dengan idempoten client_uuid.
     *
     * @return array{message: Message, created: bool}
     */
    public function sendMessage(
        Device $device,
        string $sender,
        string $type,
        string $rawBody,
        string $clientUuid,
        ?string $packageName = null,
    ): array {
        $existing = Message::where('client_uuid', $clientUuid)->first();
        if ($existing) {
            if ((int) $existing->device_id !== (int) $device->id) {
                throw new HttpResponseException(response()->json([
                    'message' => 'client_uuid tidak valid untuk perangkat ini.',
                ], 403));
            }

            return ['message' => $existing, 'created' => false];
        }

        $meta = null;
        if ($type === self::TYPE_TIME_REQUEST) {
            if ($sender !== self::SENDER_CHILD) {
                throw new HttpResponseException(response()->json([
                    'message' => 'Hanya anak yang dapat mengirim permintaan tambah waktu.',
                ], 422));
            }

            $pkg = trim((string) $packageName);
            $limit = $device->timeLimits()
                ->where('package_name', $pkg)
                ->where('is_active', true)
                ->first();

            if (! $limit) {
                throw new HttpResponseException(response()->json([
                    'message' => 'Aplikasi ini tidak memiliki batas waktu aktif.',
                ], 422));
            }

            $appName = $this->resolveAppName($device, $pkg);
            $body = trim($rawBody) !== '' ? $this->sanitizeBody($rawBody) : "Minta tambah waktu untuk {$appName}";

            $this->enforceRateLimit($device, $sender);

            $extReq = TimeExtensionRequest::create([
                'device_id' => $device->id,
                'package_name' => $pkg,
                'app_name' => $appName,
                'requested_minutes' => 15,
                'status' => 'pending',
            ]);

            $meta = [
                'package' => $pkg,
                'app_name' => $appName,
                'minutes' => null,
                'status' => 'pending',
                'request_id' => $extReq->id,
                'daily_limit_minutes' => $limit->daily_limit_minutes,
                'remaining_minutes' => $limit->remainingMinutesToday(),
            ];
        } else {
            $body = $this->sanitizeBody($rawBody);
            $this->enforceRateLimit($device, $sender);
        }

        $message = Message::create([
            'device_id' => $device->id,
            'sender' => $sender,
            'type' => $type,
            'body' => $body,
            'meta' => $meta,
            'client_uuid' => $clientUuid,
            'created_at' => now(),
        ]);

        $this->dispatchPush($device, $message);

        return ['message' => $message, 'created' => true];
    }

    /**
     * Orang tua merespons kartu time_request (approve_15 | approve_30 | reject).
     * Memakai logika tambah waktu S3 (DeviceTimeLimit + FcmService::syncRules).
     *
     * @return array{request_message: Message, reply_message: Message}
     */
    public function respondToTimeRequest(Device $device, Message $requestMsg, string $action): array
    {
        if ((int) $requestMsg->device_id !== (int) $device->id || $requestMsg->type !== self::TYPE_TIME_REQUEST) {
            throw new HttpResponseException(response()->json([
                'message' => 'Pesan bukan permintaan tambah waktu untuk perangkat ini.',
            ], 422));
        }

        $meta = $requestMsg->meta ?? [];
        if (($meta['status'] ?? 'pending') !== 'pending') {
            throw new HttpResponseException(response()->json([
                'message' => 'Permintaan tambah waktu sudah diproses sebelumnya.',
                'message_record' => $requestMsg,
            ], 409));
        }

        $minutes = match ($action) {
            'approve_15' => 15,
            'approve_30' => 30,
            default => 0,
        };
        $approved = $minutes > 0;
        $pkg = (string) ($meta['package'] ?? '');
        $appName = (string) ($meta['app_name'] ?? $pkg);

        if ($approved && $pkg !== '') {
            $limit = $device->timeLimits()->where('package_name', $pkg)->first();
            if ($limit) {
                $limit->update([
                    'daily_limit_minutes' => min(1440, $limit->daily_limit_minutes + $minutes),
                    'is_active' => true,
                    'paused_by_block' => false,
                ]);
            }
            $this->fcm->syncRules($device);
        }

        if (! empty($meta['request_id'])) {
            TimeExtensionRequest::where('id', $meta['request_id'])
                ->where('device_id', $device->id)
                ->where('status', 'pending')
                ->update([
                    'status' => $approved ? 'approved' : 'rejected',
                    'requested_minutes' => $approved ? $minutes : 15,
                    'responded_at' => now(),
                ]);
        }

        $meta['status'] = $approved ? 'approved' : 'rejected';
        $meta['minutes'] = $approved ? $minutes : 0;
        $requestMsg->update(['meta' => $meta]);

        $replyBody = $approved
            ? "Disetujui +{$minutes} menit untuk {$appName}."
            : "Permintaan tambah waktu untuk {$appName} ditolak.";

        $reply = Message::create([
            'device_id' => $device->id,
            'sender' => self::SENDER_PARENT,
            'type' => self::TYPE_TIME_REPLY,
            'body' => $replyBody,
            'meta' => [
                'package' => $pkg,
                'app_name' => $appName,
                'minutes' => $approved ? $minutes : 0,
                'status' => $approved ? 'approved' : 'rejected',
                'reply_to_id' => $requestMsg->id,
            ],
            'client_uuid' => 'reply_' . $requestMsg->id . '_' . Str::uuid()->toString(),
            'created_at' => now(),
        ]);

        $this->dispatchPush($device, $reply);

        return [
            'request_message' => $requestMsg->fresh(),
            'reply_message' => $reply,
        ];
    }

    private function dispatchPush(Device $device, Message $message): void
    {
        if ($message->sender === self::SENDER_CHILD) {
            if ($device->allParents()->isNotEmpty()) {
                $this->parentPush->sendChatMessage($device, $message);
            }
        } else {
            $this->fcm->sendChatPush($device, $message);
        }
    }

    private function resolveAppName(Device $device, string $packageName): string
    {
        foreach ($device->installed_apps ?? [] as $app) {
            if (($app['package'] ?? '') === $packageName) {
                $name = trim((string) ($app['name'] ?? ''));
                if ($name !== '') {
                    return $name;
                }
            }
        }

        return $packageName;
    }
}
