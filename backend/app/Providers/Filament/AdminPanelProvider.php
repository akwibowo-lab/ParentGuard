<?php

namespace App\Providers\Filament;

use App\Filament\Pages\Auth\Login;
use App\Filament\Pages\Auth\VerifyTwoFactor;
use App\Filament\Pages\Profile;
use App\Http\Middleware\EnsureSecondFactorVerified;
use App\Http\Middleware\SetUserLocale;
use App\Http\Middleware\TrackOpenDeviceTabs;
use Filament\Http\Middleware\Authenticate;
use Filament\Http\Middleware\AuthenticateSession;
use Filament\Http\Middleware\DisableBladeIconComponents;
use Filament\Http\Middleware\DispatchServingFilamentEvent;
use Filament\Navigation\MenuItem;
use Filament\Pages\Dashboard;
use Filament\Panel;
use Filament\PanelProvider;
use Filament\Support\Colors\Color;
use Filament\View\PanelsRenderHook;
use Illuminate\Support\HtmlString;
use Illuminate\Cookie\Middleware\AddQueuedCookiesToResponse;
use Illuminate\Cookie\Middleware\EncryptCookies;
use Illuminate\Foundation\Http\Middleware\PreventRequestForgery;
use Illuminate\Routing\Middleware\SubstituteBindings;
use Illuminate\Session\Middleware\StartSession;
use Illuminate\View\Middleware\ShareErrorsFromSession;

class AdminPanelProvider extends PanelProvider
{
    public function panel(Panel $panel): Panel
    {
        return $panel
            ->default()
            ->id('admin')
            ->path('admin')
            ->brandName('ParentGuard')
            ->brandLogo(fn () => view('filament.brand-logo'))
            ->darkModeBrandLogo(fn () => view('filament.brand-logo-dark'))
            ->brandLogoHeight('2rem')
            ->favicon(asset('favicon.svg') . '?v=' . filemtime(public_path('favicon.svg')))
            ->login(Login::class)
            ->passwordReset()
            ->emailVerification()
            ->darkMode()
            ->font('Inter')
            ->topNavigation()
            ->maxContentWidth('5xl')
            ->colors([
                'primary' => Color::hex('#1C1917'),
                'danger' => Color::Red,
                'success' => Color::Emerald,
                'warning' => Color::Amber,
                'gray' => Color::Stone,
            ])
            ->renderHook(
                PanelsRenderHook::HEAD_END,
                fn () => view('filament.pwa-head'),
            )
            ->renderHook(
                PanelsRenderHook::STYLES_AFTER,
                fn (): HtmlString => new HtmlString(
                    '<link rel="stylesheet" href="' . asset('css/parentguard-theme.css') . '?v=' . filemtime(public_path('css/parentguard-theme.css')) . '">'
                ),
            )
            ->renderHook(
                PanelsRenderHook::GLOBAL_SEARCH_BEFORE,
                fn () => view('filament.components.device-tabs'),
            )
            ->renderHook(
                PanelsRenderHook::CONTENT_START,
                fn () => view('filament.components.back-nav'),
            )
            ->renderHook(
                PanelsRenderHook::FOOTER,
                fn () => view('filament.footer'),
            )
            ->renderHook(
                PanelsRenderHook::BODY_END,
                fn () => view('filament.components.device-chat-fab'),
            )
            ->renderHook(
                PanelsRenderHook::BODY_END,
                fn () => view('filament.pwa-sw'),
            )
            ->discoverResources(in: app_path('Filament/Resources'), for: 'App\Filament\Resources')
            ->discoverPages(in: app_path('Filament/Pages'), for: 'App\Filament\Pages')
            ->pages([
                Dashboard::class,
                Profile::class,
                VerifyTwoFactor::class,
            ])
            ->userMenuItems([
                'profile' => MenuItem::make()
                    ->label(fn (): string => __('pg.profile_menu'))
                    ->url(fn (): string => Profile::getUrl())
                    ->icon('heroicon-o-user-circle'),
            ])
            ->databaseNotifications()
            ->databaseNotificationsPolling('15s')
            ->discoverWidgets(in: app_path('Filament/Widgets'), for: 'App\Filament\Widgets')
            ->widgets([
                \App\Filament\Widgets\ParentOverview::class,
            ])
            ->middleware([
                EncryptCookies::class,
                AddQueuedCookiesToResponse::class,
                StartSession::class,
                AuthenticateSession::class,
                ShareErrorsFromSession::class,
                PreventRequestForgery::class,
                SubstituteBindings::class,
                DisableBladeIconComponents::class,
                DispatchServingFilamentEvent::class,
            ])
            ->authMiddleware([
                Authenticate::class,
                SetUserLocale::class,
                EnsureSecondFactorVerified::class,
                TrackOpenDeviceTabs::class,
            ]);
    }
}
