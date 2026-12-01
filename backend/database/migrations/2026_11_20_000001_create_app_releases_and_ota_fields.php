<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

return new class extends Migration {
    public function up(): void
    {
        Schema::create('app_releases', function (Blueprint $table) {
            $table->id();
            $table->unsignedBigInteger('version_code');
            $table->string('version_name', 64);
            $table->string('sha256', 64);
            $table->unsignedBigInteger('size');
            $table->string('file_path');
            $table->text('notes')->nullable();
            $table->string('channel', 32)->default('stable');
            $table->boolean('mandatory')->default(false);
            $table->timestamps();

            $table->index(['channel', 'version_code']);
        });

        Schema::table('devices', function (Blueprint $table) {
            $table->unsignedBigInteger('app_version_code')->nullable()->after('last_seen_at');
            $table->string('app_version_name', 64)->nullable()->after('app_version_code');
            $table->string('ota_status', 64)->nullable()->after('app_version_name');
            $table->string('ota_message', 255)->nullable()->after('ota_status');
            $table->timestamp('ota_updated_at')->nullable()->after('ota_message');
        });
    }

    public function down(): void
    {
        Schema::table('devices', function (Blueprint $table) {
            $table->dropColumn([
                'app_version_code',
                'app_version_name',
                'ota_status',
                'ota_message',
                'ota_updated_at',
            ]);
        });

        Schema::dropIfExists('app_releases');
    }
};
