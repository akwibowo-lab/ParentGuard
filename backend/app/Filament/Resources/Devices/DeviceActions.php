<?php

namespace App\Filament\Resources\Devices;

use App\Models\AccountAuditLog;
use App\Models\Device;
use App\Services\FcmService;
use Filament\Actions\Action;
use Filament\Forms\Components\Repeater;
use Filament\Forms\Components\Select;
use Filament\Forms\Components\TagsInput;
use Filament\Forms\Components\TextInput;
use Filament\Forms\Components\Toggle;
use Filament\Notifications\Notification;
use Illuminate\Support\Str;

class DeviceActions
{
    public const VERIFIED_DNS_PRESETS = [
        'family.cloudflare-dns.com' => 'Cloudflare Family (Malware + Konten Dewasa)',
        'security.cloudflare-dns.com' => 'Cloudflare Security (Malware)',
        'family.adguard-dns.com' => 'AdGuard Family (Iklan + Dewasa + SafeSearch)',
        'dns.adguard-dns.com' => 'AdGuard Default (Iklan & Tracker)',
        'family-filter-dns.cleanbrowsing.org' => 'CleanBrowsing Family Filter',
        'dns.quad9.net' => 'Quad9 (Keamanan / Malware)',
    ];

    public static function notifyDelivery(string $title, bool $sent, FcmService $fcm, ?string $extraBody = null): void
    {
        $channel = $fcm->lastDeliveryChannel();

        if (!$sent || $channel === 'none') {
            Notification::make()
                ->title('Perangkat Belum Terhubung')
                ->body('HP anak belum terhubung ke akun Anda.')
                ->warning()
                ->send();
            return;
        }

        if ($channel === 'fcm') {
            $via = 'Perintah dikirim ke HP, menunggu konfirmasi.';
        } else {
            $via = 'Perintah disimpan, akan diterapkan saat HP tersinkron.';
        }

        Notification::make()
            ->title($title)
            ->body($extraBody ? "{$extraBody} {$via}" : $via)
            ->success()
            ->send();
    }

    public static function lockDevice(): Action
    {
        return Action::make('lock_device')
            ->label('Kunci Layar')
            ->color('primary')
            ->requiresConfirmation()
            ->modalHeading('Kunci Layar HP Anak')
            ->modalDescription('Kirim sinyal remote untuk mengunci layar perangkat anak seketika.')
            ->modalSubmitActionLabel('Kunci Sekarang')
            ->modalSubmitAction(fn ($action) => $action->color('danger'))
            ->action(function (Device $record, FcmService $fcm) {
                $sent = $fcm->lockDevice($record);
                self::notifyDelivery('Perintah Kunci Layar Diproses', $sent, $fcm);
            });
    }

    public static function locateNow(): Action
    {
        return Action::make('locate_now')
            ->label('Lacak Sekarang')
            ->color('gray')
            ->outlined()
            ->action(function (Device $record, FcmService $fcm) {
                $sent = $fcm->locateNow($record);
                self::notifyDelivery('Sinyal Lacak Lokasi Diproses', $sent, $fcm);
            });
    }

    public static function uninstallApp(): Action
    {
        return Action::make('uninstall_app')
            ->label('Uninstall Aplikasi')
            ->color('danger')
            ->outlined()
            ->schema([
                Select::make('package')
                    ->label('Aplikasi Terpasang')
                    ->options(fn (Device $record) => collect($record->installed_apps ?? [])
                        ->filter(fn ($a) => ! empty($a['package']) && ($a['package'] !== 'id.parentguard'))
                        ->mapWithKeys(fn ($a) => [
                            $a['package'] => ($a['name'] ?? $a['package']) . ' (' . $a['package'] . ')' . (! empty($a['is_system']) ? ' [Sistem]' : ''),
                        ])
                        ->all())
                    ->searchable()
                    ->required(),
                TextInput::make('confirm_package')
                    ->label('Ketik ulang nama paket persis untuk konfirmasi')
                    ->placeholder('cth: com.zhiliaoapp.musically')
                    ->required(),
            ])
            ->modalHeading('Uninstall Aplikasi Jarak Jauh')
            ->modalDescription('Hanya aplikasi pihak ketiga yang dapat di-uninstall. Aplikasi sistem dan ParentGuard ditolak otomatis.')
            ->action(function (array $data, Device $record, FcmService $fcm) {
                $pkg = trim((string) ($data['package'] ?? ''));
                $confirm = trim((string) ($data['confirm_package'] ?? ''));

                if ($pkg === '' || $pkg !== $confirm) {
                    Notification::make()
                        ->title('Konfirmasi nama paket tidak cocok')
                        ->body('Ketik nama paket persis sama dengan aplikasi yang dipilih.')
                        ->danger()
                        ->send();
                    return;
                }

                $appMeta = collect($record->installed_apps ?? [])->firstWhere('package', $pkg);
                if (! empty($appMeta['is_system'])) {
                    Notification::make()
                        ->title('Aplikasi sistem tidak dapat di-uninstall')
                        ->body('Gunakan opsi Sembunyikan atau Blokir untuk aplikasi sistem.')
                        ->warning()
                        ->send();
                    return;
                }

                $sent = $fcm->uninstallApp($record, $pkg);
                AccountAuditLog::create([
                    'user_id' => auth()->id() ?? $record->user_id,
                    'action' => 'remote_uninstall_requested',
                    'ip_address' => request()?->ip(),
                    'user_agent' => request()?->userAgent(),
                    'metadata' => [
                        'device_id' => $record->id,
                        'package' => $pkg,
                        'dispatched' => $sent,
                    ],
                    'created_at' => now(),
                ]);

                if (! $sent) {
                    Notification::make()
                        ->title('Aplikasi dilindungi dan tidak dapat di-uninstall')
                        ->danger()
                        ->send();
                    return;
                }

                self::notifyDelivery("Perintah Uninstall {$pkg} Dikirim", $sent, $fcm);
            });
    }

    public static function configureFrp(): Action
    {
        return Action::make('configure_frp')
            ->label('Factory Reset Protection (FRP)')
            ->color('gray')
            ->outlined()
            ->fillForm(function (Device $record): array {
                $frp = $record->effectiveDesiredState()['frp'];
                return [
                    'enabled' => (bool) ($frp['enabled'] ?? false),
                    'accounts' => $frp['accounts'] ?? [],
                ];
            })
            ->schema([
                Toggle::make('enabled')
                    ->label('Aktifkan Factory Reset Protection (FRP)')
                    ->onColor('success')
                    ->offColor('danger')
                    ->helperText('Nonaktif secara default. Aktifkan hanya setelah akun Google orang tua dipastikan benar.'),
                TagsInput::make('accounts')
                    ->label('Akun / Google Account ID Orang Tua')
                    ->placeholder('contoh: ortu@gmail.com atau Google Account ID'),
            ])
            ->modalHeading('Factory Reset Protection (FRP)')
            ->modalDescription('Jika diaktifkan, HP yang di-reset via Recovery Mode hanya dapat dibuka kembali dengan akun Google orang tua yang terdaftar (Android 11+). Pastikan bootloader tetap LOCKED.')
            ->action(function (array $data, Device $record, FcmService $fcm) {
                $accounts = array_values(array_unique(array_filter(array_map(
                    fn ($a) => strtolower(trim((string) $a)),
                    $data['accounts'] ?? []
                ))));
                $enabled = (bool) ($data['enabled'] ?? false);

                if ($enabled && empty($accounts)) {
                    Notification::make()
                        ->title('Akun Google wajib diisi untuk mengaktifkan FRP')
                        ->danger()
                        ->send();
                    return;
                }

                $record->bumpDesiredState([
                    'frp' => [
                        'enabled' => $enabled,
                        'accounts' => $accounts,
                    ],
                ]);

                $sent = $fcm->syncRules($record);
                self::notifyDelivery('Kebijakan FRP Disimpan', $sent, $fcm);
            });
    }

    public static function syncRules(): Action
    {
        return Action::make('sync_rules')
            ->label('Sinkronkan Aturan')
            ->icon('heroicon-o-arrow-path')
            ->color('gray')
            ->action(function (Device $record, FcmService $fcm) {
                $sent = $fcm->syncRules($record);
                self::notifyDelivery('Sinkronisasi Aturan Diproses', $sent, $fcm);
            });
    }

    public static function setDns(): Action
    {
        $options = ['off' => 'Nonaktifkan Filter (Opportunistic)']
            + self::VERIFIED_DNS_PRESETS
            + ['custom' => 'Kustom Private DNS Host (DoT)'];

        return Action::make('set_dns')
            ->label('Filter DNS')
            ->icon('heroicon-o-shield-check')
            ->color('info')
            ->fillForm(function (Device $record): array {
                if (($record->dns_mode ?? 'opportunistic') === 'opportunistic') {
                    return ['preset' => 'off', 'dns_host' => null];
                }
                $host = $record->dns_host ?? '';
                if (array_key_exists($host, self::VERIFIED_DNS_PRESETS)) {
                    return ['preset' => $host, 'dns_host' => $host];
                }
                return ['preset' => 'custom', 'dns_host' => $host];
            })
            ->form([
                Select::make('preset')
                    ->label('Layanan Filter DNS Gratis Terverifikasi')
                    ->options($options)
                    ->required()
                    ->reactive(),
                TextInput::make('dns_host')
                    ->label('Host Private DNS Kustom (DoT)')
                    ->placeholder('contoh: family.cloudflare-dns.com')
                    ->visible(fn ($get) => $get('preset') === 'custom')
                    ->required(fn ($get) => $get('preset') === 'custom'),
            ])
            ->action(function (Device $record, array $data, FcmService $fcm) {
                $preset = $data['preset'] ?? 'off';
                if ($preset === 'off') {
                    $mode = 'opportunistic';
                    $host = null;
                } elseif (array_key_exists($preset, self::VERIFIED_DNS_PRESETS)) {
                    $mode = 'specified';
                    $host = $preset;
                } else {
                    $mode = 'specified';
                    $host = trim((string) ($data['dns_host'] ?? ''));
                }

                $sent = $fcm->setDns($record, $mode, $host);
                self::notifyDelivery('Filter DNS Diperbarui', $sent, $fcm);
            });
    }

    public static function lockedApps(): Action
    {
        return Action::make('locked_apps')
            ->label('Blokir Aplikasi')
            ->icon('heroicon-o-no-symbol')
            ->color('warning')
            ->fillForm(fn (Device $record): array => [
                'locked_packages' => $record->locked_packages ?? [],
            ])
            ->form(function (Device $record): array {
                $options = $record->installedAppOptions();
                if (!empty($options)) {
                    return [
                        Select::make('locked_packages')
                            ->label('Pilih Aplikasi yang Diblokir')
                            ->multiple()
                            ->searchable()
                            ->options($options)
                            ->helperText('Daftar aplikasi diambil otomatis dari HP anak.'),
                    ];
                }

                return [
                    TagsInput::make('locked_packages')
                        ->label('Package Name Aplikasi yang Diblokir')
                        ->placeholder('Ketik package lalu tekan Enter (mis. com.zhiliaoapp.musically)')
                        ->helperText('HP anak belum mengirim daftar aplikasi terpasang.'),
                ];
            })
            ->action(function (Device $record, array $data, FcmService $fcm) {
                $old = $record->locked_packages ?? [];
                $new = array_values(array_unique(array_filter($data['locked_packages'] ?? [])));
                $record->update(['locked_packages' => $new]);

                foreach (array_diff($new, $old) as $pkg) {
                    $fcm->lockApp($record, $pkg);
                }
                foreach (array_diff($old, $new) as $pkg) {
                    $fcm->unlockApp($record, $pkg);
                }
                $sent = $fcm->syncRules($record);

                self::notifyDelivery('Daftar Aplikasi Terkunci Disimpan', $sent, $fcm);
            });
    }

    public static function appLimits(): Action
    {
        return Action::make('app_limits')
            ->label('Batas Jam Layar')
            ->icon('heroicon-o-clock')
            ->color('warning')
            ->fillForm(fn (Device $record): array => [
                'time_limits' => $record->timeLimits->map(fn ($l) => [
                    'package_name' => $l->package_name,
                    'daily_limit_minutes' => $l->daily_limit_minutes,
                    'is_active' => (bool) $l->is_active,
                ])->toArray(),
            ])
            ->form(function (Device $record): array {
                $options = $record->installedAppOptions();
                $pkgField = !empty($options)
                    ? Select::make('package_name')
                        ->label('Aplikasi')
                        ->searchable()
                        ->options($options)
                        ->required()
                    : TextInput::make('package_name')
                        ->label('Package Name')
                        ->placeholder('com.google.android.youtube')
                        ->required();

                return [
                    Repeater::make('time_limits')
                        ->label('Batas Waktu Aplikasi Harian')
                        ->schema([
                            $pkgField,
                            TextInput::make('daily_limit_minutes')
                                ->label('Batas Harian (Menit)')
                                ->numeric()
                                ->default(60)
                                ->required(),
                            Toggle::make('is_active')
                                ->label('Aktif')
                                ->default(true),
                        ])
                        ->collapsible()
                        ->itemLabel(fn (array $state): ?string => ($state['package_name'] ?? 'Aplikasi Baru') . ' (' . ($state['daily_limit_minutes'] ?? 0) . ' mnt)'),
                ];
            })
            ->action(function (Device $record, array $data, FcmService $fcm) {
                $items = $data['time_limits'] ?? [];
                $seen = [];
                foreach ($items as $item) {
                    $pkg = trim((string) ($item['package_name'] ?? ''));
                    if ($pkg === '') {
                        continue;
                    }
                    $seen[] = $pkg;
                    $record->timeLimits()->updateOrCreate(
                        ['package_name' => $pkg],
                        [
                            'daily_limit_minutes' => (int) ($item['daily_limit_minutes'] ?? 60),
                            'is_active' => (bool) ($item['is_active'] ?? true),
                        ]
                    );
                }
                $record->timeLimits()->whereNotIn('package_name', $seen)->delete();
                $sent = $fcm->syncRules($record);
                self::notifyDelivery('Batas Jam Layar Disimpan', $sent, $fcm);
            });
    }

    public static function setUsbDebugging(): Action
    {
        return Action::make('set_usb_debugging')
            ->label('Kunci USB Debugging')
            ->icon('heroicon-o-wrench-screwdriver')
            ->color('warning')
            ->requiresConfirmation()
            ->modalHeading('Kunci Pengaturan Pengembang & USB Debugging?')
            ->modalDescription('Mematikan USB debugging dan menyembunyikan Opsi Pengembang pada HP anak.')
            ->action(function (Device $record, FcmService $fcm) {
                $sent = $fcm->setUsbDebugging($record, true);
                self::notifyDelivery('Perintah Kunci USB Debugging Diproses', $sent, $fcm);
            });
    }

    public static function unlockUsbDebugging(): Action
    {
        return Action::make('unlock_usb_debugging')
            ->label('Buka USB Debugging')
            ->icon('heroicon-o-lock-open')
            ->color('gray')
            ->requiresConfirmation()
            ->modalHeading('Buka Kunci Opsi Pengembang & USB Debugging?')
            ->modalDescription('Mengizinkan Opsi Pengembang dan USB Debugging (ADB) diaktifkan pada HP anak.')
            ->action(function (Device $record, FcmService $fcm) {
                $sent = $fcm->setUsbDebugging($record, false);
                self::notifyDelivery('Perintah Buka USB Debugging Diproses', $sent, $fcm);
            });
    }

    public static function regeneratePairingToken(): Action
    {
        return Action::make('regenerate_pairing_token')
            ->label('Hubungkan HP / Kode QR Baru')
            ->icon('heroicon-o-qr-code')
            ->color('gray')
            ->url(fn (Device $record): string => DeviceResource::getUrl('pair', ['record' => $record]));
    }

    public static function unpair(): Action
    {
        return Action::make('unpair')
            ->label('Putus Hubungan (Unpair)')
            ->icon('heroicon-o-link-slash')
            ->color('danger')
            ->requiresConfirmation()
            ->modalHeading('Putus Hubungan HP Anak?')
            ->modalDescription('HP anak akan diputuskan dari akun ParentGuard dan token pairing dicabut.')
            ->modalSubmitActionLabel('Ya, Putus Hubungan')
            ->action(function (Device $record, FcmService $fcm) {
                $fcm->sendToDevice($record, ['cmd' => 'unpair']);
                $record->update([
                    'token_hash' => hash('sha256', 'unpaired_' . Str::random(40)),
                    'fcm_token' => null,
                    'unpaired_at' => now(),
                ]);
                $record->messages()->delete();
                $record->alerts()->create([
                    'type' => 'unpair_completed',
                    'message' => 'Perangkat telah diputuskan hubungannya dari dashboard orang tua.',
                ]);
                Notification::make()
                    ->title('HP Anak Berhasil Diputuskan!')
                    ->body("HP '{$record->name}' telah diputuskan hubungannya.")
                    ->success()
                    ->send();
            });
    }
}
