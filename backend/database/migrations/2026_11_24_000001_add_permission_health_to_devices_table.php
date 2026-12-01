<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

return new class extends Migration {
    public function up(): void
    {
        Schema::table('devices', function (Blueprint $table) {
            $table->json('permission_health')->nullable()->after('network_detail');
            $table->timestamp('permission_health_updated_at')->nullable()->after('permission_health');
        });
    }

    public function down(): void
    {
        Schema::table('devices', function (Blueprint $table) {
            $table->dropColumn(['permission_health', 'permission_health_updated_at']);
        });
    }
};
