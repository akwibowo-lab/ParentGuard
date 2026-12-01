<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

return new class extends Migration {
    public function up(): void
    {
        Schema::table('device_alerts', function (Blueprint $table) {
            $table->timestamp('read_at')->nullable()->after('details');
        });
    }

    public function down(): void
    {
        Schema::table('device_alerts', function (Blueprint $table) {
            $table->dropColumn('read_at');
        });
    }
};
