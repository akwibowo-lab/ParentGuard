<?php

namespace App\Services;

use App\Models\Device;
use App\Models\DevicePairingCode;
use chillerlan\QRCode\Output\QROutputInterface;
use chillerlan\QRCode\QRCode;
use chillerlan\QRCode\QROptions;

class PairingCodeService
{
    private const ALPHABET = 'ABCDEFGHJKMNPQRSTUVWXYZ23456789';
    public const CODE_LENGTH = 12;
    public const TTL_MINUTES = 10;

    public static function normalizeCode(string $raw): string
    {
        return strtoupper((string) preg_replace('/[^A-Za-z0-9]/', '', $raw));
    }

    public static function formatCode(string $normalized): string
    {
        return implode('-', str_split($normalized, 4));
    }

    public static function hashCode(string $raw): string
    {
        return hash('sha256', self::normalizeCode($raw));
    }

    /**
     * Buat kode pairing sekali pakai (berlaku 10 menit), batalkan kode lama yang belum dipakai.
     *
     * @return array{record: DevicePairingCode, plain_code: string, formatted_code: string, payload: string, qr_svg: string}
     */
    public function generate(Device $device, ?string $serverUrl = null): array
    {
        $device->pairingCodes()
            ->whereNull('used_at')
            ->whereNull('revoked_at')
            ->update(['revoked_at' => now()]);

        $plainCode = $this->randomCode(self::CODE_LENGTH);

        $record = $device->pairingCodes()->create([
            'code_hash' => self::hashCode($plainCode),
            'expires_at' => now()->addMinutes(self::TTL_MINUTES),
        ]);

        $hostUrl = $this->resolveHttpsServerUrl($serverUrl);
        $payload = json_encode([
            'v' => 1,
            's' => $hostUrl,
            'c' => $plainCode,
        ], JSON_UNESCAPED_SLASHES | JSON_THROW_ON_ERROR);

        return [
            'record' => $record,
            'plain_code' => $plainCode,
            'formatted_code' => self::formatCode($plainCode),
            'payload' => $payload,
            'qr_svg' => $this->renderSvg($payload),
        ];
    }

    public function renderSvg(string $payload): string
    {
        $options = new QROptions([
            'outputType' => QROutputInterface::MARKUP_SVG,
            'outputBase64' => false,
            'eccLevel' => QRCode::ECC_M,
            'scale' => 6,
            'addQuietzone' => true,
            'quietzoneSize' => 2,
            'svgAddXmlHeader' => false,
        ]);

        return (new QRCode($options))->render($payload);
    }

    private function randomCode(int $length): string
    {
        $max = strlen(self::ALPHABET) - 1;
        $code = '';
        for ($i = 0; $i < $length; $i++) {
            $code .= self::ALPHABET[random_int(0, $max)];
        }
        return $code;
    }

    private function resolveHttpsServerUrl(?string $serverUrl): string
    {
        $raw = trim((string) ($serverUrl ?: config('app.url')));
        $parsed = parse_url($raw);
        $host = $parsed['host'] ?? 'localhost';
        $port = isset($parsed['port']) ? ':' . $parsed['port'] : '';

        return 'https://' . $host . $port;
    }
}
