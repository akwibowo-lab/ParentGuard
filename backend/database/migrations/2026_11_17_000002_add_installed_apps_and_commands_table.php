<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

return new class extends Migration {
    public function up(): void
    {
        Schema::table('devices', function (Blueprint $table) {
            $table->json('installed_apps')->nullable()->after('locked_packages');
        });

        Schema::create('device_commands', function (Blueprint $table) {
            $table->id();
            $table->foreignId('device_id')->constrained()->cascadeOnDelete();
            $table->string('command');
            $table->json('payload')->nullable();
            $table->boolean('dispatched_via_fcm')->default(false);
            $table->timestamp('executed_at')->nullable();
            $table->timestamps();
        });
    }

    public function down(): void
    {
        Schema::dropIfExists('device_commands');
        Schema::table('devices', function (Blueprint $table) {
            $table->dropColumn('installed_apps');
        });
    }
};
