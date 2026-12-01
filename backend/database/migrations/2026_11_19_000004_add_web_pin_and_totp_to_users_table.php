<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

return new class extends Migration
{
    public function up(): void
    {
        Schema::table('users', function (Blueprint $table) {
            if (! Schema::hasColumn('users', 'web_pin_hash')) {
                $table->string('web_pin_hash')->nullable()->after('password');
            }
            if (! Schema::hasColumn('users', 'totp_secret')) {
                $table->text('totp_secret')->nullable()->after('web_pin_hash');
            }
            if (! Schema::hasColumn('users', 'totp_enabled')) {
                $table->boolean('totp_enabled')->default(false)->after('totp_secret');
            }
            if (! Schema::hasColumn('users', 'recovery_codes_hash')) {
                $table->json('recovery_codes_hash')->nullable()->after('totp_enabled');
            }
        });
    }

    public function down(): void
    {
        Schema::table('users', function (Blueprint $table) {
            $cols = array_filter(
                ['web_pin_hash', 'totp_secret', 'totp_enabled', 'recovery_codes_hash'],
                fn (string $c): bool => Schema::hasColumn('users', $c)
            );
            if (! empty($cols)) {
                $table->dropColumn($cols);
            }
        });
    }
};
