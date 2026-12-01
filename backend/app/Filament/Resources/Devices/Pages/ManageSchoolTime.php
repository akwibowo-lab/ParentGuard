<?php

namespace App\Filament\Resources\Devices\Pages;

use App\Filament\Resources\Devices\DeviceActions;
use App\Filament\Resources\Devices\DeviceResource;
use App\Services\FcmService;
use Filament\Resources\Pages\Concerns\InteractsWithRecord;
use Filament\Resources\Pages\Page;
use Illuminate\Contracts\Support\Htmlable;

class ManageSchoolTime extends Page
{
    use InteractsWithRecord;

    protected static string $resource = DeviceResource::class;

    protected string $view = 'filament.resources.devices.pages.manage-school-time';

    public bool $enabled = false;
    public string $scheduleName = '';
    public string $startTime = '07:00';
    public string $endTime = '12:00';
    /** @var array<int, int> */
    public array $daysOfWeek = [1, 2, 3, 4];
    /** @var array<int, array<string, mixed>> */
    public array $schedules = [];
    public string $mode = 'full_lock';
    /** @var array<int, string> */
    public array $whitelistPackages = [];

    public function mount(int|string $record): void
    {
        $this->record = $this->resolveRecord($record);
        $st = $this->record->effectiveDesiredState()['school_time'];

        $this->enabled = (bool) $st['enabled'];
        $this->schedules = array_values($st['schedules'] ?? []);
        $this->mode = (string) $st['mode'];
        $this->whitelistPackages = array_values($st['whitelist_packages']);
    }

    public function getTitle(): string | Htmlable
    {
        return 'School Time (Jam Sekolah)';
    }

    public function getSubheading(): string | Htmlable | null
    {
        return 'Kunci perangkat selama jam sekolah dalam mode senyap tanpa suara dan getar. Bisa beberapa jadwal berbeda (mis. Senin–Kamis & Jumat).';
    }

    public function getBreadcrumbs(): array
    {
        return [
            DeviceResource::getUrl('view', ['record' => $this->record]) => '← ' . $this->record->name,
        ];
    }

    public function toggleDay(int $day): void
    {
        if ($day < 1 || $day > 7) {
            return;
        }
        if (in_array($day, $this->daysOfWeek, true)) {
            $this->daysOfWeek = array_values(array_filter($this->daysOfWeek, fn (int $d): bool => $d !== $day));
        } else {
            $this->daysOfWeek[] = $day;
            sort($this->daysOfWeek);
        }
    }

    public function addSchedule(FcmService $fcm): void
    {
        $this->validate([
            'startTime' => ['required', 'regex:/^\d{2}:\d{2}$/'],
            'endTime' => ['required', 'regex:/^\d{2}:\d{2}$/'],
            'daysOfWeek' => ['required', 'array', 'min:1'],
        ]);

        $days = array_values(array_unique(array_map('intval', $this->daysOfWeek)));
        sort($days);

        $this->schedules[] = [
            'id' => 'st_' . uniqid(),
            'name' => trim($this->scheduleName) !== '' ? trim($this->scheduleName) : 'Jadwal ' . (count($this->schedules) + 1),
            'start_time' => $this->startTime,
            'end_time' => $this->endTime,
            'days_of_week' => $days,
        ];

        $this->scheduleName = '';
        $this->persistSchoolTime($fcm, 'Jadwal School Time ditambahkan');
    }

    public function removeSchedule(string $scheduleId, FcmService $fcm): void
    {
        $this->schedules = array_values(array_filter(
            $this->schedules,
            fn (array $item): bool => (string) ($item['id'] ?? '') !== $scheduleId
        ));
        $this->persistSchoolTime($fcm, 'Jadwal School Time dihapus');
    }

    public function toggleWhitelist(string $package): void
    {
        $locked = $this->record->effectiveDesiredState()['locked_packages'];
        if (in_array($package, $locked, true)) {
            return;
        }
        if (in_array($package, $this->whitelistPackages, true)) {
            $this->whitelistPackages = array_values(array_filter(
                $this->whitelistPackages,
                fn (string $p): bool => $p !== $package
            ));
        } else {
            $this->whitelistPackages[] = $package;
        }
    }

    public function saveSchoolTime(FcmService $fcm): void
    {
        $this->validate([
            'mode' => ['required', 'in:full_lock,whitelist'],
        ]);

        if (empty($this->schedules)) {
            $this->validate([
                'startTime' => ['required', 'regex:/^\d{2}:\d{2}$/'],
                'endTime' => ['required', 'regex:/^\d{2}:\d{2}$/'],
                'daysOfWeek' => ['required', 'array', 'min:1'],
            ]);
            $days = array_values(array_unique(array_map('intval', $this->daysOfWeek)));
            sort($days);
            $this->schedules[] = [
                'id' => 'st_' . uniqid(),
                'name' => trim($this->scheduleName) !== '' ? trim($this->scheduleName) : 'Jadwal Utama',
                'start_time' => $this->startTime,
                'end_time' => $this->endTime,
                'days_of_week' => $days,
            ];
        }

        $this->persistSchoolTime($fcm, 'Pengaturan School Time disimpan');
    }

    private function persistSchoolTime(FcmService $fcm, string $toastTitle): void
    {
        $locked = $this->record->effectiveDesiredState()['locked_packages'];
        $filteredWhitelist = array_values(array_diff(
            array_unique(array_filter(array_map('strval', $this->whitelistPackages))),
            $locked
        ));
        $first = $this->schedules[0] ?? null;

        $this->record->bumpDesiredState([
            'school_time' => [
                'enabled' => $this->enabled,
                'start_time' => (string) ($first['start_time'] ?? $this->startTime),
                'end_time' => (string) ($first['end_time'] ?? $this->endTime),
                'days_of_week' => $first['days_of_week'] ?? $this->daysOfWeek,
                'schedules' => array_values($this->schedules),
                'mode' => $this->mode,
                'whitelist_packages' => $filteredWhitelist,
            ],
        ]);

        $this->whitelistPackages = $filteredWhitelist;
        $sent = $fcm->syncRules($this->record);
        DeviceActions::notifyDelivery($toastTitle, $sent, $fcm);
    }

    public function endSchoolTimeNow(FcmService $fcm): void
    {
        $sent = $fcm->endSchoolTime($this->record);
        DeviceActions::notifyDelivery('Perintah Akhiri School Time dikirim', $sent, $fcm);
    }
}
