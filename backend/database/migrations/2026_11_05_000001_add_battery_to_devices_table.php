<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

return new class extends Migration
{
    public function up(): void
    {
        Schema::table('devices', function (Blueprint $table) {
            $table->unsignedTinyInteger('battery_level')->nullable()->after('dns_host');
            $table->boolean('is_charging')->default(false)->after('battery_level');
            $table->timestamp('battery_updated_at')->nullable()->after('is_charging');
        });
    }

    public function down(): void
    {
        Schema::table('devices', function (Blueprint $table) {
            $table->dropColumn(['battery_level', 'is_charging', 'battery_updated_at']);
        });
    }
};

