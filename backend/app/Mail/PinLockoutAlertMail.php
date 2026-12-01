<?php

namespace App\Mail;

use App\Models\DeviceAlert;
use Illuminate\Bus\Queueable;
use Illuminate\Mail\Mailable;
use Illuminate\Mail\Mailables\Content;
use Illuminate\Mail\Mailables\Envelope;
use Illuminate\Queue\SerializesModels;

class PinLockoutAlertMail extends Mailable
{
    use Queueable, SerializesModels;

    public function __construct(public DeviceAlert $alert)
    {
    }

    /**
     * @return array{subject_prefix: string, headline: string, intro: string, action_note: string}
     */
    public function alertCopy(): array
    {
        return match ($this->alert->type) {
            'geofence_breach' => [
                'subject_prefix' => '[ParentGuard] Keluar Zona Aman',
                'headline' => 'Peringatan Zona Aman',
                'intro' => 'Perangkat anak terdeteksi berada di luar perimeter zona aman:',
                'action_note' => 'Silakan periksa lokasi terkini perangkat melalui dashboard orang tua:',
            ],
            'low_battery' => [
                'subject_prefix' => '[ParentGuard] Baterai HP Kritis',
                'headline' => 'Peringatan Baterai Kritis',
                'intro' => 'Baterai perangkat anak berada pada level kritis dan tidak sedang diisi daya:',
                'action_note' => 'Ingatkan anak untuk segera mengisi daya perangkat atau pantau statusnya di dashboard:',
            ],
            'pin_lockout' => [
                'subject_prefix' => '[ParentGuard ALERT] PIN Lockout',
                'headline' => 'Peringatan Keamanan: PIN Lockout',
                'intro' => 'Sistem mendeteksi percobaan pembobolan atau kesalahan PIN berturut-turut pada perangkat anak:',
                'action_note' => 'Perangkat saat ini terkunci sementara untuk keamanan. Silakan buka dashboard orang tua untuk melihat status lengkap:',
            ],
            'tamper_detected' => [
                'subject_prefix' => '[ParentGuard ALERT] Percobaan Tamper',
                'headline' => 'Peringatan Keamanan: Tamper Terdeteksi',
                'intro' => 'Sistem mendeteksi upaya perubahan atau manipulasi perlindungan pada perangkat anak:',
                'action_note' => 'Silakan periksa log keamanan perangkat melalui dashboard orang tua:',
            ],
            'unpair_attempted' => [
                'subject_prefix' => '[ParentGuard ALERT] Upaya Putus Akun',
                'headline' => 'Peringatan Keamanan: Upaya Pemutusan Akun',
                'intro' => 'Sistem mendeteksi upaya pemutusan akun tanpa izin pada perangkat anak:',
                'action_note' => 'Silakan periksa perangkat anak dan log keamanan di dashboard orang tua:',
            ],
            'decoy_login' => [
                'subject_prefix' => '[ParentGuard ALERT] Login Mode Umpan',
                'headline' => 'Peringatan Keamanan: Login Mode Umpan',
                'intro' => 'Seseorang membuka panel menggunakan PIN umpan (decoy) pada perangkat anak:',
                'action_note' => 'Dashboard tiruan ditampilkan; pengaturan asli tetap aman. Periksa detailnya di dashboard orang tua:',
            ],
            default => [
                'subject_prefix' => '[ParentGuard ALERT] Peringatan Perangkat',
                'headline' => 'Peringatan Perangkat: ' . ucfirst(str_replace('_', ' ', (string) $this->alert->type)),
                'intro' => 'Terdapat peringatan baru dari perangkat anak:',
                'action_note' => 'Silakan buka dashboard orang tua untuk melihat status lengkap atau mengambil tindakan:',
            ],
        };
    }

    public function envelope(): Envelope
    {
        $deviceName = $this->alert->device?->name ?? 'HP Anak';
        $copy = $this->alertCopy();

        return new Envelope(
            subject: "{$copy['subject_prefix']}: {$deviceName}",
        );
    }

    public function content(): Content
    {
        return new Content(
            view: 'emails.pin_lockout_alert',
            with: [
                'copy' => $this->alertCopy(),
            ],
        );
    }
}
