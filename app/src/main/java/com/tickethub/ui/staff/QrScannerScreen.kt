package com.tickethub.ui.staff

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview as CameraPreviewUseCase
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.tickethub.R
import com.tickethub.TicketHubApplication
import com.tickethub.domain.model.TicketValidation
import com.tickethub.ui.auth.UiText
import com.tickethub.ui.auth.asString
import com.tickethub.ui.events.formatEventDate
import com.tickethub.ui.theme.TicketHubTheme
import java.time.Instant
import java.util.concurrent.Executors

private val GrantedGreen = Color(0xFF1B5E20)
private val DeniedRed = Color(0xFFB71C1C)

@Composable
fun QrScannerScreen(
    eventId: Long,
    eventTitle: String,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val app = context.applicationContext as TicketHubApplication
    val viewModel = viewModel {
        QrScannerViewModel(eventId, eventTitle, app.container.ticketRepository)
    }

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasCameraPermission = granted
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    QrScannerContent(
        state = viewModel.state,
        hasCameraPermission = hasCameraPermission,
        onRequestPermission = { permissionLauncher.launch(Manifest.permission.CAMERA) },
        onQrDetected = viewModel::onQrDetected,
        onToggleManualInput = viewModel::onToggleManualInput,
        onManualTokenChange = viewModel::onManualTokenChange,
        onSubmitManualToken = viewModel::onSubmitManualToken,
        onScanNext = viewModel::onScanNext,
        onBack = onBack,
    )
}

@Composable
private fun QrScannerContent(
    state: QrScannerUiState,
    hasCameraPermission: Boolean,
    onRequestPermission: () -> Unit,
    onQrDetected: (String) -> Unit,
    onToggleManualInput: () -> Unit,
    onManualTokenChange: (String) -> Unit,
    onSubmitManualToken: () -> Unit,
    onScanNext: () -> Unit,
    onBack: () -> Unit,
) {
    when (val outcome = state.outcome) {
        is ScanOutcome.Granted -> GrantedResultView(
            eventTitle = state.eventTitle,
            validation = outcome.validation,
            onScanNext = onScanNext,
            onBack = onBack,
        )
        is ScanOutcome.Denied -> DeniedResultView(
            eventTitle = state.eventTitle,
            outcome = outcome,
            onScanOther = onScanNext,
            onBack = onBack,
        )
        ScanOutcome.Scanning, ScanOutcome.Validating -> ScannerView(
            state = state,
            validating = outcome is ScanOutcome.Validating,
            hasCameraPermission = hasCameraPermission,
            onRequestPermission = onRequestPermission,
            onQrDetected = onQrDetected,
            onToggleManualInput = onToggleManualInput,
            onManualTokenChange = onManualTokenChange,
            onSubmitManualToken = onSubmitManualToken,
            onBack = onBack,
        )
    }
}

@Composable
private fun ScannerView(
    state: QrScannerUiState,
    validating: Boolean,
    hasCameraPermission: Boolean,
    onRequestPermission: () -> Unit,
    onQrDetected: (String) -> Unit,
    onToggleManualInput: () -> Unit,
    onManualTokenChange: (String) -> Unit,
    onSubmitManualToken: () -> Unit,
    onBack: () -> Unit,
) {
    var cameraFailed by remember { mutableStateOf(false) }

    Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
        Column(Modifier.fillMaxSize().padding(innerPadding)) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TextButton(onClick = onBack) { Text("← ${stringResource(R.string.action_back)}") }
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.scanner_title), style = MaterialTheme.typography.titleLarge)
                    Text(state.eventTitle, style = MaterialTheme.typography.bodySmall)
                }
            }

            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                when {
                    hasCameraPermission && !cameraFailed -> {
                        CameraQrPreview(
                            onQrDetected = onQrDetected,
                            onCameraError = { cameraFailed = true },
                            modifier = Modifier.fillMaxSize(),
                        )
                        Surface(
                            color = Color.Black.copy(alpha = 0.6f),
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth(),
                        ) {
                            Text(
                                stringResource(if (validating) R.string.scanner_validating else R.string.scanner_hint),
                                color = Color.White,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(12.dp),
                            )
                        }
                    }
                    cameraFailed -> {
                        Text(
                            stringResource(R.string.scanner_camera_error),
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(24.dp),
                        )
                    }
                    else -> {
                        Column(
                            Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(stringResource(R.string.scanner_permission_needed), textAlign = TextAlign.Center)
                            Button(onClick = onRequestPermission) {
                                Text(stringResource(R.string.scanner_grant_permission))
                            }
                        }
                    }
                }

                if (validating) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.45f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                }
            }

            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TextButton(onClick = onToggleManualInput, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                    Text(
                        stringResource(
                            if (state.manualInputOpen || !hasCameraPermission || cameraFailed) {
                                R.string.scanner_manual_hide
                            } else {
                                R.string.scanner_manual_toggle
                            },
                        ),
                    )
                }
                if (state.manualInputOpen || !hasCameraPermission || cameraFailed) {
                    OutlinedTextField(
                        value = state.manualToken,
                        onValueChange = onManualTokenChange,
                        label = { Text(stringResource(R.string.scanner_manual_label)) },
                        singleLine = true,
                        enabled = !validating,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(
                        onClick = onSubmitManualToken,
                        enabled = !validating && state.manualToken.isNotBlank(),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(R.string.scanner_manual_submit))
                    }
                }
            }
        }
    }
}

@Composable
private fun CameraQrPreview(
    onQrDetected: (String) -> Unit,
    onCameraError: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember { PreviewView(context) }
    val executor = remember { Executors.newSingleThreadExecutor() }
    val analyzer = remember { QrCodeAnalyzer(onQrDetected) }

    DisposableEffect(lifecycleOwner) {
        var disposed = false
        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        val listener = Runnable {
            if (disposed) return@Runnable
            try {
                val cameraProvider = cameraProviderFuture.get()
                val preview = CameraPreviewUseCase.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }
                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                    .also { it.setAnalyzer(executor, analyzer) }

                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    analysis,
                )
            } catch (_: Exception) {
                onCameraError()
            }
        }
        cameraProviderFuture.addListener(listener, ContextCompat.getMainExecutor(context))

        onDispose {
            disposed = true
            runCatching {
                if (cameraProviderFuture.isDone) {
                    cameraProviderFuture.get().unbindAll()
                }
            }
            analyzer.close()
            executor.shutdown()
        }
    }

    AndroidView(factory = { previewView }, modifier = modifier)
}

@OptIn(ExperimentalGetImage::class)
private class QrCodeAnalyzer(
    private val onQrDetected: (String) -> Unit,
) : ImageAnalysis.Analyzer {
    private val scanner = BarcodeScanning.getClient(
        BarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
            .build(),
    )

    override fun analyze(imageProxy: ImageProxy) {
        val mediaImage = imageProxy.image
        if (mediaImage == null) {
            imageProxy.close()
            return
        }
        val image = InputImage.fromMediaImage(mediaImage, imageProxy.imageInfo.rotationDegrees)
        scanner.process(image)
            .addOnSuccessListener { barcodes ->
                val value = barcodes.firstOrNull { !it.rawValue.isNullOrBlank() }?.rawValue
                if (value != null) {
                    onQrDetected(value)
                }
            }
            .addOnCompleteListener {
                imageProxy.close()
            }
    }

    fun close() {
        scanner.close()
    }
}

@Composable
private fun GrantedResultView(
    eventTitle: String,
    validation: TicketValidation,
    onScanNext: () -> Unit,
    onBack: () -> Unit,
) {
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = GrantedGreen,
    ) { innerPadding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                stringResource(R.string.scanner_access_granted),
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                textAlign = TextAlign.Center,
            )
            Text(
                eventTitle,
                style = MaterialTheme.typography.titleMedium,
                color = Color.White.copy(alpha = 0.9f),
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 8.dp, bottom = 16.dp),
            )
            Text(
                stringResource(R.string.scanner_zone, validation.zoneName),
                style = MaterialTheme.typography.titleLarge,
                color = Color.White,
            )
            val seatText = if (validation.rowLabel != null && validation.seatNumber != null) {
                stringResource(R.string.ticket_seat_format, validation.rowLabel, validation.seatNumber)
            } else {
                stringResource(R.string.ticket_general_admission)
            }
            Text(seatText, style = MaterialTheme.typography.titleMedium, color = Color.White)
            Text(
                stringResource(R.string.scanner_used_at, formatEventDate(validation.usedAt)),
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.9f),
                modifier = Modifier.padding(top = 8.dp),
            )
            Button(
                onClick = onScanNext,
                colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = GrantedGreen),
                modifier = Modifier.fillMaxWidth().padding(top = 28.dp),
            ) {
                Text(stringResource(R.string.scanner_scan_next), fontWeight = FontWeight.Bold)
            }
            TextButton(onClick = onBack, modifier = Modifier.padding(top = 8.dp)) {
                Text(stringResource(R.string.action_back), color = Color.White)
            }
        }
    }
}

@Composable
private fun DeniedResultView(
    eventTitle: String,
    outcome: ScanOutcome.Denied,
    onScanOther: () -> Unit,
    onBack: () -> Unit,
) {
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = DeniedRed,
    ) { innerPadding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                stringResource(if (outcome.invalidTicket) R.string.scanner_ticket_invalid else R.string.scanner_access_denied),
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                textAlign = TextAlign.Center,
            )
            Text(
                eventTitle,
                style = MaterialTheme.typography.titleMedium,
                color = Color.White.copy(alpha = 0.9f),
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 8.dp, bottom = 16.dp),
            )
            Text(
                outcome.message.asString(),
                style = MaterialTheme.typography.titleMedium,
                color = Color.White,
                textAlign = TextAlign.Center,
            )
            outcome.alreadyUsedAt?.let { usedAt ->
                Text(
                    stringResource(R.string.scanner_already_used_at, formatEventDate(usedAt)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.9f),
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            Button(
                onClick = onScanOther,
                colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = DeniedRed),
                modifier = Modifier.fillMaxWidth().padding(top = 28.dp),
            ) {
                Text(stringResource(R.string.scanner_scan_other), fontWeight = FontWeight.Bold)
            }
            TextButton(onClick = onBack, modifier = Modifier.padding(top = 8.dp)) {
                Text(stringResource(R.string.action_back), color = Color.White)
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun QrScannerGrantedPreview() {
    TicketHubTheme {
        QrScannerContent(
            state = QrScannerUiState(
                eventTitle = "Noche de Rock Nacional",
                outcome = ScanOutcome.Granted(
                    TicketValidation(
                        message = "Acceso permitido",
                        ticketId = "3f1c9a6e",
                        zoneName = "VIP",
                        rowLabel = "A",
                        seatNumber = 2,
                        usedAt = Instant.parse("2026-12-05T02:05:00Z"),
                    ),
                ),
            ),
            hasCameraPermission = true,
            {}, {}, {}, {}, {}, {}, {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun QrScannerDeniedPreview() {
    TicketHubTheme {
        QrScannerContent(
            state = QrScannerUiState(
                eventTitle = "Noche de Rock Nacional",
                outcome = ScanOutcome.Denied(
                    invalidTicket = false,
                    message = UiText.Raw("Este boleto ya fue utilizado"),
                    alreadyUsedAt = Instant.parse("2026-12-05T01:45:00Z"),
                ),
            ),
            hasCameraPermission = true,
            {}, {}, {}, {}, {}, {}, {},
        )
    }
}
