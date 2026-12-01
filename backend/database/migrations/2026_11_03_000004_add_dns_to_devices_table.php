<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

return new class extends Migration
{
    public function up(): void
    {
        Schema::table('devices', function (Blueprint $table) {
            $table->string('dns_mode')->nullable()->default('opportunistic')->after('locked_packages');
            $table->string('dns_host')->nullable()->after('dns_mode');
        });
    }

    public function down(): void
    {
        Schema::table('devices', function (Blueprint $table) {
            $table->dropColumn(['dns_mode', 'dns_host']);
        });
    }
};

