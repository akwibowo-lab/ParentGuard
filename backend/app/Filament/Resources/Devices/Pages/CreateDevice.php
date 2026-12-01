<?php

namespace App\Filament\Resources\Devices\Pages;

use App\Filament\Resources\Devices\DeviceResource;
use Filament\Notifications\Notification;
use Filament\Resources\Pages\CreateRecord;
use Illuminate\Support\Facades\Auth;
use Illuminate\Support\Str;

class CreateDevice extends CreateRecord
{
    protected static string $resource = DeviceResource::class;

    protected function mutateFormDataBeforeCreate(array $data): array
    {
        $data['user_id'] = Auth::id();
        $data['token_hash'] = hash('sha256', 'pending_' . Str::random(48));
        $data['locked_packages'] = $data['locked_packages'] ?? [];
        return $data;
    }

    protected function getRedirectUrl(): string
    {
        return DeviceResource::getUrl('pair', ['record' => $this->record]);
    }

    protected function afterCreate(): void
    {
        Notification::make()
            ->title('Perangkat berhasil didaftarkan')
            ->body('Pindai kode QR pada halaman ini dari HP anak untuk menghubungkan perangkat.')
            ->success()
            ->send();
    }
}
