package id.parentguard

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import com.google.mlkit.vision.barcode.BarcodeScanner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Layar pemindai QR pairing dengan CameraX + ML Kit barcode scanning (model bundel).
 * Izin kamera diminta saat layar dibuka menggunakan AuthSession.suppressLock agar sesi PIN tidak terkunci.
 */
class QrScanActivity : AppCompatActivity() {

    companion object {
        private const val TAG = "QrScanActivity"
        const val EXTRA_DEVICE_NAME = "extra_device_name"
    }

    private lateinit var previewView: PreviewView
    private lateinit var tvQrStatus: TextView
    private lateinit var pbQrLoading: ProgressBar

    private var cameraProvider: ProcessCameraProvider? = null
    private var cameraExecutor: ExecutorService? = null
    private var barcodeScanner: BarcodeScanner? = null
    private val isProcessing = AtomicBoolean(false)

    private val cameraPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        AuthSession.clearSuppression()
        AuthSession.touch()
        if (granted) {
            startCamera()
        } else {
            tvQrStatus.setText(R.string.qr_scan_permission_denied)
            Toast.makeText(this, R.string.qr_scan_permission_denied, Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        UiHelper.applySavedTheme(this)
        super.onCreate(savedInstanceState)

        AuthSession.applyRecentsAndScreenshotProtection(this)
        if (!AuthSession.enforceOrRedirect(this, expectDecoy = false)) {
            return
        }

        setContentView(R.layout.activity_qr_scan)
        UiHelper.applyEdgeToEdgeAndInsets(this)

        previewView = findViewById(R.id.previewView)
        tvQrStatus = findViewById(R.id.tvQrStatus)
        pbQrLoading = findViewById(R.id.pbQrLoading)

        findViewById<MaterialButton>(R.id.btnQrBack).setOnClickListener {
            stopCamera()
            finish()
        }
        findViewById<MaterialButton>(R.id.btnQrManualFallback).setOnClickListener {
            stopCamera()
            finish()
        }

        cameraExecutor = Executors.newSingleThreadExecutor()
        val options = BarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
            .build()
        barcodeScanner = BarcodeScanning.getClient(options)

        requestCameraOrStart()
    }

    override fun onResume() {
        super.onResume()
        if (!AuthSession.enforceOrRedirect(this, expectDecoy = false)) {
            return
        }
    }

    override fun onPause() {
        super.onPause()
        stopCamera()
    }

    override fun onStop() {
        super.onStop()
        AuthSession.onSensitiveActivityStop(this)
    }

    override fun onDestroy() {
        super.onDestroy()
        stopCamera()
        barcodeScanner?.close()
        cameraExecutor?.shutdown()
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        AuthSession.touch()
    }

    private fun requestCameraOrStart() {
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED

        if (granted) {
            startCamera()
        } else {
            AuthSession.suppressLock("qr_camera_permission", 60)
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    private fun startCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            try {
                val provider = future.get()
                cameraProvider = provider

                val preview = Preview.Builder().build().also {
                    it.setSurfaceProvider(previewView.surfaceProvider)
                }

                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()

                val executor = cameraExecutor ?: return@addListener
                analysis.setAnalyzer(executor) { imageProxy ->
                    processImageProxy(imageProxy)
                }

                provider.unbindAll()
                provider.bindToLifecycle(
                    this,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    analysis
                )
            } catch (e: Exception) {
                Log.e(TAG, "Gagal memulai kamera: ${e.message}")
                tvQrStatus.setText(R.string.qr_scan_camera_error)
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun stopCamera() {
        try {
            cameraProvider?.unbindAll()
        } catch (_: Exception) {
        }
    }

    @OptIn(ExperimentalGetImage::class)
    private fun processImageProxy(imageProxy: ImageProxy) {
        if (isProcessing.get()) {
            imageProxy.close()
            return
        }
        val mediaImage = imageProxy.image
        if (mediaImage == null) {
            imageProxy.close()
            return
        }

        val inputImage = InputImage.fromMediaImage(mediaImage, imageProxy.imageInfo.rotationDegrees)
        val scanner = barcodeScanner
        if (scanner == null) {
            imageProxy.close()
            return
        }

        scanner.process(inputImage)
            .addOnSuccessListener { barcodes ->
                val raw = barcodes.firstOrNull { !it.rawValue.isNullOrBlank() }?.rawValue
                if (!raw.isNullOrBlank() && isProcessing.compareAndSet(false, true)) {
                    runOnUiThread { handleQrScanned(raw) }
                }
            }
            .addOnCompleteListener {
                imageProxy.close()
            }
    }

    private fun handleQrScanned(raw: String) {
        when (val parsed = QrPayloadParser.parse(raw)) {
            is QrPayloadParser.Result.Invalid -> {
                tvQrStatus.text = parsed.reason
                isProcessing.set(false)
            }
            is QrPayloadParser.Result.Valid -> {
                stopCamera()
                tvQrStatus.setText(R.string.qr_scan_connecting)
                pbQrLoading.visibility = View.VISIBLE

                Thread {
                    val result = ApiClient.exchangePairingCode(
                        applicationContext,
                        parsed.code,
                        parsed.serverUrl
                    )
                    if (result.ok) {
                        ApiClient.syncFcmToken(applicationContext)
                        ApiClient.postInstalledApps(applicationContext)
                        BatteryHelper.reportBatteryStatus(applicationContext)
                        ApiClient.pollAndExecuteCommands(applicationContext)
                        ReportWorker.runNow(applicationContext)
                    }
                    runOnUiThread {
                        pbQrLoading.visibility = View.GONE
                        if (result.ok) {
                            Toast.makeText(this, result.message, Toast.LENGTH_LONG).show()
                            val data = Intent().apply {
                                putExtra(EXTRA_DEVICE_NAME, result.deviceName ?: "")
                            }
                            setResult(RESULT_OK, data)
                            finish()
                        } else {
                            tvQrStatus.text = result.message
                            isProcessing.set(false)
                            startCamera()
                        }
                    }
                }.start()
            }
        }
    }
}
