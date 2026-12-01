<?php

namespace App\Mail;

use Illuminate\Bus\Queueable;
use Illuminate\Mail\Mailable;
use Illuminate\Mail\Mailables\Content;
use Illuminate\Mail\Mailables\Envelope;
use Illuminate\Queue\SerializesModels;

class WeeklyDigestMail extends Mailable
{
    use Queueable, SerializesModels;

    /**
     * @param array{
     *     user: \App\Models\User,
     *     start_date: \Carbon\Carbon,
     *     end_date: \Carbon\Carbon,
     *     devices: array<int, array<string, mixed>>
     * } $digest
     */
    public function __construct(public array $digest)
    {
    }

    public function envelope(): Envelope
    {
        $start = $this->digest['start_date']->format('d M');
        $end = $this->digest['end_date']->format('d M Y');

        return new Envelope(
            subject: "[ParentGuard] Ringkasan Mingguan Aktivitas HP Anak ({$start} - {$end})",
        );
    }

    public function content(): Content
    {
        return new Content(
            view: 'emails.weekly_digest',
        );
    }
}

