<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

return new class extends Migration
{
    public function up(): void
    {
        Schema::table('app_releases', function (Blueprint $table) {
            $table->string('app_type', 16)->default('child')->after('id');
            $table->index(['app_type', 'channel', 'version_code']);
        });
    }

    public function down(): void
    {
        Schema::table('app_releases', function (Blueprint $table) {
            $table->dropIndex(['app_type', 'channel', 'version_code']);
            $table->dropColumn('app_type');
        });
    }
};
