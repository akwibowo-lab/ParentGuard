<?php

namespace App\Services;

use Illuminate\Support\Facades\Hash;

/**
 * Layanan TOTP (RFC 6238, kompatibel Google Authenticator) & kode pemulihan sekali pakai.
 */
class TotpService
{
    private const BASE32_ALPHABET = 'ABCDEFGHIJKLMNOPQRSTUVWXYZ234567';
    private const RECOVERY_ALPHABET = 'ABCDEFGHJKMNPQRSTUVWXYZ23456789';

    public function generateSecret(int $length = 16): string
    {
        $secret = '';
        $max = strlen(self::BASE32_ALPHABET) - 1;
        for ($i = 0; $i < $length; $i++) {
            $secret .= self::BASE32_ALPHABET[random_int(0, $max)];
        }

        return $secret;
    }

    public function buildOtpAuthUri(string $issuer, string $email, string $secret): string
    {
        $label = rawurlencode($issuer) . ':' . rawurlencode($email);

        return sprintf(
            'otpauth://totp/%s?secret=%s&issuer=%s&algorithm=SHA1&digits=6&period=30',
            $label,
            $secret,
            rawurlencode($issuer),
        );
    }

    public function renderQrSvg(string $otpAuthUri): string
    {
        return app(PairingCodeService::class)->renderSvg($otpAuthUri);
    }

    public function verifyCode(string $secret, string $code, ?int $timestamp = null, int $window = 1): bool
    {
        $normalized = preg_replace('/\D/', '', $code) ?? '';
        if (strlen($normalized) !== 6) {
            return false;
        }

        $now = $timestamp ?? time();
        $counter = (int) floor($now / 30);

        for ($offset = -$window; $offset <= $window; $offset++) {
            $expected = $this->hotp($secret, $counter + $offset);
            if (hash_equals($expected, $normalized)) {
                return true;
            }
        }

        return false;
    }

    public function hotp(string $base32Secret, int $counter): string
    {
        $key = $this->base32Decode($base32Secret);
        $binCounter = pack('N*', 0) . pack('N*', $counter);
        $hash = hash_hmac('sha1', $binCounter, $key, true);
        $offset = ord($hash[19]) & 0x0F;

        $binary = ((ord($hash[$offset]) & 0x7F) << 24)
            | ((ord($hash[$offset + 1]) & 0xFF) << 16)
            | ((ord($hash[$offset + 2]) & 0xFF) << 8)
            | (ord($hash[$offset + 3]) & 0xFF);

        return str_pad((string) ($binary % 1000000), 6, '0', STR_PAD_LEFT);
    }

    /**
     * Buat 8 kode pemulihan sekali pakai: kembalikan [plain => [...], hashed => [...]].
     *
     * @return array{plain: array<int, string>, hashed: array<int, string>}
     */
    public function generateRecoveryCodes(int $count = 8): array
    {
        $plain = [];
        $hashed = [];
        $max = strlen(self::RECOVERY_ALPHABET) - 1;

        for ($i = 0; $i < $count; $i++) {
            $raw = '';
            for ($j = 0; $j < 8; $j++) {
                $raw .= self::RECOVERY_ALPHABET[random_int(0, $max)];
            }
            $formatted = substr($raw, 0, 4) . '-' . substr($raw, 4, 4);
            $plain[] = $formatted;
            $hashed[] = Hash::make($raw);
        }

        return ['plain' => $plain, 'hashed' => $hashed];
    }

    /**
     * Periksa kode pemulihan dan hapus jika cocok. Kembalikan array hash baru atau null jika tidak cocok.
     *
     * @param  array<int, string>  $storedHashes
     * @return array<int, string>|null
     */
    public function consumeRecoveryCode(array $storedHashes, string $input): ?array
    {
        $normalized = strtoupper((string) preg_replace('/[^A-Za-z0-9]/', '', $input));
        if ($normalized === '') {
            return null;
        }

        foreach ($storedHashes as $idx => $hash) {
            if (is_string($hash) && Hash::check($normalized, $hash)) {
                unset($storedHashes[$idx]);

                return array_values($storedHashes);
            }
        }

        return null;
    }

    private function base32Decode(string $input): string
    {
        $cleaned = strtoupper(preg_replace('/[^A-Z2-7]/', '', $input) ?? '');
        $buffer = 0;
        $bitsLeft = 0;
        $output = '';

        $len = strlen($cleaned);
        for ($i = 0; $i < $len; $i++) {
            $val = strpos(self::BASE32_ALPHABET, $cleaned[$i]);
            if ($val === false) {
                continue;
            }
            $buffer = ($buffer << 5) | $val;
            $bitsLeft += 5;
            if ($bitsLeft >= 8) {
                $bitsLeft -= 8;
                $output .= chr(($buffer >> $bitsLeft) & 0xFF);
            }
        }

        return $output;
    }
}
