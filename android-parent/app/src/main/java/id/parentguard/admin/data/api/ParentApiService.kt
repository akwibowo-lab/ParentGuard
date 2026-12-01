package id.parentguard.admin.data.api

import id.parentguard.admin.data.model.AdminAppReleaseResponse
import id.parentguard.admin.data.model.AuthResponse
import id.parentguard.admin.data.model.BonusTimeRequest
import id.parentguard.admin.data.model.BonusTimeResponse
import id.parentguard.admin.data.model.ChatMessagesResponse
import id.parentguard.admin.data.model.CheckAllUpdatesResponse
import id.parentguard.admin.data.model.CommandRequest
import id.parentguard.admin.data.model.CommandResponse
import id.parentguard.admin.data.model.CreateDeviceRequest
import id.parentguard.admin.data.model.CreateDeviceResponse
import id.parentguard.admin.data.model.DeviceAlertDto
import id.parentguard.admin.data.model.DeviceAppsResponse
import id.parentguard.admin.data.model.DeviceDetailResponse
import id.parentguard.admin.data.model.DeviceSummary
import id.parentguard.admin.data.model.DnsConfigResponse
import id.parentguard.admin.data.model.DowntimeDto
import id.parentguard.admin.data.model.FrpConfigDto
import id.parentguard.admin.data.model.FrpResponse
import id.parentguard.admin.data.model.GeofenceDto
import id.parentguard.admin.data.model.LocationPointDto
import id.parentguard.admin.data.model.LoginRequest
import id.parentguard.admin.data.model.LogoutRequest
import id.parentguard.admin.data.model.MarkAlertsReadResponse
import id.parentguard.admin.data.model.MarkChatReadRequest
import id.parentguard.admin.data.model.MeResponse
import id.parentguard.admin.data.model.OtaStatusResponse
import id.parentguard.admin.data.model.PairingCodeResponse
import id.parentguard.admin.data.model.ParentAuditLogDto
import id.parentguard.admin.data.model.PushTokenRequest
import id.parentguard.admin.data.model.RespondTimeRequest
import id.parentguard.admin.data.model.RespondTimeResponse
import id.parentguard.admin.data.model.SchoolTimeResponse
import id.parentguard.admin.data.model.SendChatMessageRequest
import id.parentguard.admin.data.model.SendChatMessageResponse
import id.parentguard.admin.data.model.SetAppPolicyRequest
import id.parentguard.admin.data.model.SetAppPolicyResponse
import id.parentguard.admin.data.model.SetDnsRequest
import id.parentguard.admin.data.model.StoreDowntimeRequest
import id.parentguard.admin.data.model.StoreGeofenceRequest
import id.parentguard.admin.data.model.TimeExtensionDecisionResponse
import id.parentguard.admin.data.model.TimeExtensionRequestDto
import id.parentguard.admin.data.model.UninstallAppResponse
import id.parentguard.admin.data.model.UpdateDowntimeRequest
import id.parentguard.admin.data.model.UpdateGeofenceRequest
import id.parentguard.admin.data.model.UpdateSchoolTimeRequest
import id.parentguard.admin.data.model.VerifyPinRequest
import id.parentguard.admin.data.model.VerifyTotpRequest
import id.parentguard.admin.data.model.WebFilterConfigDto
import id.parentguard.admin.data.model.WebFilterResponse
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query

interface ParentApiService {
    @POST("parent/auth/login")
    suspend fun login(@Body body: LoginRequest): Response<AuthResponse>

    @POST("parent/auth/verify-pin")
    suspend fun verifyPin(
        @Header("Authorization") bearer: String,
        @Body body: VerifyPinRequest,
    ): Response<AuthResponse>

    @POST("parent/auth/verify-totp")
    suspend fun verifyTotp(
        @Header("Authorization") bearer: String,
        @Body body: VerifyTotpRequest,
    ): Response<AuthResponse>

    @GET("parent/auth/me")
    suspend fun me(): Response<MeResponse>

    @POST("parent/auth/logout")
    suspend fun logout(@Body body: LogoutRequest): Response<Map<String, Any>>

    @POST("parent/push-tokens")
    suspend fun registerPushToken(@Body body: PushTokenRequest): Response<Map<String, Any>>

    @GET("parent/devices")
    suspend fun listDevices(): Response<List<DeviceSummary>>

    @GET("parent/devices/{id}")
    suspend fun getDevice(@Path("id") deviceId: Long): Response<DeviceDetailResponse>

    @POST("parent/devices/{id}/command")
    suspend fun sendCommand(
        @Path("id") deviceId: Long,
        @Body body: CommandRequest,
    ): Response<CommandResponse>

    @GET("parent/devices/{id}/alerts")
    suspend fun getAlerts(@Path("id") deviceId: Long): Response<List<DeviceAlertDto>>

    @POST("parent/devices/{id}/alerts/read-all")
    suspend fun markAllAlertsRead(@Path("id") deviceId: Long): Response<MarkAlertsReadResponse>

    @GET("parent/devices/{id}/audit-logs")
    suspend fun getAuditLogs(@Path("id") deviceId: Long): Response<List<ParentAuditLogDto>>

    @GET("parent/time-extension-requests")
    suspend fun allTimeExtensions(
        @Query("status") status: String? = null,
    ): Response<List<TimeExtensionRequestDto>>

    @POST("parent/devices/{deviceId}/time-extension-requests/{requestId}/approve")
    suspend fun approveTimeExtension(
        @Path("deviceId") deviceId: Long,
        @Path("requestId") requestId: Long,
    ): Response<TimeExtensionDecisionResponse>

    @POST("parent/devices/{deviceId}/time-extension-requests/{requestId}/reject")
    suspend fun rejectTimeExtension(
        @Path("deviceId") deviceId: Long,
        @Path("requestId") requestId: Long,
    ): Response<TimeExtensionDecisionResponse>

    @POST("parent/devices/{id}/bonus-time")
    suspend fun grantBonusTime(
        @Path("id") deviceId: Long,
        @Body body: BonusTimeRequest,
    ): Response<BonusTimeResponse>

    @GET("parent/devices/{id}/locations")
    suspend fun getLocations(
        @Path("id") deviceId: Long,
        @Query("hours") hours: Int? = 24,
        @Query("limit") limit: Int = 100,
    ): Response<List<LocationPointDto>>

    @GET("parent/devices/{id}/geofences")
    suspend fun getGeofences(@Path("id") deviceId: Long): Response<List<GeofenceDto>>

    @POST("parent/devices/{id}/geofences")
    suspend fun storeGeofence(
        @Path("id") deviceId: Long,
        @Body body: StoreGeofenceRequest,
    ): Response<GeofenceDto>

    @PATCH("parent/devices/{id}/geofences/{geofenceId}")
    suspend fun updateGeofence(
        @Path("id") deviceId: Long,
        @Path("geofenceId") geofenceId: Long,
        @Body body: UpdateGeofenceRequest,
    ): Response<GeofenceDto>

    @DELETE("parent/devices/{id}/geofences/{geofenceId}")
    suspend fun deleteGeofence(
        @Path("id") deviceId: Long,
        @Path("geofenceId") geofenceId: Long,
    ): Response<Map<String, Any>>

    @GET("parent/devices/{id}/apps")
    suspend fun getApps(@Path("id") deviceId: Long): Response<DeviceAppsResponse>

    @PUT("parent/devices/{id}/apps/{package}/policy")
    suspend fun setAppPolicy(
        @Path("id") deviceId: Long,
        @Path("package") packageName: String,
        @Body body: SetAppPolicyRequest,
    ): Response<SetAppPolicyResponse>

    @POST("parent/devices/{id}/apps/{package}/uninstall")
    suspend fun uninstallApp(
        @Path("id") deviceId: Long,
        @Path("package") packageName: String,
    ): Response<UninstallAppResponse>

    @POST("parent/devices")
    suspend fun createDevice(@Body body: CreateDeviceRequest): Response<CreateDeviceResponse>

    @DELETE("parent/devices/{id}")
    suspend fun deleteDevice(@Path("id") deviceId: Long): Response<Map<String, Any>>

    @POST("parent/devices/{id}/unpair")
    suspend fun unpairDevice(@Path("id") deviceId: Long): Response<Map<String, Any>>

    @POST("parent/devices/{id}/pairing-code")
    suspend fun generatePairingCode(@Path("id") deviceId: Long): Response<PairingCodeResponse>

    @GET("parent/devices/{id}/downtimes")
    suspend fun getDowntimes(@Path("id") deviceId: Long): Response<List<DowntimeDto>>

    @POST("parent/devices/{id}/downtimes")
    suspend fun storeDowntime(
        @Path("id") deviceId: Long,
        @Body body: StoreDowntimeRequest,
    ): Response<DowntimeDto>

    @PATCH("parent/devices/{id}/downtimes/{downtimeId}")
    suspend fun updateDowntime(
        @Path("id") deviceId: Long,
        @Path("downtimeId") downtimeId: Long,
        @Body body: UpdateDowntimeRequest,
    ): Response<DowntimeDto>

    @DELETE("parent/devices/{id}/downtimes/{downtimeId}")
    suspend fun deleteDowntime(
        @Path("id") deviceId: Long,
        @Path("downtimeId") downtimeId: Long,
    ): Response<Map<String, Any>>

    @GET("parent/devices/{id}/school-time")
    suspend fun getSchoolTime(@Path("id") deviceId: Long): Response<SchoolTimeResponse>

    @PUT("parent/devices/{id}/school-time")
    suspend fun updateSchoolTime(
        @Path("id") deviceId: Long,
        @Body body: UpdateSchoolTimeRequest,
    ): Response<SchoolTimeResponse>

    @POST("parent/devices/{id}/school-time/end-now")
    suspend fun endSchoolTimeNow(@Path("id") deviceId: Long): Response<CommandResponse>

    @GET("parent/devices/{id}/web-filter")
    suspend fun getWebFilter(@Path("id") deviceId: Long): Response<WebFilterResponse>

    @PUT("parent/devices/{id}/web-filter")
    suspend fun updateWebFilter(
        @Path("id") deviceId: Long,
        @Body body: WebFilterConfigDto,
    ): Response<WebFilterResponse>

    @GET("parent/devices/{id}/dns")
    suspend fun getDns(@Path("id") deviceId: Long): Response<DnsConfigResponse>

    @POST("parent/devices/{id}/dns")
    suspend fun setDns(
        @Path("id") deviceId: Long,
        @Body body: SetDnsRequest,
    ): Response<DnsConfigResponse>

    @GET("parent/devices/{id}/frp")
    suspend fun getFrp(@Path("id") deviceId: Long): Response<FrpResponse>

    @PUT("parent/devices/{id}/frp")
    suspend fun updateFrp(
        @Path("id") deviceId: Long,
        @Body body: FrpConfigDto,
    ): Response<FrpResponse>

    @GET("parent/ota/status")
    suspend fun getOtaStatus(): Response<OtaStatusResponse>

    @POST("parent/ota/check-all")
    suspend fun checkAllUpdates(): Response<CheckAllUpdatesResponse>

    @GET("parent/app/latest")
    suspend fun getLatestAdminRelease(): Response<AdminAppReleaseResponse>

    @GET("parent/devices/{id}/messages")
    suspend fun getChatMessages(
        @Path("id") deviceId: Long,
        @Query("since_id") sinceId: Long = 0L,
        @Query("limit") limit: Int = 50,
    ): Response<ChatMessagesResponse>

    @POST("parent/devices/{id}/messages")
    suspend fun sendChatMessage(
        @Path("id") deviceId: Long,
        @Body body: SendChatMessageRequest,
    ): Response<SendChatMessageResponse>

    @POST("parent/devices/{id}/messages/read")
    suspend fun markChatRead(
        @Path("id") deviceId: Long,
        @Body body: MarkChatReadRequest,
    ): Response<Map<String, Any>>

    @POST("parent/devices/{id}/messages/{messageId}/respond-time")
    suspend fun respondTimeRequest(
        @Path("id") deviceId: Long,
        @Path("messageId") messageId: Long,
        @Body body: RespondTimeRequest,
    ): Response<RespondTimeResponse>
}
