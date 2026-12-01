package id.parentguard.admin.data.model

import com.google.gson.annotations.SerializedName

data class LoginRequest(
    val email: String,
    val password: String,
    @SerializedName("device_name") val deviceName: String,
)

data class VerifyPinRequest(
    val pin: String,
    @SerializedName("device_name") val deviceName: String,
)

data class VerifyTotpRequest(
    val code: String? = null,
    @SerializedName("recovery_code") val recoveryCode: String? = null,
    @SerializedName("device_name") val deviceName: String,
)

data class LogoutRequest(
    @SerializedName("fcm_token") val fcmToken: String? = null,
)

data class PushTokenRequest(
    @SerializedName("fcm_token") val fcmToken: String,
    @SerializedName("device_name") val deviceName: String? = null,
    @SerializedName("app_version") val appVersion: String? = null,
)

data class UserProfile(
    val id: Long,
    val name: String,
    val email: String,
    val timezone: String? = null,
    val locale: String? = null,
    @SerializedName("has_web_pin") val hasWebPin: Boolean = false,
    @SerializedName("totp_enabled") val totpEnabled: Boolean = false,
)

data class AuthResponse(
    val status: String,
    val token: String? = null,
    @SerializedName("challenge_token") val challengeToken: String? = null,
    @SerializedName("next_step") val nextStep: String? = null,
    @SerializedName("requires_pin") val requiresPin: Boolean = false,
    @SerializedName("requires_totp") val requiresTotp: Boolean = false,
    val user: UserProfile? = null,
)

data class MeResponse(
    val user: UserProfile,
)

data class FcmStatus(
    val active: Boolean = false,
    val label: String = "",
    val detail: String = "",
)

data class DeviceSummary(
    val id: Long,
    val name: String,
    @SerializedName("battery_level") val batteryLevel: Int? = null,
    @SerializedName("is_charging") val isCharging: Boolean = false,
    @SerializedName("network_type") val networkType: String? = null,
    @SerializedName("network_detail") val networkDetail: String? = null,
    @SerializedName("network_label") val networkLabel: String? = null,
    @SerializedName("last_seen_at") val lastSeenAt: String? = null,
    @SerializedName("unpaired_at") val unpairedAt: String? = null,
    @SerializedName("desired_version") val desiredVersion: Int = 0,
    @SerializedName("applied_version") val appliedVersion: Int = 0,
    @SerializedName("in_sync") val inSync: Boolean = true,
    @SerializedName("device_locked") val deviceLocked: Boolean = false,
    @SerializedName("pending_extensions_count") val pendingExtensionsCount: Int = 0,
    @SerializedName("recent_alerts_count") val recentAlertsCount: Int = 0,
    @SerializedName("unread_chat_count") val unreadChatCount: Int = 0,
    @SerializedName("fcm_status") val fcmStatus: FcmStatus? = null,
)

data class DeviceCounts(
    @SerializedName("time_limits_active") val timeLimitsActive: Int = 0,
    @SerializedName("downtimes_active") val downtimesActive: Int = 0,
    @SerializedName("locked_packages") val lockedPackages: Int = 0,
    @SerializedName("geofences_active") val geofencesActive: Int = 0,
    @SerializedName("alerts_7d") val alerts7d: Int = 0,
    @SerializedName("pending_extensions") val pendingExtensions: Int = 0,
    @SerializedName("unread_chat") val unreadChat: Int = 0,
)

data class DesiredStateDto(
    @SerializedName("device_locked") val deviceLocked: Boolean = false,
    @SerializedName("locked_packages") val lockedPackages: List<String> = emptyList(),
)

data class PermissionHealthDto(
    @SerializedName("device_owner") val deviceOwner: Boolean = false,
    @SerializedName("usage_stats") val usageStats: Boolean = false,
    val location: Boolean = false,
    @SerializedName("battery_optimization") val batteryOptimization: Boolean = false,
    @SerializedName("always_on_vpn") val alwaysOnVpn: Boolean = false,
) {
    val coreHealthyCount: Int
        get() = listOf(deviceOwner, usageStats, location, batteryOptimization).count { it }

    val allCoreHealthy: Boolean
        get() = coreHealthyCount == 4
}

data class DeviceDetailDto(
    val id: Long,
    val name: String,
    @SerializedName("battery_level") val batteryLevel: Int? = null,
    @SerializedName("is_charging") val isCharging: Boolean = false,
    @SerializedName("network_label") val networkLabel: String? = null,
    @SerializedName("last_seen_at") val lastSeenAt: String? = null,
    @SerializedName("unpaired_at") val unpairedAt: String? = null,
    @SerializedName("dns_mode") val dnsMode: String? = null,
    @SerializedName("dns_host") val dnsHost: String? = null,
    @SerializedName("desired_version") val desiredVersion: Int = 0,
    @SerializedName("applied_version") val appliedVersion: Int = 0,
    @SerializedName("in_sync") val inSync: Boolean = true,
    @SerializedName("fcm_status") val fcmStatus: FcmStatus? = null,
    @SerializedName("desired_state") val desiredState: DesiredStateDto? = null,
    @SerializedName("permission_health") val permissionHealth: PermissionHealthDto? = null,
    @SerializedName("permission_health_updated_at") val permissionHealthUpdatedAt: String? = null,
    @SerializedName("bonus_minutes_today") val bonusMinutesToday: Int = 0,
    @SerializedName("bonus_date") val bonusDate: String? = null,
)

data class BonusTimeRequest(
    val minutes: Int,
)

data class BonusTimeResponse(
    val status: String = "",
    @SerializedName("bonus_minutes_today") val bonusMinutesToday: Int = 0,
    @SerializedName("bonus_date") val bonusDate: String? = null,
    val sent: Boolean = false,
    @SerializedName("delivery_channel") val deliveryChannel: String? = null,
)

data class ParentAuditLogDto(
    val id: Long,
    val action: String,
    val summary: String,
    @SerializedName("user_id") val userId: Long? = null,
    @SerializedName("user_name") val userName: String = "Orang tua",
    @SerializedName("user_email") val userEmail: String? = null,
    @SerializedName("created_at") val createdAt: String? = null,
)

data class LocationPointDto(
    val id: Long = 0,
    val latitude: Double,
    val longitude: Double,
    val accuracy: Double? = null,
    val provider: String? = null,
    @SerializedName("recorded_at") val recordedAt: String? = null,
)

data class DeviceCommandDto(
    val id: Long,
    val command: String,
    val status: String? = null,
    @SerializedName("dispatched_via_fcm") val dispatchedViaFcm: Boolean = false,
    @SerializedName("error_message") val errorMessage: String? = null,
    @SerializedName("created_at") val createdAt: String? = null,
    @SerializedName("executed_at") val executedAt: String? = null,
)

data class TimeExtensionRequestDto(
    val id: Long,
    @SerializedName("device_id") val deviceId: Long,
    @SerializedName("package_name") val packageName: String,
    @SerializedName("app_name") val appName: String? = null,
    @SerializedName("requested_minutes") val requestedMinutes: Int = 15,
    val status: String = "pending",
    @SerializedName("created_at") val createdAt: String? = null,
    val device: DeviceRefDto? = null,
)

data class DeviceRefDto(
    val id: Long,
    val name: String,
)

data class DeviceDetailResponse(
    val device: DeviceDetailDto,
    val counts: DeviceCounts,
    @SerializedName("latest_location") val latestLocation: LocationPointDto? = null,
    @SerializedName("recent_commands") val recentCommands: List<DeviceCommandDto> = emptyList(),
    @SerializedName("pending_extensions") val pendingExtensions: List<TimeExtensionRequestDto> = emptyList(),
)

data class CommandRequest(
    val cmd: String,
    val `package`: String? = null,
    val locked: Boolean? = null,
)

data class CommandResponse(
    val sent: Boolean = false,
    @SerializedName("delivery_channel") val deliveryChannel: String? = null,
    val reason: String? = null,
)

data class TimeExtensionDecisionResponse(
    val status: String,
    @SerializedName("new_daily_limit_minutes") val newDailyLimitMinutes: Int? = null,
    val sent: Boolean = false,
    @SerializedName("delivery_channel") val deliveryChannel: String? = null,
)

data class DeviceAlertDto(
    val id: Long,
    val type: String,
    val message: String,
    @SerializedName("read_at") val readAt: String? = null,
    @SerializedName("created_at") val createdAt: String? = null,
)

data class MarkAlertsReadResponse(
    val marked: Int = 0,
)

data class GeofenceDto(
    val id: Long,
    @SerializedName("device_id") val deviceId: Long = 0,
    val name: String,
    val latitude: Double,
    val longitude: Double,
    @SerializedName("radius_meters") val radiusMeters: Int = 200,
    @SerializedName("is_active") val isActive: Boolean = true,
)

data class StoreGeofenceRequest(
    val name: String,
    val latitude: Double,
    val longitude: Double,
    @SerializedName("radius_meters") val radiusMeters: Int,
    @SerializedName("is_active") val isActive: Boolean = true,
)

data class UpdateGeofenceRequest(
    val name: String? = null,
    @SerializedName("radius_meters") val radiusMeters: Int? = null,
    @SerializedName("is_active") val isActive: Boolean? = null,
)

data class InstalledAppPolicyDto(
    @SerializedName("package") val packageName: String,
    val name: String,
    @SerializedName("is_system") val isSystem: Boolean = false,
    val status: String = "free", // free | limit | blocked
    @SerializedName("daily_limit_minutes") val dailyLimitMinutes: Int? = null,
    @SerializedName("weekend_limit_minutes") val weekendLimitMinutes: Int? = null,
    @SerializedName("used_seconds_today") val usedSecondsToday: Int = 0,
    @SerializedName("paused_by_block") val pausedByBlock: Boolean = false,
)

data class DeviceAppsResponse(
    val apps: List<InstalledAppPolicyDto> = emptyList(),
)

data class SetAppPolicyRequest(
    val status: String,
    @SerializedName("daily_limit_minutes") val dailyLimitMinutes: Int? = null,
    @SerializedName("weekend_limit_minutes") val weekendLimitMinutes: Int? = null,
)

data class SetAppPolicyResponse(
    @SerializedName("package") val packageName: String = "",
    val sent: Boolean = false,
    @SerializedName("delivery_channel") val deliveryChannel: String? = null,
)

data class UninstallAppResponse(
    val status: String = "",
    val sent: Boolean = false,
    @SerializedName("delivery_channel") val deliveryChannel: String? = null,
)

data class CreateDeviceRequest(
    val name: String,
)

data class CreateDeviceResponse(
    val id: Long,
    val name: String,
)

data class PairingCodeResponse(
    @SerializedName("device_id") val deviceId: Long,
    @SerializedName("formatted_code") val formattedCode: String,
    @SerializedName("qr_payload") val qrPayload: String,
    @SerializedName("expires_at") val expiresAt: String,
)

data class DowntimeDto(
    val id: Long,
    val name: String,
    @SerializedName("start_time") val startTime: String,
    @SerializedName("end_time") val endTime: String,
    @SerializedName("days_of_week") val daysOfWeek: List<Int> = listOf(1, 2, 3, 4, 5, 6, 7),
    @SerializedName("blocked_packages") val blockedPackages: List<String> = emptyList(),
    @SerializedName("is_active") val isActive: Boolean = true,
)

data class StoreDowntimeRequest(
    val name: String,
    @SerializedName("start_time") val startTime: String,
    @SerializedName("end_time") val endTime: String,
    @SerializedName("days_of_week") val daysOfWeek: List<Int>,
    @SerializedName("is_active") val isActive: Boolean = true,
)

data class UpdateDowntimeRequest(
    @SerializedName("is_active") val isActive: Boolean? = null,
)

data class SchoolTimeScheduleDto(
    val id: String? = null,
    val name: String,
    @SerializedName("start_time") val startTime: String,
    @SerializedName("end_time") val endTime: String,
    @SerializedName("days_of_week") val daysOfWeek: List<Int>,
)

data class SchoolTimeConfigDto(
    val enabled: Boolean = false,
    val mode: String = "full_lock",
    val schedules: List<SchoolTimeScheduleDto> = emptyList(),
    @SerializedName("whitelist_packages") val whitelistPackages: List<String> = emptyList(),
)

data class SchoolTimeResponse(
    @SerializedName("school_time") val schoolTime: SchoolTimeConfigDto,
    @SerializedName("active_now") val activeNow: Boolean = false,
    val sent: Boolean = false,
)

data class UpdateSchoolTimeRequest(
    val enabled: Boolean,
    val mode: String,
    val schedules: List<SchoolTimeScheduleDto>,
    @SerializedName("whitelist_packages") val whitelistPackages: List<String>,
)

data class WebFilterConfigDto(
    val mode: String = "off", // off | block | allow
    val domains: List<String> = emptyList(),
    @SerializedName("disable_incognito") val disableIncognito: Boolean = true,
    @SerializedName("disable_doh") val disableDoh: Boolean = true,
    @SerializedName("force_safe_search") val forceSafeSearch: Boolean = false,
    @SerializedName("suspend_other_browsers") val suspendOtherBrowsers: Boolean = false,
)

data class WebFilterResponse(
    @SerializedName("web_filter") val webFilter: WebFilterConfigDto,
    val sent: Boolean = false,
)

data class DnsConfigResponse(
    @SerializedName("dns_mode") val dnsMode: String = "opportunistic",
    @SerializedName("dns_host") val dnsHost: String? = null,
    val sent: Boolean = false,
)

data class SetDnsRequest(
    val preset: String,
    @SerializedName("dns_host") val dnsHost: String? = null,
)

data class FrpConfigDto(
    val enabled: Boolean = false,
    val accounts: List<String> = emptyList(),
)

data class FrpResponse(
    val frp: FrpConfigDto,
    val sent: Boolean = false,
)

data class AppReleaseDto(
    val id: Long,
    @SerializedName("version_code") val versionCode: Int,
    @SerializedName("version_name") val versionName: String,
    val channel: String = "stable",
    val mandatory: Boolean = false,
    val notes: String? = null,
    @SerializedName("created_at") val createdAt: String? = null,
)

data class OtaDeviceDto(
    val id: Long,
    val name: String,
    @SerializedName("app_version_code") val appVersionCode: Int? = null,
    @SerializedName("app_version_name") val appVersionName: String? = null,
    @SerializedName("ota_status") val otaStatus: String? = null,
    @SerializedName("ota_message") val otaMessage: String? = null,
    @SerializedName("ota_updated_at") val otaUpdatedAt: String? = null,
)

data class OtaStatusResponse(
    @SerializedName("latest_release") val latestRelease: AppReleaseDto? = null,
    val devices: List<OtaDeviceDto> = emptyList(),
)

data class CheckAllUpdatesResponse(
    val status: String = "",
    @SerializedName("total_devices") val totalDevices: Int = 0,
    val dispatched: Int = 0,
)

data class ChatMessageMetaDto(
    @SerializedName("package") val packageName: String? = null,
    @SerializedName("app_name") val appName: String? = null,
    @SerializedName("minutes") val minutes: Int? = null,
    @SerializedName("status") val status: String? = null,
    @SerializedName("daily_limit_minutes") val dailyLimitMinutes: Int? = null,
    @SerializedName("remaining_minutes") val remainingMinutes: Int? = null,
)

data class ChatMessageDto(
    val id: Long,
    @SerializedName("device_id") val deviceId: Long = 0L,
    val sender: String,
    val type: String = "text",
    val body: String,
    val meta: ChatMessageMetaDto? = null,
    @SerializedName("client_uuid") val clientUuid: String = "",
    @SerializedName("delivered_at") val deliveredAt: String? = null,
    @SerializedName("read_at") val readAt: String? = null,
    @SerializedName("created_at") val createdAt: String? = null,
)

data class ChatMessagesResponse(
    val messages: List<ChatMessageDto> = emptyList(),
    @SerializedName("unread_count") val unreadCount: Int = 0,
)

data class SendChatMessageRequest(
    val body: String,
    @SerializedName("client_uuid") val clientUuid: String,
)

data class SendChatMessageResponse(
    val message: ChatMessageDto,
)

data class MarkChatReadRequest(
    @SerializedName("up_to_id") val upToId: Long? = null,
)

data class RespondTimeRequest(
    val action: String,
)

data class RespondTimeResponse(
    @SerializedName("request_message") val requestMessage: ChatMessageDto,
    @SerializedName("reply_message") val replyMessage: ChatMessageDto,
)

data class AdminAppReleaseResponse(
    val available: Boolean = false,
    val id: Long = 0L,
    @SerializedName("version_code") val versionCode: Int = 0,
    @SerializedName("version_name") val versionName: String? = null,
    val sha256: String? = null,
    val size: Long = 0L,
    val channel: String? = null,
    val mandatory: Boolean = false,
    val notes: String? = null,
    @SerializedName("download_url") val downloadUrl: String? = null,
)
