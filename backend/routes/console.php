<?php

use App\Models\DeviceLocation;
use App\Models\Message;
use Illuminate\Foundation\Inspiring;
use Illuminate\Support\Facades\Artisan;
use Illuminate\Support\Facades\Schedule;

Artisan::command('inspire', function () {
    $this->comment(Inspiring::quote());
})->purpose('Display an inspiring quote');

Artisan::command('parentguard:prune-locations {--days=30}', function () {
    $days = max(1, (int) $this->option('days'));
    $cutoff = now()->subDays($days);
    $deleted = DeviceLocation::where('recorded_at', '<', $cutoff)->delete();
    $this->info("Pruned {$deleted} device_locations older than {$days} days.");
})->purpose('Hapus riwayat lokasi perangkat yang lebih lama dari N hari');

Artisan::command('parentguard:prune-messages {--days=30}', function () {
    $days = max(1, (int) $this->option('days'));
    $cutoff = now()->subDays($days);
    $deleted = Message::where('created_at', '<', $cutoff)->delete();
    $this->info("Pruned {$deleted} messages older than {$days} days.");
})->purpose('Hapus pesan chat yang lebih lama dari N hari');

Schedule::command('parentguard:send-weekly-digest')->weeklyOn(1, '08:00');
Schedule::command('parentguard:prune-locations --days=30')->dailyAt('03:00');
Schedule::command('parentguard:prune-messages --days=30')->dailyAt('03:15');
