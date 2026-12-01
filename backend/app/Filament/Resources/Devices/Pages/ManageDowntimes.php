<?php

namespace App\Filament\Resources\Devices\Pages;

use App\Filament\Resources\Devices\DeviceActions;
use App\Filament\Resources\Devices\DeviceResource;
use App\Services\FcmService;
use Filament\Resources\Pages\Concerns\InteractsWithRecord;
use Filament\Resources\Pages\Page;
use Illuminate\Contracts\Support\Htmlable;

class ManageDowntimes extends Page
{
    use InteractsWithRecord;

    protected static string $resource = DeviceResource::class;

    protected string $view = 'filament.resources.devices.pages.manage-downtimes';

    public string $name = '';

    public string $startTime = '21:00';

    public string $endTime = '06:00';

    /** @var array<int, int> */
    public array $selectedDays = [1, 2, 3, 4, 5, 6, 7];

    public string $blockedPackagesInput = '';

    public function mount(int|string $record): void
    {
        $this->record = $this->resolveRecord($record);
    }

    public function getTitle(): string | Htmlable
    {
        return 'Jadwal istirahat & belajar';
    }

    public function getSubheading(): string | Htmlable | null
    {
        return 'Atur jam penguncian otomatis. Bisa lebih dari satu jadwal per hari.';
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

        if (in_array($day, $this->selectedDays, true)) {
            $this->selectedDays = array_values(array_filter(
                $this->selectedDays,
                fn (int $d): bool => $d !== $day,
            ));
        } else {
            $this->selectedDays[] = $day;
            sort($this->selectedDays);
        }
    }

    public function applyDayPreset(string $preset): void
    {
        $this->selectedDays = match ($preset) {
            'weekdays' => [1, 2, 3, 4, 5],
            'weekends' => [6, 7],
            default => [1, 2, 3, 4, 5, 6, 7],
        };
    }

    public function saveDowntime(FcmService $fcm): void
    {
        $this->validate([
            'name' => ['required', 'string', 'max:255'],
            'startTime' => ['required', 'regex:/^\d{2}:\d{2}$/'],
            'endTime' => ['required', 'regex:/^\d{2}:\d{2}$/'],
            'selectedDays' => ['required', 'array', 'min:1'],
        ], [
            'name.required' => 'Nama jadwal wajib diisi.',
            'selectedDays.required' => 'Pilih minimal satu hari.',
            'selectedDays.min' => 'Pilih minimal satu hari.',
        ]);

        $days = array_values(array_unique(array_map('intval', $this->selectedDays)));
        sort($days);

        $pkgs = array_values(array_filter(array_map('trim', explode(',', $this->blockedPackagesInput))));

        $this->record->downtimes()->create([
            'name' => trim($this->name),
            'start_time' => $this->startTime,
            'end_time' => $this->endTime,
            'days_of_week' => $days,
            'blocked_packages' => $pkgs,
            'is_active' => true,
        ]);

        $sent = $fcm->syncRules($this->record);
        DeviceActions::notifyDelivery('Jadwal istirahat disimpan', $sent, $fcm);

        $this->name = '';
        $this->blockedPackagesInput = '';
    }

    public function deleteDowntime(int $downtimeId, FcmService $fcm): void
    {
        $this->record->downtimes()->whereKey($downtimeId)->delete();
        $sent = $fcm->syncRules($this->record);
        DeviceActions::notifyDelivery('Jadwal istirahat dihapus', $sent, $fcm);
    }

    /**
     * @param  array<int, int>|null  $days
     */
    public static function formatDaysLabel(?array $days): string
    {
        $days = array_values(array_unique(array_map('intval', $days ?? [])));
        sort($days);

        if (empty($days) || $days === [1, 2, 3, 4, 5, 6, 7]) {
            return 'Setiap hari';
        }
        if ($days === [1, 2, 3, 4, 5]) {
            return 'Senin–Jumat';
        }
        if ($days === [6, 7]) {
            return 'Sabtu–Minggu';
        }

        $names = [
            1 => 'Senin',
            2 => 'Selasa',
            3 => 'Rabu',
            4 => 'Kamis',
            5 => 'Jumat',
            6 => 'Sabtu',
            7 => 'Minggu',
        ];

        return implode(', ', array_map(fn (int $d): string => $names[$d] ?? (string) $d, $days));
    }
}
