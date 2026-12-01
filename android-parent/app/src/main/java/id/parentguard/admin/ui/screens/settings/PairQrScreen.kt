package id.parentguard.admin.ui.screens.settings

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import id.parentguard.admin.data.api.ApiClient
import id.parentguard.admin.data.local.SecurePrefs
import id.parentguard.admin.data.model.PairingCodeResponse
import id.parentguard.admin.ui.components.PgCard
import id.parentguard.admin.ui.components.PgErrorState
import id.parentguard.admin.ui.components.PgHeaderIconButton
import id.parentguard.admin.ui.components.PgLoadingState
import id.parentguard.admin.ui.components.PgPageHeader
import id.parentguard.admin.ui.components.PgPrimaryButton
import id.parentguard.admin.ui.theme.PgRadius
import id.parentguard.admin.ui.theme.PgTheme
import kotlinx.coroutines.launch

@Composable
fun PairQrScreen(
    prefs: SecurePrefs,
    deviceId: Long,
    onBack: () -> Unit,
    onSessionExpired: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val c = PgTheme.colors
    var pairing by remember { mutableStateOf<PairingCodeResponse?>(null) }
    var loading by remember { mutableStateOf(true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    fun generateCode() {
        loading = true
        errorMsg = null
        scope.launch {
            try {
                val res = ApiClient.create(prefs).generatePairingCode(deviceId)
                if (res.code() == 401) {
                    onSessionExpired()
                    return@launch
                }
                if (res.isSuccessful && res.body() != null) {
                    pairing = res.body()
                } else {
                    errorMsg = "Gagal membuat kode pairing (HTTP ${res.code()})."
                }
            } catch (e: Exception) {
                errorMsg = e.localizedMessage ?: "Periksa koneksi internet Anda."
            } finally {
                loading = false
            }
        }
    }

    LaunchedEffect(deviceId) { generateCode() }

    Column(modifier = Modifier.fillMaxSize()) {
        PgPageHeader(
            title = "Hubungkan HP Anak",
            subtitle = "Kode QR pairing sekali pakai",
            onBack = onBack,
            actions = {
                PgHeaderIconButton(
                    icon = Icons.Rounded.Refresh,
                    contentDescription = "Buat kode QR baru",
                    enabled = !loading,
                    onClick = { generateCode() },
                )
            },
        )

        when {
            loading -> PgLoadingState("Membuat kode QR pairing...")
            errorMsg != null -> PgErrorState(errorMsg!!, onRetry = { generateCode() })
            pairing != null -> {
                val qrBitmap = remember(pairing!!.qrPayload) {
                    renderQrBitmap(pairing!!.qrPayload, 512)
                }

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    PgCard {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = "Pindai QR dari Aplikasi ParentGuard di HP Anak",
                                style = MaterialTheme.typography.titleMedium,
                                color = c.text,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "Kode berlaku 10 menit dan hanya dapat dipakai satu kali.",
                                style = MaterialTheme.typography.bodySmall,
                                color = c.textMuted,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(Modifier.height(20.dp))

                            Box(
                                modifier = Modifier
                                    .clip(PgRadius.buttonShape)
                                    .background(Color.White)
                                    .padding(14.dp),
                            ) {
                                Image(
                                    bitmap = qrBitmap.asImageBitmap(),
                                    contentDescription = "Kode QR Pairing ParentGuard",
                                    modifier = Modifier.size(220.dp),
                                )
                            }

                            Spacer(Modifier.height(16.dp))
                            Text(
                                text = pairing!!.formattedCode,
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.5.sp,
                                ),
                                color = c.text,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Atau ketik kode di atas secara manual di HP anak.",
                                style = MaterialTheme.typography.bodySmall,
                                color = c.textMuted,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }

                    PgPrimaryButton(
                        text = "Buat Kode QR Baru",
                        onClick = { generateCode() },
                    )
                }
            }
        }
    }
}

private fun renderQrBitmap(content: String, sizePx: Int): Bitmap {
    val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx)
    val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.RGB_565)
    for (x in 0 until sizePx) {
        for (y in 0 until sizePx) {
            bmp.setPixel(x, y, if (matrix[x, y]) AndroidColor.BLACK else AndroidColor.WHITE)
        }
    }
    return bmp
}
