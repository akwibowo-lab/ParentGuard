<?php

namespace App\Filament\Resources\Devices;

use App\Filament\Resources\Devices\Pages\CreateDevice;
use App\Filament\Resources\Devices\Pages\DeviceAdvancedSettings;
use App\Filament\Resources\Devices\Pages\DeviceChat;
use App\Filament\Resources\Devices\Pages\ListDevices;
use App\Filament\Resources\Devices\Pages\ManageDowntimes;
use App\Filament\Resources\Devices\Pages\ManageGeofences;
use App\Filament\Resources\Devices\Pages\ManageLockedApps;
use App\Filament\Resources\Devices\Pages\ManageSchoolTime;
use App\Filament\Resources\Devices\Pages\ManageTimeLimits;
use App\Filament\Resources\Devices\Pages\ManageWebFilter;
use App\Filament\Resources\Devices\Pages\PairDevice;
use App\Filament\Resources\Devices\Pages\ViewDevice;
use App\Filament\Resources\Devices\Schemas\DeviceForm;
use App\Filament\Resources\Devices\Schemas\DeviceInfolist;
use App\Filament\Resources\Devices\Tables\DevicesTable;
use App\Models\Device;
use App\Models\Message;
use BackedEnum;
use Filament\Resources\Resource;
use Filament\Schemas\Schema;
use Filament\Support\Icons\Heroicon;
use Filament\Tables\Table;
use Illuminate\Database\Eloquent\Builder;
use Illuminate\Support\Facades\Auth;

class DeviceResource extends Resource
{
    protected static ?string $model = Device::class;

    protected static string|BackedEnum|null $navigationIcon = Heroicon::OutlinedDevicePhoneMobile;
    protected static ?string $navigationLabel = 'HP Anak';
    protected static ?int $navigationSort = 2;
    protected static ?string $modelLabel = 'Perangkat Anak';
    protected static ?string $pluralModelLabel = 'Daftar HP Anak';

    public static function getEloquentQuery(): Builder
    {
        return parent::getEloquentQuery()
            ->accessibleBy(Auth::id())
            ->withCount([
                'messages as unread_chat_count' => fn (Builder $q) => $q
                    ->where('sender', 'child')
                    ->where('created_at', '>=', now()->subDays(30))
                    ->whereNull('read_at'),
            ]);
    }

    public static function getTotalUnreadChatCount(): int
    {
        $user = Auth::user();
        if (! $user) {
            return 0;
        }

        $deviceIds = $user->accessibleDevices()->pluck('id');
        if ($deviceIds->isEmpty()) {
            return 0;
        }

        return Message::query()
            ->whereIn('device_id', $deviceIds)
            ->where('sender', 'child')
            ->where('created_at', '>=', now()->subDays(30))
            ->whereNull('read_at')
            ->count();
    }

    public static function getNavigationBadge(): ?string
    {
        $unread = static::getTotalUnreadChatCount();
        if ($unread > 0) {
            return $unread . ' pesan';
        }

        $count = Auth::user()?->accessibleDevices()->count();

        return $count ? (string) $count : null;
    }

    public static function getNavigationBadgeColor(): string|array|null
    {
        return static::getTotalUnreadChatCount() > 0 ? 'danger' : 'gray';
    }

    public static function getNavigationBadgeTooltip(): ?string
    {
        $unread = static::getTotalUnreadChatCount();

        return $unread > 0 ? "{$unread} pesan anak belum dibaca" : 'Jumlah perangkat anak terpantau';
    }

    public static function form(Schema $schema): Schema
    {
        return DeviceForm::configure($schema);
    }

    public static function infolist(Schema $schema): Schema
    {
        return DeviceInfolist::configure($schema);
    }

    public static function table(Table $table): Table
    {
        return DevicesTable::configure($table);
    }

    public static function getRelations(): array
    {
        return [
            //
        ];
    }

    public static function getPages(): array
    {
        return [
            'index' => ListDevices::route('/'),
            'create' => CreateDevice::route('/create'),
            'view' => ViewDevice::route('/{record}'),
            'chat' => DeviceChat::route('/{record}/chat'),
            'pair' => PairDevice::route('/{record}/pair'),
            'time-limits' => ManageTimeLimits::route('/{record}/time-limits'),
            'downtimes' => ManageDowntimes::route('/{record}/downtimes'),
            'school-time' => ManageSchoolTime::route('/{record}/school-time'),
            'locked-apps' => ManageLockedApps::route('/{record}/locked-apps'),
            'web-filter' => ManageWebFilter::route('/{record}/web-filter'),
            'geofences' => ManageGeofences::route('/{record}/geofences'),
            'advanced' => DeviceAdvancedSettings::route('/{record}/advanced'),
        ];
    }
}
