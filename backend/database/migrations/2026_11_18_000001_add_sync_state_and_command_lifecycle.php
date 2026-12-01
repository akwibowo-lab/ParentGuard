<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

return new class extends Migration {
    public function up(): void
    {
        Schema::table('devices', function (Blueprint $table) {
            $table->string('fcm_last_error')->nullable()->after('fcm_token');
            $table->timestamp('fcm_checked_at')->nullable()->after('fcm_last_error');
            $table->json('desired_state')->nullable()->after('locked_packages');
            $table->unsignedBigInteger('desired_version')->default(0)->after('desired_state');
            $table->json('applied_state')->nullable()->after('desired_version');
            $table->unsignedBigInteger('applied_version')->default(0)->after('applied_state');
            $table->timestamp('applied_at')->nullable()->after('applied_version');
        });

        Schema::table('device_commands', function (Blueprint $table) {
            $table->string('status', 20)->default('queued')->after('dispatched_via_fcm');
            $table->timestamp('sent_at')->nullable()->after('status');
            $table->timestamp('failed_at')->nullable()->after('executed_at');
            $table->string('error_message')->nullable()->after('failed_at');
        });

        Schema::table('device_time_limits', function (Blueprint $table) {
            $table->unsignedInteger('used_seconds_today')->default(0)->after('daily_limit_minutes');
            $table->timestamp('usage_updated_at')->nullable()->after('used_seconds_today');
        });
    }

    public function down(): void
    {
        Schema::table('device_time_limits', function (Blueprint $table) {
            $table->dropColumn(['used_seconds_today', 'usage_updated_at']);
        });

        Schema::table('device_commands', function (Blueprint $table) {
            $table->dropColumn(['status', 'sent_at', 'failed_at', 'error_message']);
        });

        Schema::table('devices', function (Blueprint $table) {
            $table->dropColumn([
                'fcm_last_error',
                'fcm_checked_at',
                'desired_state',
                'desired_version',
                'applied_state',
                'applied_version',
                'applied_at',
            ]);
        });
    }
};
