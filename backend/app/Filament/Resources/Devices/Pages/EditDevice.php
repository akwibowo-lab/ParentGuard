<?php

namespace App\Filament\Resources\Devices\Pages;

use App\Filament\Resources\Devices\DeviceActions;
use App\Filament\Resources\Devices\DeviceResource;
use App\Services\FcmService;
use Filament\Actions\DeleteAction;
use Filament\Actions\ViewAction;
use Filament\Resources\Pages\EditRecord;

class EditDevice extends EditRecord
{
    protected static string $resource = DeviceResource::class;

    protected function getHeaderActions(): array
    {
        return [
            ViewAction::make()->label('Status & Lokasi'),
            DeviceActions::lockDevice(),
            DeviceActions::locateNow(),
            DeviceActions::syncRules(),
            DeviceActions::setUsbDebugging(),
            DeviceActions::regeneratePairingToken(),
            DeviceActions::unpair(),
            DeleteAction::make(),
        ];
    }

    protected function afterSave(): void
    {
        $fcm = app(FcmService::class);
        $record = $this->record;
        $fcm->setDns($record, $record->dns_mode ?? 'opportunistic', $record->dns_host);
        $fcm->syncRules($record);
    }
}
