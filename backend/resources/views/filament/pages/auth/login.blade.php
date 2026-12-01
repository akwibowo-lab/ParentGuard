<div class="pg-login-shell">
    {{-- Panel Kiri: Brand --}}
    <div class="pg-login-brand">
        <div class="pg-login-brand-logo">
            <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 48 56" fill="none" style="width: 1.75rem; height: 2rem; flex-shrink: 0;" aria-hidden="true">
                <path
                    fill="#FFFFFF"
                    fill-rule="evenodd"
                    clip-rule="evenodd"
                    d="M24 3.5C29 6.2 36 8 42 8.6V27C42 38.8 34.8 47.6 24 52.5C13.2 47.6 6 38.8 6 27V8.6C12 8 19 6.2 24 3.5ZM24 18.5a6 6 0 0 0 -3 11.2L19.8 38h8.4l-1.2 -8.3a6 6 0 0 0 -3 -11.2Z"
                />
            </svg>
            <span style="font-size: 1.25rem; line-height: 1; letter-spacing: -0.025em; color: #FFFFFF;">
                <span style="font-weight: 500;">Parent</span><span style="font-weight: 700;">Guard</span>
            </span>
        </div>

        <div class="pg-login-brand-copy">
            <h1 class="pg-login-headline">Kontrol HP anak, tanpa ribet.</h1>
            <p class="pg-login-lead">
                Batas waktu layar, jadwal belajar, lokasi, dan perlindungan perangkat tercatat rapi dalam satu tempat.
            </p>
        </div>

        <div class="pg-login-brand-footer">
            <span>&copy; {{ date('Y') }} ParentGuard</span>
            <span aria-hidden="true">&middot;</span>
            <span>
                Open source
                <a href="{{ config('app.source_url') }}" target="_blank" rel="noopener noreferrer" style="color: #FFFFFF; text-decoration: underline; text-underline-offset: 3px;">GitHub</a>
            </span>
        </div>
    </div>

    {{-- Panel Kanan: Form Login --}}
    <div class="pg-login-panel">
        <div
            class="pg-login-topbar"
            x-data="{
                isDark: document.documentElement.classList.contains('dark'),
                toggleTheme() {
                    this.isDark = !this.isDark;
                    document.documentElement.classList.toggle('dark', this.isDark);
                    localStorage.setItem('theme', this.isDark ? 'dark' : 'light');
                }
            }"
        >
            <button type="button" x-on:click="toggleTheme()" class="pg-btn-secondary" style="min-height: 40px; font-size: 0.8125rem;">
                <span x-show="isDark" x-cloak>Mode Terang</span>
                <span x-show="!isDark" x-cloak>Mode Gelap</span>
            </button>
        </div>

        <div class="pg-login-form-wrap">
            <div class="pg-login-form-inner">
                <h2 class="pg-login-heading">Masuk ke ParentGuard</h2>

                <div class="pg-card pg-login-card">
                    <form wire:submit="authenticate" class="pg-stack-md">
                        {{ $this->form }}

                        <button type="submit" class="pg-login-submit">
                            Masuk
                        </button>
                    </form>
                </div>

                <div class="pg-login-mobile-footer">
                    <span>&copy; {{ date('Y') }} ParentGuard</span>
                    <span aria-hidden="true">&middot;</span>
                    <span>
                        Open source
                        <a href="{{ config('app.source_url') }}" target="_blank" rel="noopener noreferrer" class="pg-footer-link">GitHub</a>
                    </span>
                </div>
            </div>
        </div>
    </div>
</div>
