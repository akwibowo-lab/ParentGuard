@php
    use App\Services\CoParentService;
    use App\Services\ProfileService;
    use Illuminate\Support\Facades\Auth;

    $user = Auth::user();
    $avatarUrl = $user->getFilamentAvatarUrl();
    $initial = mb_strtoupper(mb_substr((string) $user->name, 0, 1));
    $sessions = app(ProfileService::class)->activeSessions($user, session()->getId());
    $coParentService = app(CoParentService::class);
    $ownedDevices = $user->devices()->orderBy('name')->get(['id', 'name']);
    $coParents = $ownedDevices->isNotEmpty() ? $coParentService->listCoParentsForOwner($user) : collect();
    $sharedDevices = $coParentService->listSharedDevicesForCoParent($user);
    $timezones = [
        'Asia/Jakarta' => 'Asia/Jakarta (WIB)',
        'Asia/Makassar' => 'Asia/Makassar (WITA)',
        'Asia/Jayapura' => 'Asia/Jayapura (WIT)',
        'UTC' => 'UTC',
    ];
@endphp

<x-filament-panels::page>
    <div class="pg-container-narrow pg-stack-lg">
        {{-- 1. Foto Profil --}}
        <div class="pg-card">
            <div class="pg-card-head-bordered">
                <h2 class="pg-title-sm">{{ __('pg.avatar_title') }}</h2>
                <p class="pg-subtitle">{{ __('pg.avatar_desc') }}</p>
            </div>
            <form wire:submit="saveAvatar" class="pg-card-body pg-stack-sm">
                <div style="display: flex; flex-wrap: wrap; align-items: center; gap: 1rem;">
                    @if ($avatarUrl)
                        <img
                            src="{{ $avatarUrl }}"
                            alt="{{ __('pg.avatar_title') }} {{ $user->name }}"
                            width="64"
                            height="64"
                            style="width: 64px; height: 64px; border-radius: 999px; object-fit: cover; border: 1px solid var(--pg-border);"
                        />
                    @else
                        <div
                            aria-hidden="true"
                            style="width: 64px; height: 64px; border-radius: 999px; display: flex; align-items: center; justify-content: center; font-weight: 700; font-size: 1.5rem; background: var(--pg-surface-hover); border: 1px solid var(--pg-border);"
                        >
                            {{ $initial }}
                        </div>
                    @endif

                    <div style="flex: 1; min-width: 200px;">
                        <label for="avatarUpload" class="pg-label-sm">{{ __('pg.avatar_choose') }}</label>
                        <input
                            id="avatarUpload"
                            type="file"
                            wire:model="avatarUpload"
                            accept="image/jpeg,image/png,image/webp"
                            class="pg-input"
                            style="padding: 0.5rem;"
                        />
                        @error('avatarUpload') <p class="pg-error">{{ $message }}</p> @enderror
                        @error('avatar') <p class="pg-error">{{ $message }}</p> @enderror
                    </div>
                </div>

                <div style="display: flex; flex-wrap: wrap; gap: 0.75rem; margin-top: 0.75rem;">
                    <button type="submit" class="pg-btn-primary" style="min-height: 44px;">
                        {{ __('pg.avatar_upload') }}
                    </button>
                    @if ($avatarUrl)
                        <button type="button" wire:click="removeAvatar" class="pg-btn-danger-outline" style="min-height: 44px;">
                            {{ __('pg.avatar_delete') }}
                        </button>
                    @endif
                </div>
            </form>
        </div>

        {{-- 2. Informasi Profil & Preferensi --}}
        <form wire:submit="saveProfile" class="pg-card">
            <div class="pg-card-head-bordered">
                <h2 class="pg-title-sm">{{ __('pg.account_title') }}</h2>
                <p class="pg-subtitle">{{ __('pg.account_desc') }}</p>
            </div>
            <div class="pg-card-body pg-stack-sm">
                <div>
                    <label for="profileName" class="pg-label">{{ __('pg.name') }}</label>
                    <input id="profileName" type="text" wire:model="name" class="pg-input" required />
                    @error('name') <p class="pg-error">{{ $message }}</p> @enderror
                </div>

                <div>
                    <label for="profileEmail" class="pg-label">{{ __('pg.email') }}</label>
                    <input id="profileEmail" type="email" wire:model="email" class="pg-input" required />
                    @error('email') <p class="pg-error">{{ $message }}</p> @enderror

                    <div style="margin-top: 0.5rem; display: flex; flex-wrap: wrap; align-items: center; gap: 0.75rem;">
                        @if ($user->hasVerifiedEmail())
                            <span class="pg-badge pg-badge-success">{{ __('pg.email_verified') }}</span>
                        @else
                            <span class="pg-badge pg-badge-warning">{{ __('pg.email_unverified') }}</span>
                            <button type="button" wire:click="resendVerification" class="pg-btn-secondary" style="min-height: 44px; font-size: 0.8125rem;">
                                {{ __('pg.email_resend') }}
                            </button>
                        @endif
                    </div>
                </div>

                <div style="display: grid; grid-template-columns: repeat(auto-fit, minmax(200px, 1fr)); gap: 1rem;">
                    <div>
                        <label for="profileTimezone" class="pg-label">{{ __('pg.timezone') }}</label>
                        <select id="profileTimezone" wire:model="timezone" class="pg-select">
                            @foreach ($timezones as $tzValue => $tzLabel)
                                <option value="{{ $tzValue }}">{{ $tzLabel }}</option>
                            @endforeach
                        </select>
                        @error('timezone') <p class="pg-error">{{ $message }}</p> @enderror
                    </div>

                    <div>
                        <label for="profileLocale" class="pg-label">{{ __('pg.language') }}</label>
                        <select id="profileLocale" wire:model="locale" class="pg-select">
                            <option value="id">Bahasa Indonesia</option>
                            <option value="en">English</option>
                        </select>
                        @error('locale') <p class="pg-error">{{ $message }}</p> @enderror
                    </div>
                </div>
            </div>
            <div class="pg-card-footer">
                <button type="submit" class="pg-btn-primary" style="min-height: 44px;">
                    {{ __('pg.save_profile') }}
                </button>
            </div>
        </form>

        {{-- 3. Keamanan Login (Tab: Password | PIN Web | Authenticator & Pemulihan) --}}
        <div
            class="pg-card"
            x-data="{
                tab: @js(($this->pendingTotpQrSvg || ! empty($this->freshRecoveryCodes) || $errors->has('totpConfirmCode') || $errors->has('totpDisablePassword')) ? 'totp' : (($errors->has('pinCurrentPassword') || $errors->has('newWebPin')) ? 'pin' : 'password')),
                copied: false,
                async copyCodes() {
                    const text = ($wire.freshRecoveryCodes || []).join('\n');
                    if (!text) return;
                    await navigator.clipboard.writeText(text);
                    this.copied = true;
                    setTimeout(() => this.copied = false, 2000);
                },
                downloadCodes() {
                    const text = ($wire.freshRecoveryCodes || []).join('\n');
                    if (!text) return;
                    const blob = new Blob(['ParentGuard Recovery Codes\n==========================\n' + text + '\n'], { type: 'text/plain;charset=utf-8' });
                    const url = URL.createObjectURL(blob);
                    const a = document.createElement('a');
                    a.href = url;
                    a.download = 'parentguard-recovery-codes.txt';
                    a.click();
                    URL.revokeObjectURL(url);
                }
            }"
        >
            <div class="pg-card-head-bordered pg-inline-between" style="flex-wrap: wrap; gap: 0.5rem;">
                <div>
                    <h2 class="pg-title-sm">{{ __('pg.security_title') }}</h2>
                    <p class="pg-subtitle">{{ __('pg.security_desc') }}</p>
                </div>
                @if ($user->totp_enabled)
                    <span class="pg-badge pg-badge-success">3-Layer ({{ __('pg.totp_active') }})</span>
                @else
                    <span class="pg-badge">2-Layer (Password + PIN)</span>
                @endif
            </div>

            <div class="pg-tabs" role="tablist" aria-label="{{ __('pg.security_title') }}">
                <button
                    type="button"
                    role="tab"
                    x-bind:aria-selected="tab === 'password'"
                    x-on:click="tab = 'password'"
                    class="pg-tab-btn"
                    x-bind:class="{ 'is-active': tab === 'password' }"
                >
                    {{ __('pg.tab_password') }}
                </button>
                <button
                    type="button"
                    role="tab"
                    x-bind:aria-selected="tab === 'pin'"
                    x-on:click="tab = 'pin'"
                    class="pg-tab-btn"
                    x-bind:class="{ 'is-active': tab === 'pin' }"
                >
                    {{ __('pg.tab_pin') }}
                </button>
                <button
                    type="button"
                    role="tab"
                    x-bind:aria-selected="tab === 'totp'"
                    x-on:click="tab = 'totp'"
                    class="pg-tab-btn"
                    x-bind:class="{ 'is-active': tab === 'totp' }"
                >
                    {{ __('pg.tab_totp') }}
                </button>
            </div>

            {{-- Tab 1: Ubah Password --}}
            <form wire:submit="updatePassword" x-show="tab === 'password'" role="tabpanel">
                <div class="pg-card-body pg-stack-sm">
                    <p class="pg-subtitle">{{ __('pg.password_desc') }}</p>

                    <div>
                        <label for="currentPassword" class="pg-label">{{ __('pg.current_password') }}</label>
                        <input id="currentPassword" type="password" wire:model="currentPassword" class="pg-input" autocomplete="current-password" required />
                        @error('currentPassword') <p class="pg-error">{{ $message }}</p> @enderror
                    </div>

                    <div>
                        <label for="newPassword" class="pg-label">{{ __('pg.new_password') }}</label>
                        <input id="newPassword" type="password" wire:model="newPassword" class="pg-input" autocomplete="new-password" minlength="10" required />
                        @error('newPassword') <p class="pg-error">{{ $message }}</p> @enderror
                    </div>

                    <div>
                        <label for="newPasswordConfirmation" class="pg-label">{{ __('pg.confirm_password') }}</label>
                        <input id="newPasswordConfirmation" type="password" wire:model="newPasswordConfirmation" class="pg-input" autocomplete="new-password" minlength="10" required />
                        @error('newPasswordConfirmation') <p class="pg-error">{{ $message }}</p> @enderror
                    </div>
                </div>
                <div class="pg-card-footer">
                    <button type="submit" class="pg-btn-primary" style="min-height: 44px;">
                        {{ __('pg.save_password') }}
                    </button>
                </div>
            </form>

            {{-- Tab 2: PIN Web 7 Digit --}}
            <form wire:submit="updateWebPin" x-show="tab === 'pin'" x-cloak role="tabpanel">
                <div class="pg-card-body pg-stack-sm">
                    <p class="pg-subtitle">{{ __('pg.web_pin_desc') }}</p>

                    <div>
                        <label for="pinCurrentPassword" class="pg-label">{{ __('pg.current_password') }}</label>
                        <input id="pinCurrentPassword" type="password" wire:model="pinCurrentPassword" class="pg-input" autocomplete="current-password" required />
                        @error('pinCurrentPassword') <p class="pg-error">{{ $message }}</p> @enderror
                    </div>

                    <div>
                        <label for="newWebPin" class="pg-label">{{ __('pg.web_pin_new') }}</label>
                        <input id="newWebPin" type="password" inputmode="numeric" maxlength="7" wire:model="newWebPin" class="pg-input" autocomplete="off" required />
                        @error('newWebPin') <p class="pg-error">{{ $message }}</p> @enderror
                    </div>

                    <div>
                        <label for="newWebPinConfirmation" class="pg-label">{{ __('pg.web_pin_confirm') }}</label>
                        <input id="newWebPinConfirmation" type="password" inputmode="numeric" maxlength="7" wire:model="newWebPinConfirmation" class="pg-input" autocomplete="off" required />
                        @error('newWebPinConfirmation') <p class="pg-error">{{ $message }}</p> @enderror
                    </div>
                </div>
                <div class="pg-card-footer">
                    <button type="submit" class="pg-btn-primary" style="min-height: 44px;">
                        {{ __('pg.web_pin_save') }}
                    </button>
                </div>
            </form>

            {{-- Tab 3: Authenticator & Kode Pemulihan --}}
            <div x-show="tab === 'totp'" x-cloak role="tabpanel" class="pg-card-body pg-stack-sm">
                <p class="pg-subtitle">{{ __('pg.totp_desc') }}</p>

                @if (! $user->totp_enabled && ! $this->pendingTotpQrSvg)
                    <div>
                        <button type="button" wire:click="startTotpSetup" class="pg-btn-primary" style="min-height: 44px;">
                            {{ __('pg.totp_setup_btn') }}
                        </button>
                    </div>
                @elseif (! $user->totp_enabled && $this->pendingTotpQrSvg)
                    <div style="display: flex; flex-direction: column; align-items: center; gap: 1rem;">
                        <div style="background: #ffffff; padding: 0.75rem; border-radius: 12px; border: 1px solid #e7e5e4; max-width: 220px; width: 100%;">
                            {!! $this->pendingTotpQrSvg !!}
                        </div>
                        <p class="pg-subtitle" style="font-family: ui-monospace, monospace; user-select: all;">
                            Secret: {{ $this->pendingTotpSecret }}
                        </p>
                    </div>

                    <form wire:submit="confirmTotpSetup" class="pg-stack-sm">
                        <div>
                            <label for="totpConfirmCode" class="pg-label">{{ __('pg.totp_code_label') }}</label>
                            <input id="totpConfirmCode" type="text" inputmode="numeric" maxlength="6" wire:model="totpConfirmCode" class="pg-input" autocomplete="one-time-code" required />
                            @error('totpConfirmCode') <p class="pg-error">{{ $message }}</p> @enderror
                        </div>
                        <button type="submit" class="pg-btn-primary" style="min-height: 44px;">
                            {{ __('pg.totp_confirm_btn') }}
                        </button>
                    </form>
                @else
                    <form wire:submit="disableTotp" class="pg-stack-sm">
                        <div>
                            <label for="totpDisablePassword" class="pg-label">{{ __('pg.current_password') }}</label>
                            <input id="totpDisablePassword" type="password" wire:model="totpDisablePassword" class="pg-input" autocomplete="current-password" required />
                            @error('totpDisablePassword') <p class="pg-error">{{ $message }}</p> @enderror
                        </div>
                        <button type="submit" class="pg-btn-danger-outline" style="min-height: 44px;">
                            {{ __('pg.totp_disable_btn') }}
                        </button>
                    </form>
                @endif

                <div style="border-top: 1px solid var(--pg-border); padding-top: 1rem; margin-top: 0.5rem;" class="pg-stack-sm">
                    <div class="pg-inline-between" style="flex-wrap: wrap; gap: 0.5rem;">
                        <div>
                            <div class="pg-row-title">{{ __('pg.recovery_title') }}</div>
                            <div class="pg-row-sub">{{ __('pg.recovery_desc') }}</div>
                        </div>
                        <button type="button" wire:click="regenerateRecoveryCodes" class="pg-btn-secondary" style="min-height: 44px;">
                            {{ __('pg.recovery_regen') }}
                        </button>
                    </div>

                    @if (! empty($this->freshRecoveryCodes))
                        <div style="display: grid; grid-template-columns: repeat(auto-fit, minmax(120px, 1fr)); gap: 0.5rem; font-family: ui-monospace, monospace; font-size: 0.875rem;">
                            @foreach ($this->freshRecoveryCodes as $code)
                                <div style="padding: 0.5rem; border: 1px solid var(--pg-border); border-radius: 8px; text-align: center; user-select: all;">
                                    {{ $code }}
                                </div>
                            @endforeach
                        </div>

                        <div style="display: flex; flex-wrap: wrap; gap: 0.5rem; margin-top: 0.5rem;">
                            <button type="button" x-on:click="copyCodes()" class="pg-btn-secondary" style="min-height: 44px;">
                                <span x-show="!copied">{{ __('pg.recovery_copy') }}</span>
                                <span x-show="copied" x-cloak>{{ __('pg.recovery_copied') }}</span>
                            </button>
                            <button type="button" x-on:click="downloadCodes()" class="pg-btn-secondary" style="min-height: 44px;">
                                {{ __('pg.recovery_download') }}
                            </button>
                        </div>
                    @endif
                </div>
            </div>
        </div>

        {{-- 4. Admin Kedua / Co-Parent (Akses Keluarga) --}}
        @if ($ownedDevices->isNotEmpty())
            <div class="pg-card">
                <div class="pg-card-head-bordered">
                    <h2 class="pg-title-sm">{{ __('pg.coparent_title') }}</h2>
                    <p class="pg-subtitle">{{ __('pg.coparent_desc') }}</p>
                </div>

                @if ($coParents->isEmpty())
                    <div class="pg-card-body">
                        <p class="pg-subtitle" style="margin: 0;">{{ __('pg.coparent_empty') }}</p>
                    </div>
                @else
                    <div>
                        @foreach ($coParents as $entry)
                            @php
                                $cpUser = $entry['user'];
                                $cpHasPin = ! empty($cpUser->web_pin_hash);
                                $cpHasTotp = (bool) $cpUser->totp_enabled;
                            @endphp
                            <div class="pg-row-item {{ $loop->first ? 'pg-row-item-first' : '' }}" style="flex-direction: column; align-items: stretch; gap: 0.75rem;">
                                <div class="pg-inline-between">
                                    <div>
                                        <div class="pg-row-title" style="display: flex; flex-wrap: wrap; align-items: center; gap: 0.5rem;">
                                            <span>{{ $cpUser->name }}</span>
                                            <span class="pg-badge {{ ($cpHasPin || $cpHasTotp) ? 'pg-badge-success' : 'pg-badge-warning' }}">
                                                @if ($cpHasTotp)
                                                    2FA Aktif
                                                @elseif ($cpHasPin)
                                                    PIN Aktif
                                                @else
                                                    Belum atur PIN/2FA
                                                @endif
                                            </span>
                                        </div>
                                        <div class="pg-row-sub">{{ $cpUser->email }}</div>
                                    </div>
                                    <button
                                        type="button"
                                        wire:click="revokeCoParent({{ $cpUser->id }})"
                                        wire:confirm="Cabut seluruh akses {{ $cpUser->name }} terhadap perangkat anak Anda?"
                                        class="pg-btn-danger-outline"
                                    >
                                        Cabut Akses
                                    </button>
                                </div>

                                @if ($ownedDevices->count() > 1)
                                    <div style="display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: 0.75rem;">
                                        <div class="pg-check-grid">
                                            @foreach ($ownedDevices as $dev)
                                                <label class="pg-check-chip">
                                                    <input
                                                        type="checkbox"
                                                        value="{{ $dev->id }}"
                                                        wire:model="coParentEditDevices.{{ $cpUser->id }}"
                                                    />
                                                    <span>{{ $dev->name }}</span>
                                                </label>
                                            @endforeach
                                        </div>
                                        <button
                                            type="button"
                                            wire:click="updateCoParentDevices({{ $cpUser->id }})"
                                            class="pg-btn-secondary"
                                        >
                                            Simpan Perangkat
                                        </button>
                                    </div>
                                @else
                                    <div class="pg-row-sub" style="margin: 0;">
                                        Akses perangkat: {{ $entry['devices']->pluck('name')->implode(', ') }}
                                    </div>
                                @endif
                            </div>
                        @endforeach
                    </div>
                @endif

                <form wire:submit="addCoParent" class="pg-card-body pg-stack-sm" style="border-top: 1px solid var(--pg-border);">
                    <div>
                        <h3 class="pg-row-title" style="font-weight: 600;">{{ __('pg.coparent_add_heading') }}</h3>
                        <p class="pg-subtitle" style="margin-top: 0.125rem;">{{ __('pg.coparent_add_desc') }}</p>
                    </div>

                    <div class="pg-grid-2">
                        <div>
                            <label for="coParentName" class="pg-label">{{ __('pg.coparent_name') }}</label>
                            <input
                                id="coParentName"
                                type="text"
                                wire:model="coParentName"
                                placeholder="Nama pasangan (wajib jika akun baru)"
                                class="pg-input"
                            />
                            @error('coParentName') <p class="pg-error">{{ $message }}</p> @enderror
                        </div>

                        <div>
                            <label for="coParentEmail" class="pg-label">{{ __('pg.coparent_email') }}</label>
                            <input
                                id="coParentEmail"
                                type="email"
                                wire:model="coParentEmail"
                                placeholder="email@contoh.com"
                                class="pg-input"
                                required
                            />
                            @error('coParentEmail') <p class="pg-error">{{ $message }}</p> @enderror
                        </div>
                    </div>

                    <div class="pg-grid-2">
                        <div>
                            <label for="coParentPassword" class="pg-label">{{ __('pg.coparent_password') }}</label>
                            <input
                                id="coParentPassword"
                                type="password"
                                wire:model="coParentPassword"
                                autocomplete="new-password"
                                placeholder="Min. 10 karakter (kosongkan jika akun sudah ada)"
                                class="pg-input"
                            />
                            @error('coParentPassword') <p class="pg-error">{{ $message }}</p> @enderror
                        </div>

                        <div>
                            <label for="coParentPasswordConfirmation" class="pg-label">{{ __('pg.coparent_password_confirm') }}</label>
                            <input
                                id="coParentPasswordConfirmation"
                                type="password"
                                wire:model="coParentPasswordConfirmation"
                                autocomplete="new-password"
                                placeholder="Ketik ulang password akun baru"
                                class="pg-input"
                            />
                            @error('coParentPasswordConfirmation') <p class="pg-error">{{ $message }}</p> @enderror
                        </div>
                    </div>

                    <div>
                        <span class="pg-label">{{ __('pg.coparent_devices') }}</span>
                        <div class="pg-check-grid">
                            @foreach ($ownedDevices as $dev)
                                <label class="pg-check-chip">
                                    <input
                                        type="checkbox"
                                        value="{{ $dev->id }}"
                                        wire:model="coParentDeviceIds"
                                    />
                                    <span>{{ $dev->name }}</span>
                                </label>
                            @endforeach
                        </div>
                        @error('coParentDeviceIds') <p class="pg-error">{{ $message }}</p> @enderror
                    </div>

                    <div class="pg-section-divider">
                        <label for="coParentOwnerPassword" class="pg-label">
                            {{ __('pg.coparent_owner_password') }} ({{ $user->email }})
                        </label>
                        <p class="pg-helper">{{ __('pg.coparent_owner_password_help') }}</p>
                        <input
                            id="coParentOwnerPassword"
                            type="password"
                            wire:model="coParentOwnerPassword"
                            autocomplete="current-password"
                            placeholder="Password login akun Anda saat ini"
                            class="pg-input"
                            required
                        />
                        @error('coParentOwnerPassword') <p class="pg-error">{{ $message }}</p> @enderror
                    </div>

                    <div class="pg-actions-end">
                        <button type="submit" wire:loading.attr="disabled" wire:target="addCoParent" class="pg-btn-primary">
                            <span wire:loading.remove wire:target="addCoParent">{{ __('pg.coparent_submit') }}</span>
                            <span wire:loading wire:target="addCoParent">Menyimpan...</span>
                        </button>
                    </div>
                </form>
            </div>
        @endif

        @if ($sharedDevices->isNotEmpty())
            <div class="pg-card">
                <div class="pg-card-head-bordered">
                    <h2 class="pg-title-sm">{{ __('pg.coparent_shared_title') }}</h2>
                    <p class="pg-subtitle">{{ __('pg.coparent_shared_desc') }}</p>
                </div>
                <div>
                    @foreach ($sharedDevices as $sDev)
                        <div class="pg-row-item {{ $loop->first ? 'pg-row-item-first' : '' }}" style="flex-wrap: wrap;">
                            <div>
                                <div class="pg-row-title">{{ $sDev->name }}</div>
                                <div class="pg-row-sub">Pemilik utama: {{ $sDev->user?->name ?? 'Orang tua' }} ({{ $sDev->user?->email }})</div>
                            </div>
                            <button
                                type="button"
                                wire:click="leaveSharedDevice({{ $sDev->id }})"
                                wire:confirm="Lepas akses Anda dari perangkat {{ $sDev->name }}?"
                                class="pg-btn-secondary"
                            >
                                Lepas Akses
                            </button>
                        </div>
                    @endforeach
                </div>
            </div>
        @endif

        {{-- 6. Sesi Login Aktif --}}
        <div class="pg-card">
            <div class="pg-card-head-bordered">
                <h2 class="pg-title-sm">{{ __('pg.sessions_title') }}</h2>
                <p class="pg-subtitle">{{ __('pg.sessions_desc') }}</p>
            </div>

            @if ($sessions->isEmpty())
                <div class="pg-card-body">
                    <p class="pg-subtitle">{{ __('pg.sessions_empty') }}</p>
                </div>
            @else
                <div>
                    @foreach ($sessions as $s)
                        <div class="pg-row-item {{ $loop->first ? 'pg-row-item-first' : '' }}">
                            <div>
                                <div class="pg-row-title">
                                    {{ $s['device_label'] }}
                                    @if ($s['is_current'])
                                        <span class="pg-badge pg-badge-success" style="margin-left: 0.5rem;">{{ __('pg.sessions_this_device') }}</span>
                                    @endif
                                </div>
                                <div class="pg-row-sub">
                                    IP {{ $s['ip_address'] }} · {{ $s['last_active'] }}
                                </div>
                            </div>
                        </div>
                    @endforeach
                </div>
            @endif

            <form wire:submit="logoutOtherDevices" class="pg-card-body pg-stack-sm" style="border-top: 1px solid var(--pg-border);">
                <div>
                    <label for="logoutPassword" class="pg-label">{{ __('pg.sessions_logout_label') }}</label>
                    <input id="logoutPassword" type="password" wire:model="logoutPassword" class="pg-input" autocomplete="current-password" required />
                    @error('logoutPassword') <p class="pg-error">{{ $message }}</p> @enderror
                </div>
                <div>
                    <button type="submit" class="pg-btn-danger-outline" style="min-height: 44px;">
                        {{ __('pg.sessions_logout_btn') }}
                    </button>
                </div>
            </form>
        </div>
    </div>
</x-filament-panels::page>
