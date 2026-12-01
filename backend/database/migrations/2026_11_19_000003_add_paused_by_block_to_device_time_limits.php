<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

return new class extends Migration
{
    public function up(): void
    {
        Schema::table('device_time_limits', function (Blueprint $table) {
            if (! Schema::hasColumn('device_time_limits', 'paused_by_block')) {
                $table->boolean('paused_by_block')->default(false)->after('is_active');
            }
        });
    }

    public function down(): void
    {
        Schema::table('device_time_limits', function (Blueprint $table) {
            if (Schema::hasColumn('device_time_limits', 'paused_by_block')) {
                $table->dropColumn('paused_by_block');
            }
        });
    }
};
