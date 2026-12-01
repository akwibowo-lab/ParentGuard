<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

return new class extends Migration {
    public function up(): void
    {
        Schema::table('device_time_limits', function (Blueprint $table) {
            $table->unsignedInteger('weekend_limit_minutes')->nullable()->after('daily_limit_minutes');
        });
    }

    public function down(): void
    {
        Schema::table('device_time_limits', function (Blueprint $table) {
            $table->dropColumn('weekend_limit_minutes');
        });
    }
};
