<?php

namespace App\Console\Commands;

use App\Services\WeeklyDigestService;
use Illuminate\Console\Command;

class SendWeeklyDigestCommand extends Command
{
    /**
     * The name and signature of the console command.
     *
     * @var string
     */
    protected $signature = 'parentguard:send-weekly-digest {--user= : ID user/orang tua tertentu (opsional)}';

    /**
     * The console command description.
     *
     * @var string
     */
    protected $description = 'Kirim email ringkasan mingguan pemakaian aplikasi dan alert anak ke orang tua';

    /**
     * Execute the console command.
     */
    public function handle(WeeklyDigestService $digestService): int
    {
        $userId = $this->option('user') ? (int) $this->option('user') : null;

        $this->info('Memulai pengiriman ringkasan mingguan ParentGuard...');

        $stats = $digestService->sendWeeklyDigests($userId);

        $this->info("Selesai: {$stats['sent']} email terkirim, {$stats['failed']} gagal, {$stats['skipped']} dilewati.");

        return Command::SUCCESS;
    }
}

