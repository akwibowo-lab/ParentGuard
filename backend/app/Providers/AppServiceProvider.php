<?php

namespace App\Providers;

use Illuminate\Support\Facades\Mail;
use Illuminate\Support\ServiceProvider;

class AppServiceProvider extends ServiceProvider
{
    public function register(): void
    {
        //
    }

    public function boot(): void
    {
        $replyTo = (string) env('MAIL_REPLY_TO_ADDRESS', '');
        if ($replyTo !== '') {
            Mail::alwaysReplyTo($replyTo, (string) env('MAIL_FROM_NAME', 'ParentGuard'));
        }
    }
}
