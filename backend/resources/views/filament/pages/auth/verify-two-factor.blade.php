@php
    $step = $this->currentStep();
@endphp

<div style="min-height: 100dvh; display: flex; align-items: center; justify-content: center; padding: 1.5rem; background: var(--pg-bg, #FAFAF9);">
    <div style="width: 100%; max-width: 420px;">
        <div class="pg-card" style="padding: 1.75rem;">
            <div style="margin-bottom: 1.25rem;">
                <h1 style="font-size: 1.25rem; font-weight: 700; margin: 0 0 0.375rem 0;">
                    @if ($step === 'setup_pin')
                        Atur PIN Keamanan Web
                    @elseif ($step === 'verify_pin')
                        Masukkan PIN Web (Layer 2)
                    @elseif ($step === 'verify_totp')
                        Google Authenticator (Layer 3)
                    @elseif ($step === 'show_recovery')
                        Simpan Kode Pemulihan Anda
                    @else
                        Verifikasi Keamanan
                    @endif
                </h1>
                <p class="pg-subtitle" style="margin: 0;">
                    @if ($step === 'setup_pin')
                        Setiap akun wajib memiliki PIN Web 7 digit (berbeda dari PIN HP anak).
                    @elseif ($step === 'verify_pin')
                        Masukkan PIN Web Anda untuk melanjutkan.
                    @elseif ($step === 'verify_totp')
                        Masukkan kode dari aplikasi Google Authenticator.
                    @elseif ($step === 'show_recovery')
                        Simpan kode sekali pakai berikut untuk cadangan jika lupa PIN Web.
                    @endif
                </p>
            </div>

            @if ($step === 'setup_pin')
                <form wire:submit="setupPin" class="pg-stack-sm">
                    <div>
                        <label for="newPin" class="pg-label">PIN Web Baru (7 digit)</label>
                        <input id="newPin" type="password" inputmode="numeric" maxlength="7" wire:model="newPin" class="pg-input" autocomplete="off" required />
                        @error('newPin') <p class="pg-error">{{ $message }}</p> @enderror
                    </div>

                    <div>
                        <label for="newPinConfirmation" class="pg-label">Konfirmasi PIN Web</label>
                        <input id="newPinConfirmation" type="password" inputmode="numeric" maxlength="7" wire:model="newPinConfirmation" class="pg-input" autocomplete="off" required />
                        @error('newPinConfirmation') <p class="pg-error">{{ $message }}</p> @enderror
                    </div>

                    <button type="submit" class="pg-btn-primary" style="width: 100%; min-height: 44px; margin-top: 0.5rem;">
                        Simpan PIN &amp; Lanjutkan
                    </button>
                </form>
            @elseif ($step === 'show_recovery')
                <div
                    class="pg-stack-sm"
                    x-data="{
                        copied: false,
                        codesText: @js(implode("\n", $this->generatedRecoveryCodes)),
                        async copyCodes() {
                            await navigator.clipboard.writeText(this.codesText);
                            this.copied = true;
                            setTimeout(() => this.copied = false, 2000);
                        },
                        downloadCodes() {
                            const blob = new Blob(['ParentGuard Recovery Codes\n==========================\n' + this.codesText + '\n'], { type: 'text/plain;charset=utf-8' });
                            const url = URL.createObjectURL(blob);
                            const a = document.createElement('a');
                            a.href = url;
                            a.download = 'parentguard-recovery-codes.txt';
                            a.click();
                            URL.revokeObjectURL(url);
                        }
                    }"
                >
                    <div style="display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 0.5rem; font-family: ui-monospace, monospace; font-size: 0.875rem;">
                        @foreach ($this->generatedRecoveryCodes as $code)
                            <div style="padding: 0.5rem; border: 1px solid var(--pg-border); border-radius: 8px; text-align: center; user-select: all;">
                                {{ $code }}
                            </div>
                        @endforeach
                    </div>

                    <div style="display: flex; flex-wrap: wrap; gap: 0.5rem; margin-top: 0.5rem;">
                        <button type="button" x-on:click="copyCodes()" class="pg-btn-secondary" style="flex: 1; min-height: 44px;">
                            <span x-show="!copied">Salin Semua</span>
                            <span x-show="copied" x-cloak>Tersalin!</span>
                        </button>
                        <button type="button" x-on:click="downloadCodes()" class="pg-btn-secondary" style="flex: 1; min-height: 44px;">
                            Unduh (.txt)
                        </button>
                    </div>

                    <button type="button" wire:click="continueToDashboard" class="pg-btn-primary" style="width: 100%; min-height: 44px; margin-top: 0.5rem;">
                        Saya Sudah Simpan, Lanjutkan
                    </button>
                </div>
            @elseif ($useRecoveryMode)
                <form wire:submit="verifyRecoveryCode" class="pg-stack-sm">
                    <div>
                        <label for="recoveryCode" class="pg-label">Kode Pemulihan</label>
                        <input id="recoveryCode" type="text" wire:model="recoveryCode" placeholder="ABCD-EFGH" class="pg-input" autocomplete="off" required />
                        @error('recoveryCode') <p class="pg-error">{{ $message }}</p> @enderror
                    </div>

                    <button type="submit" class="pg-btn-primary" style="width: 100%; min-height: 44px;">
                        Verifikasi Kode Pemulihan
                    </button>

                    <button type="button" wire:click="$set('useRecoveryMode', false)" class="pg-btn-secondary" style="width: 100%; min-height: 44px;">
                        Kembali ke PIN / Authenticator
                    </button>
                </form>
            @elseif ($step === 'verify_pin')
                <form wire:submit="verifyPin" class="pg-stack-sm">
                    <div>
                        <label for="pinCode" class="pg-label">PIN Web</label>
                        <input id="pinCode" type="password" inputmode="numeric" maxlength="7" wire:model="pinCode" class="pg-input" autocomplete="off" autofocus required />
                        @error('pinCode') <p class="pg-error">{{ $message }}</p> @enderror
                    </div>

                    <button type="submit" class="pg-btn-primary" style="width: 100%; min-height: 44px;">
                        Verifikasi PIN
                    </button>

                    <button type="button" wire:click="$set('useRecoveryMode', true)" class="pg-btn-secondary" style="width: 100%; min-height: 44px;">
                        Lupa PIN? Pakai Kode Pemulihan
                    </button>
                </form>
            @elseif ($step === 'verify_totp')
                <form wire:submit="verifyTotp" class="pg-stack-sm">
                    <div>
                        <label for="totpCode" class="pg-label">Kode Google Authenticator</label>
                        <input id="totpCode" type="text" inputmode="numeric" maxlength="6" wire:model="totpCode" class="pg-input" autocomplete="one-time-code" autofocus required />
                        @error('totpCode') <p class="pg-error">{{ $message }}</p> @enderror
                    </div>

                    <button type="submit" class="pg-btn-primary" style="width: 100%; min-height: 44px;">
                        Verifikasi Authenticator
                    </button>

                    <button type="button" wire:click="$set('useRecoveryMode', true)" class="pg-btn-secondary" style="width: 100%; min-height: 44px;">
                        Gunakan Kode Pemulihan
                    </button>
                </form>
            @endif

            <div style="margin-top: 1.25rem; padding-top: 1rem; border-top: 1px solid var(--pg-border); text-align: center;">
                <button type="button" wire:click="logout" class="pg-btn-secondary" style="min-height: 44px;">
                    Keluar dari akun
                </button>
            </div>
        </div>
    </div>
</div>
