<?php

namespace Tests\Feature;

use App\Models\User;
use App\Services\ProfileService;
use Illuminate\Auth\Notifications\VerifyEmail;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Illuminate\Http\UploadedFile;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Facades\Hash;
use Illuminate\Support\Facades\Notification;
use Illuminate\Support\Facades\Storage;
use Illuminate\Validation\ValidationException;
use Tests\TestCase;

class ProfileTest extends TestCase
{
    use RefreshDatabase;

    public function test_change_password_requires_current_password_and_revokes_other_sessions_and_tokens(): void
    {
        $user = User::factory()->create([
            'password' => 'OldPassword123!',
        ]);

        $token = $user->createToken('old-device');
        $this->assertDatabaseCount('personal_access_tokens', 1);

        DB::table('sessions')->insert([
            [
                'id' => 'session-current',
                'user_id' => $user->id,
                'ip_address' => '127.0.0.1',
                'user_agent' => 'Chrome/120 Windows',
                'payload' => 'a',
                'last_activity' => time(),
            ],
            [
                'id' => 'session-other',
                'user_id' => $user->id,
                'ip_address' => '10.0.0.2',
                'user_agent' => 'Safari/17 iPhone',
                'payload' => 'b',
                'last_activity' => time() - 60,
            ],
        ]);

        $service = app(ProfileService::class);

        // Password lama salah ditolak
        try {
            $service->changePassword($user, 'WrongPassword99!', 'NewPassword456!', 'session-current');
            $this->fail('Seharusnya gagal saat password lama salah');
        } catch (ValidationException $e) {
            $this->assertArrayHasKey('currentPassword', $e->errors());
        }

        // Password baru < 10 karakter ditolak
        try {
            $service->changePassword($user, 'OldPassword123!', 'short9', 'session-current');
            $this->fail('Seharusnya gagal saat password baru < 10 karakter');
        } catch (ValidationException $e) {
            $this->assertArrayHasKey('newPassword', $e->errors());
        }

        // Ganti password valid -> sesi lain & token Sanctum batal, sesi saat ini tetap ada
        $service->changePassword($user, 'OldPassword123!', 'BrandNewSecurePass99!', 'session-current', '127.0.0.1', 'Chrome');

        $user->refresh();
        $this->assertTrue(Hash::check('BrandNewSecurePass99!', $user->password));
        $this->assertDatabaseHas('sessions', ['id' => 'session-current']);
        $this->assertDatabaseMissing('sessions', ['id' => 'session-other']);
        $this->assertDatabaseCount('personal_access_tokens', 0);
        $this->assertDatabaseHas('account_audit_logs', [
            'user_id' => $user->id,
            'action' => 'password_changed',
        ]);
    }

    public function test_upload_avatar_rejects_fake_mime_and_reencodes_valid_image(): void
    {
        Storage::fake('public');
        $user = User::factory()->create();
        $service = app(ProfileService::class);

        // File PHP/teks yang menyamar sebagai .jpg harus ditolak
        $fakeFile = UploadedFile::fake()->createWithContent('shell.jpg', '<?php echo "evil"; ?>');
        try {
            $service->uploadAvatar($user, $fakeFile);
            $this->fail('Seharusnya menolak MIME palsu');
        } catch (ValidationException $e) {
            $this->assertArrayHasKey('avatar', $e->errors());
        }

        // Gambar PNG valid diterima, di-reencode, dan disimpan dengan nama file acak
        $validPng = UploadedFile::fake()->image('my-original-photo.png', 200, 200);
        $storedPath = $service->uploadAvatar($user, $validPng, '127.0.0.1', 'Chrome');

        $this->assertStringStartsWith('avatars/', $storedPath);
        $this->assertStringNotContainsString('my-original-photo', $storedPath);
        Storage::disk('public')->assertExists($storedPath);
        $this->assertSame($storedPath, $user->fresh()->avatar_path);

        // Hapus foto
        $service->deleteAvatar($user->fresh());
        Storage::disk('public')->assertMissing($storedPath);
        $this->assertNull($user->fresh()->avatar_path);
    }

    public function test_email_change_resets_verification_sends_notification_and_logs_audit(): void
    {
        Notification::fake();

        $user = User::factory()->create([
            'email' => 'old@example.com',
            'email_verified_at' => now(),
        ]);

        $changed = app(ProfileService::class)->updateProfile(
            $user,
            'Budi Orang Tua',
            'new@example.com',
            'Asia/Makassar',
            'id',
            '127.0.0.1',
            'Chrome'
        );

        $this->assertTrue($changed);
        $user->refresh();
        $this->assertSame('new@example.com', $user->email);
        $this->assertNull($user->email_verified_at);
        $this->assertSame('Asia/Makassar', $user->timezone);

        Notification::assertSentTo($user, VerifyEmail::class);
        $this->assertDatabaseHas('account_audit_logs', [
            'user_id' => $user->id,
            'action' => 'email_changed',
        ]);
    }

    public function test_profile_page_is_accessible_for_authenticated_user(): void
    {
        $user = User::factory()->create([
            'locale' => 'id',
            'web_pin_hash' => \Illuminate\Support\Facades\Hash::make('1234567'),
        ]);

        $this->actingAs($user)
            ->withSession(['pg_pin_verified' => true])
            ->get('/admin/profile')
            ->assertOk()
            ->assertSee('Profil & Keamanan');
    }
}
