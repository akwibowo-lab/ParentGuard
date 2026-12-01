<?php

namespace App\Mail;

use App\Models\AppRelease;
use Illuminate\Bus\Queueable;
use Illuminate\Mail\Mailable;
use Illuminate\Mail\Mailables\Content;
use Illuminate\Mail\Mailables\Envelope;
use Illuminate\Queue\SerializesModels;

class AppUpdateAvailableMail extends Mailable
{
    use Queueable, SerializesModels;

    public function __construct(public AppRelease $release)
    {
    }

    public function envelope(): Envelope
    {
        return new Envelope(
            subject: "[ParentGuard] Pembaruan Aplikasi Tersedia: v{$this->release->version_name}",
        );
    }

    public function content(): Content
    {
        return new Content(
            view: 'emails.app_update_available',
        );
    }
}
