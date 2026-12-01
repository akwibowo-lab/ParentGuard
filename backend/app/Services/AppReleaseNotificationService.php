<?php

namespace App\Services;

use App\Mail\AppUpdateAvailableMail;
use App\Models\AppRelease;
use App\Models\User;
use Filament\Actions\Action;
use Filament\Notifications\Notification;
use Illuminate\Support\Facades\Log;
use Illuminate\Support\Facades\Mail;
use Throwable;

class AppReleaseNotificationService
{
    /**
     * Kirim notifikasi web (Filament database) dan email (Resend) ke orang tua saat rilis APK baru tersedia.
     *
     * @return array{database_sent: int, email_sent: int}
     */
    public function notifyParents(AppRelease $release): array
    {
        $databaseSent = 0;
        $emailSent = 0;

        $users = User::query()
            ->whereNotNull('email_verified_at')
            ->get();

        $emailEnabled = (bool) config('services.external_alerts.email_enabled', true);

        foreach ($users as $user) {
            try {
                Notification::make()
                    ->title("Pembaruan Aplikasi Tersedia: v{$release->version_name}")
                    ->body("Versi v{$release->version_name} (build {$release->version_code}) siap dipasang via OTA ke HP anak.")
                    ->info()
                    ->icon('heroicon-o-arrow-up-tray')
                    ->actions([
                        Action::make('open_updates')
                            ->button()
                            ->label('Pembaruan Aplikasi')
                            ->url(url('/admin/app-updates')),
                    ])
                    ->sendToDatabase($user);
                $databaseSent++;
            } catch (Throwable $e) {
                Log::warning('Gagal menyimpan notifikasi web rilis APK: ' . $e->getMessage(), [
                    'release_id' => $release->id,
                    'user_id' => $user->id,
                ]);
            }

            if ($emailEnabled && ! empty($user->email)) {
                try {
                    Mail::to($user->email)->send(new AppUpdateAvailableMail($release));
                    $emailSent++;
                } catch (Throwable $e) {
                    Log::error('Gagal mengirim email notifikasi rilis APK: ' . $e->getMessage(), [
                        'release_id' => $release->id,
                        'user_id' => $user->id,
                    ]);
                }
            }
        }

        return [
            'database_sent' => $databaseSent,
            'email_sent' => $emailSent,
        ];
    }
}
