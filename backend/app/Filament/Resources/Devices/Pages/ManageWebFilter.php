<?php

namespace App\Filament\Resources\Devices\Pages;

use App\Filament\Resources\Devices\DeviceActions;
use App\Filament\Resources\Devices\DeviceResource;
use App\Services\FcmService;
use Filament\Resources\Pages\Concerns\InteractsWithRecord;
use Filament\Resources\Pages\Page;
use Illuminate\Contracts\Support\Htmlable;

class ManageWebFilter extends Page
{
    use InteractsWithRecord;

    protected static string $resource = DeviceResource::class;

    protected string $view = 'filament.resources.devices.pages.manage-web-filter';

    public string $mode = 'off';

    /** @var array<int, string> */
    public array $domains = [];

    public string $newDomain = '';

    public string $bulkDomains = '';

    public bool $disableIncognito = true;

    public bool $disableDoh = true;

    public bool $forceSafeSearch = false;

    public bool $suspendOtherBrowsers = false;

    public function mount(int|string $record): void
    {
        $this->record = $this->resolveRecord($record);
        $wf = $this->record->effectiveDesiredState()['web_filter'];

        $this->mode = $wf['mode'];
        $this->domains = $wf['domains'];
        $this->disableIncognito = (bool) $wf['disable_incognito'];
        $this->disableDoh = (bool) $wf['disable_doh'];
        $this->forceSafeSearch = (bool) $wf['force_safe_search'];
        $this->suspendOtherBrowsers = (bool) $wf['suspend_other_browsers'];
    }

    public function getTitle(): string | Htmlable
    {
        return 'Filter situs web';
    }

    public function getSubheading(): string | Htmlable | null
    {
        return 'Blokir atau whitelist domain di Google Chrome HP anak tanpa VPN.';
    }

    public function getBreadcrumbs(): array
    {
        return [
            DeviceResource::getUrl('view', ['record' => $this->record]) => '← ' . $this->record->name,
        ];
    }

    public static function normalizeDomain(string $raw): ?string
    {
        $d = strtolower(trim($raw));
        if ($d === '') {
            return null;
        }
        $d = preg_replace('#^https?://#', '', $d);
        $d = explode('/', $d)[0];
        $d = explode('?', $d)[0];
        $d = explode('#', $d)[0];
        $d = preg_replace('/^\*\./', '', $d);
        $d = rtrim($d, '.');

        if ($d === '' || str_contains($d, ' ') || ! str_contains($d, '.')) {
            return null;
        }

        return $d;
    }

    public function addDomain(): void
    {
        $domain = self::normalizeDomain($this->newDomain);
        if ($domain === null) {
            $this->addError('newDomain', 'Masukkan domain valid, misalnya tiktok.com.');
            return;
        }
        if (! in_array($domain, $this->domains, true)) {
            $this->domains[] = $domain;
        }
        $this->newDomain = '';
    }

    public function importBulkDomains(): void
    {
        $lines = preg_split('/[\r\n,;]+/', $this->bulkDomains) ?: [];
        foreach ($lines as $line) {
            $d = self::normalizeDomain($line);
            if ($d !== null && ! in_array($d, $this->domains, true)) {
                $this->domains[] = $d;
            }
        }
        $this->bulkDomains = '';
    }

    public function addEssentialDomains(): void
    {
        foreach (['google.com', 'classroom.google.com', 'wikipedia.org', 'kemdikbud.go.id'] as $d) {
            if (! in_array($d, $this->domains, true)) {
                $this->domains[] = $d;
            }
        }
    }

    public function removeDomain(string $domain): void
    {
        $this->domains = array_values(array_filter(
            $this->domains,
            fn (string $d): bool => $d !== $domain,
        ));
    }

    public function previewChromePolicy(): array
    {
        if ($this->mode === 'off') {
            return [];
        }

        $policy = [];
        if ($this->mode === 'block') {
            $policy['URLBlocklist'] = array_values($this->domains);
        } elseif ($this->mode === 'allow') {
            $policy['URLBlocklist'] = ['*'];
            $policy['URLAllowlist'] = array_values($this->domains);
        }

        if ($this->disableIncognito) {
            $policy['IncognitoModeAvailability'] = 1;
        }
        if ($this->disableDoh) {
            $policy['DnsOverHttpsMode'] = 'off';
        }
        if ($this->forceSafeSearch) {
            $policy['ForceGoogleSafeSearch'] = true;
        }

        return $policy;
    }

    public function saveWebFilter(FcmService $fcm): void
    {
        $mode = in_array($this->mode, ['off', 'block', 'allow'], true) ? $this->mode : 'off';
        $cleanDomains = [];
        foreach ($this->domains as $d) {
            $norm = self::normalizeDomain($d);
            if ($norm !== null && ! in_array($norm, $cleanDomains, true)) {
                $cleanDomains[] = $norm;
            }
        }
        $this->domains = $cleanDomains;

        $this->record->bumpDesiredState([
            'web_filter' => [
                'mode' => $mode,
                'domains' => $cleanDomains,
                'disable_incognito' => $this->disableIncognito,
                'disable_doh' => $this->disableDoh,
                'force_safe_search' => $this->forceSafeSearch,
                'suspend_other_browsers' => $this->suspendOtherBrowsers,
            ],
        ]);

        $sent = $fcm->syncRules($this->record);
        DeviceActions::notifyDelivery('Filter situs web disimpan', $sent, $fcm);
    }
}
