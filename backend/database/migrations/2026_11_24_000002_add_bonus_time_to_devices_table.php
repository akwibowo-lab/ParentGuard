<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

return new class extends Migration {
    public function up(): void
    {
        Schema::table('devices', function (Blueprint $table) {
            $table->unsignedInteger('bonus_minutes_today')->default(0)->after('permission_health_updated_at');
            $table->date('bonus_date')->nullable()->after('bonus_minutes_today');
        });
    }

    public function down(): void
    {
        Schema::table('devices', function (Blueprint $table) {
            $table->dropColumn(['bonus_minutes_today', 'bonus_date']);
        });
    }
};
