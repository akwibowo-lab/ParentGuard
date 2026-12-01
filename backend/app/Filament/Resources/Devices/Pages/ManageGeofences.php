<?php

namespace App\Filament\Resources\Devices\Pages;

use App\Filament\Resources\Devices\DeviceResource;
use Filament\Notifications\Notification;
use Filament\Resources\Pages\Concerns\InteractsWithRecord;
use Filament\Resources\Pages\Page;
use Illuminate\Contracts\Support\Htmlable;

class ManageGeofences extends Page
{
    use InteractsWithRecord;

    protected static string $resource = DeviceResource::class;

    protected string $view = 'filament.resources.devices.pages.manage-geofences';

    public string $name = '';

    public string $latitude = '';

    public string $longitude = '';

    public int|string $radiusPreset = 200;

    public ?int $customRadius = 300;

    public function mount(int|string $record): void
    {
        $this->record = $this->resolveRecord($record);
    }

    public function getTitle(): string | Htmlable
    {
        return 'Zona aman';
    }

    public function getSubheading(): string | Htmlable | null
    {
        return 'Tentukan lokasi aman seperti rumah atau sekolah.';
    }

    public function getBreadcrumbs(): array
    {
        return [
            DeviceResource::getUrl('view', ['record' => $this->record]) => '← ' . $this->record->name,
        ];
    }

    public function selectRadiusPreset(int|string $value): void
    {
        $this->radiusPreset = $value;
    }

    public function useLatestLocation(): void
    {
        $loc = $this->record->locations()->latest('recorded_at')->first();
        if ($loc) {
            $this->latitude = (string) $loc->latitude;
            $this->longitude = (string) $loc->longitude;
            $this->dispatch('pg-geofence-coords', lat: (float) $loc->latitude, lng: (float) $loc->longitude);
        }
    }

    public function saveGeofence(): void
    {
        $radius = $this->radiusPreset === 'custom'
            ? (int) ($this->customRadius ?? 0)
            : (int) $this->radiusPreset;

        $this->validate([
            'name' => ['required', 'string', 'max:255'],
            'latitude' => ['required', 'numeric', 'between:-90,90'],
            'longitude' => ['required', 'numeric', 'between:-180,180'],
        ], [
            'name.required' => 'Nama lokasi wajib diisi.',
            'latitude.required' => 'Latitude wajib diisi.',
            'longitude.required' => 'Longitude wajib diisi.',
        ]);

        if ($radius < 50 || $radius > 10000) {
            $this->addError('customRadius', 'Radius harus antara 50 sampai 10000 meter.');

            return;
        }

        $this->record->geofences()->create([
            'name' => trim($this->name),
            'latitude' => (float) $this->latitude,
            'longitude' => (float) $this->longitude,
            'radius_meters' => $radius,
            'is_active' => true,
        ]);

        Notification::make()
            ->title('Zona aman disimpan')
            ->success()
            ->send();

        $this->name = '';
        $this->latitude = '';
        $this->longitude = '';
        $this->radiusPreset = 200;
        $this->dispatch('pg-geofence-reset');
    }

    public function deleteGeofence(int $geofenceId): void
    {
        $this->record->geofences()->whereKey($geofenceId)->delete();

        Notification::make()
            ->title('Zona aman dihapus')
            ->success()
            ->send();
    }
}
