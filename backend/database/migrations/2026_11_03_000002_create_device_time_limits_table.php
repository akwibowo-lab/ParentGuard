<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

return new class extends Migration {
    public function up(): void
    {
        Schema::create('device_time_limits', function (Blueprint $t) {
            $t->id();
            $t->foreignId('device_id')->constrained()->cascadeOnDelete();
            $t->string('package_name', 255);
            $t->unsignedInteger('daily_limit_minutes');
            $t->boolean('is_active')->default(true);
            $t->timestamps();

            $t->unique(['device_id', 'package_name']);
        });
    }

    public function down(): void
    {
        Schema::dropIfExists('device_time_limits');
    }
};

