<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

return new class extends Migration {
    public function up(): void
    {
        Schema::create('devices', function (Blueprint $t) {
            $t->id();
            $t->foreignId('user_id')->constrained()->cascadeOnDelete(); // orang tua
            $t->string('name');                    // mis. "HP Budi"
            $t->string('token_hash', 64)->unique(); // sha256 token perangkat
            $t->text('fcm_token')->nullable();
            $t->json('locked_packages')->nullable();
            $t->timestamp('last_seen_at')->nullable();
            $t->timestamps();
        });

        Schema::create('usage_reports', function (Blueprint $t) {
            $t->id();
            $t->foreignId('device_id')->constrained()->cascadeOnDelete();
            $t->timestamp('period_start');
            $t->timestamp('period_end');
            $t->json('apps');                      // [{package, seconds}]
            $t->timestamps();
        });
    }

    public function down(): void
    {
        Schema::dropIfExists('usage_reports');
        Schema::dropIfExists('devices');
    }
};
