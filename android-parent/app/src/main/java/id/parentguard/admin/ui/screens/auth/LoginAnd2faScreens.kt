package id.parentguard.admin.ui.screens.auth

import android.os.Build
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import id.parentguard.admin.R
import id.parentguard.admin.data.api.ApiClient
import id.parentguard.admin.data.local.SecurePrefs
import id.parentguard.admin.data.model.LoginRequest
import id.parentguard.admin.data.model.VerifyPinRequest
import id.parentguard.admin.data.model.VerifyTotpRequest
import id.parentguard.admin.fcm.PushTokenRegistrar
import id.parentguard.admin.ui.components.PgCard
import id.parentguard.admin.ui.components.PgGhostButton
import id.parentguard.admin.ui.components.PgInputField
import id.parentguard.admin.ui.components.PgPrimaryButton
import id.parentguard.admin.ui.theme.NewsreaderFamily
import id.parentguard.admin.ui.theme.PgTheme
import kotlinx.coroutines.launch
import org.json.JSONObject

data class Pending2faState(
    val challengeToken: String,
    val nextStep: String,
)

@Composable
fun LoginScreen(
    prefs: SecurePrefs,
    onAuthenticated: () -> Unit,
    onRequire2fa: (Pending2faState) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val c = PgTheme.colors

    var email by remember { mutableStateOf(prefs.userEmail) }
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var baseUrl by remember { mutableStateOf(prefs.baseUrl) }
    var showServerField by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(c.bg)
            .statusBarsPadding()
            .displayCutoutPadding()
            .navigationBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(12.dp))
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .background(c.accentSoft, RoundedCornerShape(22.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_parentguard_admin_logo),
                    contentDescription = "Logo ParentGuard Admin",
                    modifier = Modifier.size(44.dp),
                )
            }
            Spacer(Modifier.height(14.dp))
            Text(
                text = buildAnnotatedString {
                    withStyle(SpanStyle(color = c.text, fontWeight = FontWeight.Medium)) {
                        append("ParentGuard ")
                    }
                    withStyle(SpanStyle(color = c.brandAdminText, fontWeight = FontWeight.Medium)) {
                        append("Admin")
                    }
                },
                fontFamily = NewsreaderFamily,
                fontSize = 26.sp,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Panel orang tua",
                style = MaterialTheme.typography.bodySmall,
                color = c.textMuted,
                textAlign = TextAlign.Center,
            )

            Spacer(Modifier.height(32.dp))

            PgCard {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 24.dp),
                ) {
                    Text(
                        text = "Masuk",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = c.text,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Gunakan akun yang sama dengan panel web.",
                        style = MaterialTheme.typography.bodySmall,
                        color = c.textMuted,
                    )
                    Spacer(Modifier.height(16.dp))
                    PgInputField(
                        value = email,
                        onValueChange = { email = it; errorMsg = null },
                        label = "Email",
                        placeholder = "nama@email.com",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    )
                    Spacer(Modifier.height(14.dp))
                    PgInputField(
                        value = password,
                        onValueChange = { password = it; errorMsg = null },
                        label = "Password",
                        placeholder = "Masukkan kata sandi",
                        visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        trailingIcon = {
                            IconButton(
                                onClick = { passwordVisible = !passwordVisible },
                                modifier = Modifier.defaultMinSize(minWidth = 44.dp, minHeight = 44.dp),
                            ) {
                                Icon(
                                    imageVector = if (passwordVisible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                    contentDescription = if (passwordVisible) "Sembunyikan password" else "Tampilkan password",
                                    tint = c.textMuted,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        },
                    )

                    Spacer(Modifier.height(10.dp))
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minHeight = 44.dp)
                            .clickable { showServerField = !showServerField },
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Text(
                            text = if (showServerField) "Sembunyikan alamat server" else "Ubah alamat server API",
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                            color = c.accent,
                        )
                    }

                    if (showServerField) {
                        Spacer(Modifier.height(4.dp))
                        PgInputField(
                            value = baseUrl,
                            onValueChange = { baseUrl = it; errorMsg = null },
                            label = "Server API URL",
                            placeholder = "https://domain-anda.com/api/",
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        )
                    }

                    if (!errorMsg.isNullOrBlank()) {
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = errorMsg!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = c.dangerText,
                        )
                    }

                    Spacer(Modifier.height(18.dp))

                    PgPrimaryButton(
                        text = "Masuk",
                        loading = loading,
                        onClick = {
                            val cleanEmail = email.trim()
                            if (cleanEmail.isBlank() || password.isBlank()) {
                                errorMsg = "Email dan kata sandi wajib diisi."
                                return@PgPrimaryButton
                            }
                            if (!baseUrl.trim().startsWith("http")) {
                                errorMsg = "Alamat server harus diawali https:// atau http://."
                                return@PgPrimaryButton
                            }
                            prefs.baseUrl = baseUrl.trim()
                            loading = true
                            errorMsg = null
                            scope.launch {
                                try {
                                    val deviceName = "${Build.MANUFACTURER} ${Build.MODEL}".trim()
                                    val res = ApiClient.create(prefs).login(
                                        LoginRequest(cleanEmail, password, deviceName),
                                    )
                                    val body = res.body()
                                    if (res.isSuccessful && body != null) {
                                        if (body.status == "2fa_required" && !body.challengeToken.isNullOrBlank()) {
                                            onRequire2fa(
                                                Pending2faState(
                                                    challengeToken = body.challengeToken,
                                                    nextStep = body.nextStep ?: "verify_pin",
                                                ),
                                            )
                                        } else if (!body.token.isNullOrBlank()) {
                                            prefs.authToken = body.token
                                            prefs.userName = body.user?.name.orEmpty()
                                            prefs.userEmail = body.user?.email ?: cleanEmail
                                            PushTokenRegistrar.requestAndSync(context)
                                            onAuthenticated()
                                        } else {
                                            errorMsg = "Respon server tidak valid."
                                        }
                                    } else {
                                        errorMsg = parseApiError(res.errorBody()?.string(), "Gagal masuk. Periksa email dan kata sandi.")
                                    }
                                } catch (e: Exception) {
                                    errorMsg = "Tidak dapat terhubung ke server: ${e.localizedMessage ?: "periksa koneksi internet"}."
                                } finally {
                                    loading = false
                                }
                            }
                        },
                    )
                }
            }
        }

        Spacer(Modifier.height(24.dp))
        AuthSecurityFooter()
    }
}

@Composable
fun Verify2faScreen(
    prefs: SecurePrefs,
    initialState: Pending2faState,
    onAuthenticated: () -> Unit,
    onCancel: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val c = PgTheme.colors

    var challengeToken by remember { mutableStateOf(initialState.challengeToken) }
    var step by remember { mutableStateOf(initialState.nextStep) }
    var code by remember { mutableStateOf("") }
    var useRecovery by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(c.bg)
            .statusBarsPadding()
            .displayCutoutPadding()
            .navigationBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(12.dp))
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .background(c.accentSoft, RoundedCornerShape(22.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_parentguard_admin_logo),
                    contentDescription = "Logo ParentGuard Admin",
                    modifier = Modifier.size(44.dp),
                )
            }
            Spacer(Modifier.height(14.dp))
            Text(
                text = buildAnnotatedString {
                    withStyle(SpanStyle(color = c.text, fontWeight = FontWeight.Medium)) {
                        append("ParentGuard ")
                    }
                    withStyle(SpanStyle(color = c.brandAdminText, fontWeight = FontWeight.Medium)) {
                        append("Admin")
                    }
                },
                fontFamily = NewsreaderFamily,
                fontSize = 26.sp,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Panel orang tua",
                style = MaterialTheme.typography.bodySmall,
                color = c.textMuted,
                textAlign = TextAlign.Center,
            )

            Spacer(Modifier.height(32.dp))

            PgCard {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 24.dp),
                ) {
                    Text(
                        text = if (step == "verify_pin") "Verifikasi PIN Web" else "Verifikasi 2 langkah",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = c.text,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = when {
                            step == "verify_pin" -> "Masukkan PIN Web 7 digit akun ParentGuard Anda."
                            useRecovery -> "Masukkan salah satu kode pemulihan 8 karakter Anda."
                            else -> "Masukkan 6 digit dari aplikasi autentikator di HP kamu."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = c.textMuted,
                    )
                    Spacer(Modifier.height(18.dp))

                    if (step != "verify_pin" && !useRecovery) {
                        OtpSixDigitField(
                            value = code,
                            onValueChange = { raw ->
                                val filtered = raw.filter(Char::isDigit).take(6)
                                code = filtered
                                errorMsg = null
                            },
                        )
                    } else {
                        PgInputField(
                            value = code,
                            onValueChange = { code = it; errorMsg = null },
                            label = if (step == "verify_pin") "PIN 7 Digit" else "Kode Pemulihan",
                            placeholder = if (step == "verify_pin") "7 digit angka" else "Kode pemulihan",
                            visualTransformation = if (step == "verify_pin") PasswordVisualTransformation() else VisualTransformation.None,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = if (useRecovery) KeyboardType.Text else KeyboardType.NumberPassword,
                            ),
                        )
                    }

                    if (!errorMsg.isNullOrBlank()) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = errorMsg!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = c.dangerText,
                        )
                    }

                    Spacer(Modifier.height(18.dp))

                    PgPrimaryButton(
                        text = "Verifikasi",
                        loading = loading,
                        onClick = {
                            val trimmed = code.trim()
                            if (trimmed.isBlank()) {
                                errorMsg = "Kode verifikasi wajib diisi."
                                return@PgPrimaryButton
                            }
                            loading = true
                            errorMsg = null
                            scope.launch {
                                try {
                                    val api = ApiClient.create(prefs)
                                    val bearer = "Bearer $challengeToken"
                                    val deviceName = "${Build.MANUFACTURER} ${Build.MODEL}".trim()
                                    val res = if (step == "verify_pin") {
                                        api.verifyPin(bearer, VerifyPinRequest(trimmed, deviceName))
                                    } else {
                                        api.verifyTotp(
                                            bearer,
                                            VerifyTotpRequest(
                                                code = if (useRecovery) null else trimmed,
                                                recoveryCode = if (useRecovery) trimmed else null,
                                                deviceName = deviceName,
                                            ),
                                        )
                                    }
                                    val body = res.body()
                                    if (res.isSuccessful && body != null) {
                                        if (body.status == "2fa_required" && !body.challengeToken.isNullOrBlank()) {
                                            challengeToken = body.challengeToken
                                            step = body.nextStep ?: "verify_totp"
                                            code = ""
                                        } else if (!body.token.isNullOrBlank()) {
                                            prefs.authToken = body.token
                                            prefs.userName = body.user?.name.orEmpty()
                                            prefs.userEmail = body.user?.email.orEmpty()
                                            PushTokenRegistrar.requestAndSync(context)
                                            onAuthenticated()
                                        } else {
                                            errorMsg = "Respon verifikasi tidak valid."
                                        }
                                    } else {
                                        errorMsg = parseApiError(res.errorBody()?.string(), "Verifikasi gagal.")
                                    }
                                } catch (e: Exception) {
                                    errorMsg = "Gagal terhubung: ${e.localizedMessage ?: "periksa koneksi"}."
                                } finally {
                                    loading = false
                                }
                            }
                        },
                    )

                    if (step != "verify_pin") {
                        Spacer(Modifier.height(6.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 44.dp)
                                .clickable {
                                    useRecovery = !useRecovery
                                    code = ""
                                    errorMsg = null
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = if (useRecovery) "Gunakan kode Authenticator 6 digit" else "Pakai kode pemulihan",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                color = c.accent,
                            )
                        }
                    }

                    Spacer(Modifier.height(6.dp))
                    PgGhostButton(
                        text = "Kembali ke Login",
                        onClick = onCancel,
                    )
                }
            }
        }

        Spacer(Modifier.height(24.dp))
        AuthSecurityFooter()
    }
}

@Composable
private fun OtpSixDigitField(
    value: String,
    onValueChange: (String) -> Unit,
) {
    val c = PgTheme.colors
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
        singleLine = true,
        decorationBox = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                repeat(6) { index ->
                    val char = value.getOrNull(index)?.toString() ?: ""
                    val isFocused = index == value.length.coerceAtMost(5) && value.length < 6
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .height(56.dp),
                        shape = RoundedCornerShape(14.dp),
                        color = c.bg,
                        border = BorderStroke(1.dp, if (isFocused) c.accent else c.line),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = char,
                                fontSize = 22.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = c.text,
                            )
                        }
                    }
                }
            }
        },
    )
}

@Composable
private fun AuthSecurityFooter() {
    val c = PgTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(
            imageVector = Icons.Outlined.Lock,
            contentDescription = null,
            tint = c.textMuted,
            modifier = Modifier
                .padding(top = 1.dp)
                .size(18.dp),
        )
        Text(
            text = "Percobaan salah berulang akan mengunci akun sementara dan memicu peringatan.",
            fontSize = 12.sp,
            lineHeight = 18.sp,
            color = c.textMuted,
        )
    }
}

@Composable
fun AppLockScreen(
    prefs: SecurePrefs,
    activity: FragmentActivity,
    onUnlocked: () -> Unit,
) {
    val c = PgTheme.colors
    var pinInput by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val canUseBiometric = remember {
        prefs.biometricLockEnabled &&
            BiometricManager.from(activity).canAuthenticate(
                BiometricManager.Authenticators.BIOMETRIC_STRONG,
            ) == BiometricManager.BIOMETRIC_SUCCESS
    }

    fun triggerBiometric() {
        val executor = ContextCompat.getMainExecutor(activity)
        val prompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    onUnlocked()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    if (
                        errorCode != BiometricPrompt.ERROR_NEGATIVE_BUTTON &&
                        errorCode != BiometricPrompt.ERROR_USER_CANCELED
                    ) {
                        errorMsg = errString.toString()
                    }
                }
            },
        )
        val infoBuilder = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Buka ParentGuard Admin")
            .setSubtitle("Konfirmasi biometrik atau gunakan PIN lokal")
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)

        if (prefs.hasAppLockPin()) {
            infoBuilder.setNegativeButtonText("Gunakan PIN Lokal")
        } else {
            infoBuilder.setNegativeButtonText("Batal")
        }
        prompt.authenticate(infoBuilder.build())
    }

    LaunchedEffect(canUseBiometric) {
        if (canUseBiometric) {
            triggerBiometric()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(c.bg)
            .statusBarsPadding()
            .displayCutoutPadding()
            .navigationBarsPadding()
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .background(c.accentSoft, RoundedCornerShape(22.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_parentguard_admin_logo),
                    contentDescription = "Logo ParentGuard Admin",
                    modifier = Modifier.size(44.dp),
                )
            }
            Spacer(Modifier.height(14.dp))
            Text(
                text = "Aplikasi Terkunci",
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = c.text,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Buka kunci dengan biometrik atau PIN lokal Anda.",
                style = MaterialTheme.typography.bodySmall,
                color = c.textMuted,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(24.dp))

            PgCard {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                ) {
                    if (prefs.hasAppLockPin()) {
                        PgInputField(
                            value = pinInput,
                            onValueChange = { if (it.length <= 6) { pinInput = it; errorMsg = null } },
                            label = "PIN Lokal (6 digit)",
                            placeholder = "Masukkan 6 digit PIN",
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        )
                        Spacer(Modifier.height(14.dp))
                        PgPrimaryButton(
                            text = "Buka dengan PIN",
                            onClick = {
                                if (prefs.verifyAppLockPin(pinInput)) {
                                    onUnlocked()
                                } else {
                                    errorMsg = "PIN lokal tidak cocok."
                                    pinInput = ""
                                }
                            },
                        )
                    }

                    if (canUseBiometric) {
                        if (prefs.hasAppLockPin()) Spacer(Modifier.height(12.dp))
                        PgGhostButton(
                            text = "Gunakan Biometrik",
                            onClick = { triggerBiometric() },
                        )
                    }

                    if (!errorMsg.isNullOrBlank()) {
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = errorMsg!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = c.dangerText,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
}

private fun parseApiError(rawBody: String?, fallback: String): String {
    if (rawBody.isNullOrBlank()) return fallback
    return try {
        val obj = JSONObject(rawBody)
        obj.optString("message").takeIf { it.isNotBlank() } ?: fallback
    } catch (_: Exception) {
        fallback
    }
}
