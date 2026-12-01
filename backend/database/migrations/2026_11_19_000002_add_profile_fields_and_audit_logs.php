<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

return new class extends Migration
{
    public function up(): void
    {
        Schema::table('users', function (Blueprint $table) {
            if (! Schema::hasColumn('users', 'avatar_path')) {
                $table->string('avatar_path')->nullable()->after('telegram_chat_id');
            }
            if (! Schema::hasColumn('users', 'timezone')) {
                $table->string('timezone', 64)->default('Asia/Jakarta')->after('avatar_path');
            }
            if (! Schema::hasColumn('users', 'locale')) {
                $table->string('locale', 10)->default('id')->after('timezone');
            }
        });

        Schema::create('account_audit_logs', function (Blueprint $table) {
            $table->id();
            $table->foreignId('user_id')->constrained()->cascadeOnDelete();
            $table->string('action', 60);
            $table->string('ip_address', 45)->nullable();
            $table->string('user_agent', 255)->nullable();
            $table->json('metadata')->nullable();
            $table->timestamp('created_at')->useCurrent();

            $table->index(['user_id', 'created_at']);
        });
    }

    public function down(): void
    {
        Schema::dropIfExists('account_audit_logs');

        Schema::table('users', function (Blueprint $table) {
            $cols = array_filter(
                ['avatar_path', 'timezone', 'locale'],
                fn (string $c): bool => Schema::hasColumn('users', $c)
            );
            if (! empty($cols)) {
                $table->dropColumn($cols);
            }
        });
    }
};
