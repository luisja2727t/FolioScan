package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.view.ViewGroup
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.Exposure
import androidx.compose.material.icons.filled.FlashAuto
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.ShutterSpeed
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.engine.EdgeDetectionEngine
import com.example.model.DocumentQuad
import com.example.model.WorkingPage
import com.example.ui.theme.CobaltPrimary
import com.example.ui.theme.CyanTertiary
import com.example.ui.theme.SuccessGreen
import kotlinx.coroutines.delay
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@Composable
fun CameraScannerScreen(
    workingPages: List<WorkingPage>,
    isBusy: Boolean,
    isRetaking: Boolean,
    initialAutoDetect: Boolean,
    initialAutoCapture: Boolean,
    onToggleAutoDetect: (Boolean) -> Unit,
    onToggleAutoCapture: (Boolean) -> Unit,
    onPhotoCaptured: (File, DocumentQuad?, Boolean) -> Unit,
    onPickFromGallery: () -> Unit,
    onFinishScanning: () -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    if (!hasCameraPermission) {
        CameraPermissionFallback(
            onRequestPermission = { permissionLauncher.launch(Manifest.permission.CAMERA) },
            onImportGallery = onPickFromGallery,
            onClose = onClose
        )
        return
    }

    var autoDetectEnabled by remember(initialAutoDetect) { mutableStateOf(initialAutoDetect) }
    var autoCaptureEnabled by remember(initialAutoCapture) { mutableStateOf(initialAutoCapture) }
    // Default Flash OFF to avoid harsh glare / overexposure on white paper indoors!
    var flashMode by remember { mutableIntStateOf(ImageCapture.FLASH_MODE_OFF) }
    // Quick exposure compensation step: -1 (darker / prevents blown white paper), 0 (normal), +1 (brighter)
    var evPreset by remember { mutableIntStateOf(0) }

    var liveQuad by remember { mutableStateOf<DocumentQuad?>(null) }
    var frameAspectRatio by remember { mutableFloatStateOf(0.75f) } // upright width / height
    var isDocDetected by remember { mutableStateOf(false) }
    var isLandscapeDoc by remember { mutableStateOf(false) }
    var stabilityProgress by remember { mutableFloatStateOf(0f) }
    var isCapturing by remember { mutableStateOf(false) }
    var lastAutoCaptureTime by remember { mutableLongStateOf(0L) }
    var cameraError by remember { mutableStateOf<String?>(null) }
    var focusTapPoint by remember { mutableStateOf<Offset?>(null) }

    val imageCaptureRef = remember { mutableStateOf<ImageCapture?>(null) }
    val cameraRef = remember { mutableStateOf<Camera?>(null) }
    val previewViewRef = remember { mutableStateOf<PreviewView?>(null) }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }

    LaunchedEffect(focusTapPoint) {
        if (focusTapPoint != null) {
            delay(900L)
            focusTapPoint = null
        }
    }

    LaunchedEffect(evPreset, cameraRef.value) {
        val cam = cameraRef.value ?: return@LaunchedEffect
        val range = cam.cameraInfo.exposureState.exposureCompensationRange
        val idx = when (evPreset) {
            -1 -> (range.lower / 3).coerceIn(range.lower, 0)
            1 -> (range.upper / 3).coerceIn(0, range.upper)
            else -> 0
        }
        cam.cameraControl.setExposureCompensationIndex(idx)
    }

    DisposableEffect(Unit) {
        onDispose {
            analysisExecutor.shutdown()
        }
    }

    fun triggerCapture() {
        val capture = imageCaptureRef.value ?: return
        if (isCapturing || isBusy) return
        isCapturing = true
        val outFile = File(context.cacheDir, "cam_${System.currentTimeMillis()}.jpg")
        val outputOptions = ImageCapture.OutputFileOptions.Builder(outFile).build()
        val quadSnapshot = if (autoDetectEnabled && isDocDetected) liveQuad else null
        val autoModeNow = autoDetectEnabled
        capture.flashMode = flashMode
        capture.takePicture(
            outputOptions,
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                    isCapturing = false
                    stabilityProgress = 0f
                    onPhotoCaptured(outFile, quadSnapshot, autoModeNow)
                }

                override fun onError(exception: ImageCaptureException) {
                    isCapturing = false
                    cameraError = "Error al capturar: ${exception.message ?: "inténtalo de nuevo"}"
                }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Top HUD Controls
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF0E141C))
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.testTag("scanner_close_btn")
                ) {
                    Icon(Icons.Filled.Close, contentDescription = "Cerrar escáner", tint = Color.White)
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ScannerHudPill(
                        active = autoDetectEnabled,
                        icon = Icons.Filled.CropFree,
                        label = if (autoDetectEnabled) "Auto" else "Manual",
                        onClick = {
                            autoDetectEnabled = !autoDetectEnabled
                            if (!autoDetectEnabled) {
                                autoCaptureEnabled = false
                                onToggleAutoCapture(false)
                            }
                            onToggleAutoDetect(autoDetectEnabled)
                        },
                        testTag = "scanner_toggle_auto_edges"
                    )

                    ScannerHudPill(
                        active = autoCaptureEnabled && autoDetectEnabled,
                        icon = if (autoCaptureEnabled) Icons.Filled.AutoAwesome else Icons.Filled.ShutterSpeed,
                        label = if (autoCaptureEnabled) "Disparo Auto" else "Botón",
                        onClick = {
                            val next = !autoCaptureEnabled
                            autoCaptureEnabled = next
                            if (next && !autoDetectEnabled) {
                                autoDetectEnabled = true
                                onToggleAutoDetect(true)
                            }
                            onToggleAutoCapture(next)
                        },
                        testTag = "scanner_toggle_auto_capture"
                    )

                    ScannerHudPill(
                        active = evPreset != 0,
                        icon = Icons.Filled.Exposure,
                        label = when (evPreset) {
                            -1 -> "EV -"
                            1 -> "EV +"
                            else -> "EV 0"
                        },
                        onClick = {
                            evPreset = when (evPreset) {
                                0 -> -1
                                -1 -> 1
                                else -> 0
                            }
                        },
                        testTag = "scanner_ev_btn"
                    )
                }

                IconButton(
                    onClick = {
                        flashMode = when (flashMode) {
                            ImageCapture.FLASH_MODE_OFF -> ImageCapture.FLASH_MODE_ON
                            ImageCapture.FLASH_MODE_ON -> ImageCapture.FLASH_MODE_AUTO
                            else -> ImageCapture.FLASH_MODE_OFF
                        }
                    },
                    modifier = Modifier.testTag("scanner_flash_btn")
                ) {
                    val icon = when (flashMode) {
                        ImageCapture.FLASH_MODE_ON -> Icons.Filled.FlashOn
                        ImageCapture.FLASH_MODE_AUTO -> Icons.Filled.FlashAuto
                        else -> Icons.Filled.FlashOff
                    }
                    Icon(
                        icon,
                        contentDescription = "Flash",
                        tint = if (flashMode == ImageCapture.FLASH_MODE_ON) CyanTertiary else Color.White
                    )
                }
            }
        }

        // Aspect-Ratio-Matched Camera Viewfinder + Exact Aligned Edge Overlay
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(Color.Black),
            contentAlignment = Alignment.Center
        ) {
            val containerAspect = if (maxHeight.value > 0f) maxWidth.value / maxHeight.value else 0.75f
            val safeAspect = frameAspectRatio.coerceIn(0.45f, 1.8f)
            val viewfinderModifier = if (safeAspect > containerAspect) {
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(safeAspect)
            } else {
                Modifier
                    .fillMaxHeight()
                    .aspectRatio(safeAspect)
            }

            Box(
                modifier = viewfinderModifier
                    .pointerInput(Unit) {
                        detectTapGestures { tapOffset ->
                            focusTapPoint = tapOffset
                            val pv = previewViewRef.value
                            val cam = cameraRef.value
                            if (pv != null && cam != null) {
                                val point = pv.meteringPointFactory.createPoint(tapOffset.x, tapOffset.y)
                                val action = FocusMeteringAction.Builder(
                                    point,
                                    FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE
                                )
                                    .setAutoCancelDuration(4, TimeUnit.SECONDS)
                                    .build()
                                cam.cameraControl.startFocusAndMetering(action)
                            }
                        }
                    }
            ) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        val previewView = PreviewView(ctx).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            scaleType = PreviewView.ScaleType.FIT_CENTER
                        }
                        previewViewRef.value = previewView

                        val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
                        cameraProviderFuture.addListener({
                            try {
                                val cameraProvider = cameraProviderFuture.get()
                                val preview = Preview.Builder().build().also {
                                    it.surfaceProvider = previewView.surfaceProvider
                                }
                                val imageCapture = ImageCapture.Builder()
                                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                                    .setFlashMode(flashMode)
                                    .build()
                                imageCaptureRef.value = imageCapture

                                var smoothed: DocumentQuad? = null
                                var lastAnalyzedMs = 0L
                                var stableFrames = 0

                                val analysis = ImageAnalysis.Builder()
                                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                    .build()

                                analysis.setAnalyzer(analysisExecutor) { proxy ->
                                    try {
                                        val now = System.currentTimeMillis()
                                        if (now - lastAnalyzedMs >= 120L) {
                                            lastAnalyzedMs = now
                                            val rot = proxy.imageInfo.rotationDegrees
                                            val uprightAspect = if (rot == 90 || rot == 270) {
                                                proxy.height.toFloat() / proxy.width.toFloat().coerceAtLeast(1f)
                                            } else {
                                                proxy.width.toFloat() / proxy.height.toFloat().coerceAtLeast(1f)
                                            }

                                            if (autoDetectEnabled) {
                                                val result = EdgeDetectionEngine.detectFromImageProxy(proxy)
                                                if (result.detected) {
                                                    val prev = smoothed
                                                    val next = EdgeDetectionEngine.smoothQuad(prev, result.quad)
                                                    smoothed = next
                                                    val delta = if (prev != null) EdgeDetectionEngine.quadDelta(prev, next) else 1f
                                                    if (delta < 0.028f) {
                                                        stableFrames = (stableFrames + 1).coerceAtMost(9)
                                                    } else {
                                                        stableFrames = (stableFrames - 1).coerceAtLeast(0)
                                                    }
                                                    val progress = stableFrames / 9f
                                                    ContextCompat.getMainExecutor(ctx).execute {
                                                        frameAspectRatio = uprightAspect
                                                        liveQuad = next
                                                        isDocDetected = true
                                                        isLandscapeDoc = result.isLandscape
                                                        stabilityProgress = if (autoCaptureEnabled) progress else 0f
                                                        if (autoCaptureEnabled && stableFrames >= 9 &&
                                                            !isCapturing && !isBusy &&
                                                            now - lastAutoCaptureTime > 2400L
                                                        ) {
                                                            lastAutoCaptureTime = now
                                                            stableFrames = 0
                                                            triggerCapture()
                                                        }
                                                    }
                                                } else {
                                                    stableFrames = 0
                                                    smoothed = null
                                                    ContextCompat.getMainExecutor(ctx).execute {
                                                        frameAspectRatio = uprightAspect
                                                        isDocDetected = false
                                                        stabilityProgress = 0f
                                                    }
                                                }
                                            } else {
                                                ContextCompat.getMainExecutor(ctx).execute {
                                                    frameAspectRatio = uprightAspect
                                                }
                                            }
                                        }
                                    } finally {
                                        proxy.close()
                                    }
                                }

                                cameraProvider.unbindAll()
                                val cam = cameraProvider.bindToLifecycle(
                                    lifecycleOwner,
                                    CameraSelector.DEFAULT_BACK_CAMERA,
                                    preview,
                                    imageCapture,
                                    analysis
                                )
                                cameraRef.value = cam
                            } catch (e: Exception) {
                                cameraError = "No se pudo iniciar la cámara: ${e.message ?: "sin cámara disponible"}"
                            }
                        }, ContextCompat.getMainExecutor(ctx))

                        previewView
                    }
                )

                // Exact-Aligned Document Edge & Focus Overlay
                Canvas(modifier = Modifier.fillMaxSize()) {
                    if (autoDetectEnabled) {
                        val q = liveQuad
                        if (isDocDetected && q != null) {
                            val tl = Offset(q.topLeft.x * size.width, q.topLeft.y * size.height)
                            val tr = Offset(q.topRight.x * size.width, q.topRight.y * size.height)
                            val br = Offset(q.bottomRight.x * size.width, q.bottomRight.y * size.height)
                            val bl = Offset(q.bottomLeft.x * size.width, q.bottomLeft.y * size.height)

                            val path = Path().apply {
                                moveTo(tl.x, tl.y)
                                lineTo(tr.x, tr.y)
                                lineTo(br.x, br.y)
                                lineTo(bl.x, bl.y)
                                close()
                            }

                            val strokeColor = if (stabilityProgress > 0.5f) SuccessGreen else CyanTertiary
                            drawPath(path, color = strokeColor.copy(alpha = 0.16f))
                            drawPath(path, color = strokeColor, style = Stroke(width = 6f, cap = StrokeCap.Round))

                            listOf(tl, tr, br, bl).forEach { pt ->
                                drawCircle(color = Color.White, radius = 14f, center = pt)
                                drawCircle(color = strokeColor, radius = 9f, center = pt)
                            }
                        } else {
                            val padX = size.width * 0.08f
                            val padY = size.height * 0.08f
                            val arm = size.width * 0.08f
                            val guideColor = Color.White.copy(alpha = 0.45f)
                            val stroke = 5f
                            drawLine(guideColor, Offset(padX, padY), Offset(padX + arm, padY), stroke)
                            drawLine(guideColor, Offset(padX, padY), Offset(padX, padY + arm), stroke)
                            drawLine(guideColor, Offset(size.width - padX, padY), Offset(size.width - padX - arm, padY), stroke)
                            drawLine(guideColor, Offset(size.width - padX, padY), Offset(size.width - padX, padY + arm), stroke)
                            drawLine(guideColor, Offset(padX, size.height - padY), Offset(padX + arm, size.height - padY), stroke)
                            drawLine(guideColor, Offset(padX, size.height - padY), Offset(padX, size.height - padY - arm), stroke)
                            drawLine(guideColor, Offset(size.width - padX, size.height - padY), Offset(size.width - padX - arm, size.height - padY), stroke)
                            drawLine(guideColor, Offset(size.width - padX, size.height - padY), Offset(size.width - padX, size.height - padY - arm), stroke)
                        }
                    }

                    // Tap-to-focus reticle
                    focusTapPoint?.let { pt ->
                        drawCircle(
                            color = CyanTertiary,
                            radius = 44f,
                            center = pt,
                            style = Stroke(width = 3.5f)
                        )
                    }
                }
            }

            // Status Banner floating over top of viewfinder
            Surface(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 12.dp),
                shape = RoundedCornerShape(99.dp),
                color = when {
                    cameraError != null -> MaterialTheme.colorScheme.error
                    isDocDetected && autoDetectEnabled -> CobaltPrimary.copy(alpha = 0.9f)
                    else -> Color.Black.copy(alpha = 0.65f)
                }
            ) {
                val statusText = when {
                    cameraError != null -> cameraError!!
                    isRetaking -> "Repitiendo página — encuadra el documento"
                    !autoDetectEnabled -> "Modo manual · Ajustarás las esquinas al capturar"
                    isDocDetected && autoCaptureEnabled && stabilityProgress > 0.2f ->
                        "Mantén firme (${(stabilityProgress * 100).toInt()}%)…"
                    isDocDetected ->
                        "Hoja detectada · ${if (isLandscapeDoc) "Horizontal" else "Vertical"}"
                    else -> "Toca la hoja para enfocar y medir luz"
                }
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                )
            }
        }

        // Bottom Controls Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF0E141C))
                .padding(horizontal = 24.dp, vertical = 18.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onPickFromGallery)
                    .padding(8.dp)
                    .testTag("scanner_gallery_btn")
            ) {
                Icon(Icons.Filled.PhotoLibrary, contentDescription = "Importar de galería", tint = Color.White)
                Spacer(modifier = Modifier.height(4.dp))
                Text("Galería", style = MaterialTheme.typography.labelSmall, color = Color.White)
            }

            Box(
                modifier = Modifier.size(82.dp),
                contentAlignment = Alignment.Center
            ) {
                if (autoCaptureEnabled && stabilityProgress > 0f) {
                    CircularProgressIndicator(
                        progress = { stabilityProgress },
                        modifier = Modifier.size(82.dp),
                        color = SuccessGreen,
                        strokeWidth = 4.dp
                    )
                }
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .border(4.dp, Color.White, CircleShape)
                        .padding(6.dp)
                        .clip(CircleShape)
                        .background(if (isCapturing || isBusy) Color.Gray else Color.White)
                        .clickable(enabled = !isCapturing && !isBusy) { triggerCapture() }
                        .testTag("scanner_shutter_btn"),
                    contentAlignment = Alignment.Center
                ) {
                    if (isCapturing || isBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(28.dp),
                            color = CobaltPrimary,
                            strokeWidth = 3.dp
                        )
                    }
                }
            }

            AnimatedVisibility(visible = workingPages.isNotEmpty()) {
                val lastPage = workingPages.lastOrNull()
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = CobaltPrimary,
                    modifier = Modifier
                        .clickable(onClick = onFinishScanning)
                        .testTag("scanner_review_batch_btn")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (lastPage != null) {
                            val req = remember(lastPage.processedImagePath, lastPage.version) {
                                ImageRequest.Builder(context)
                                    .data(File(lastPage.processedImagePath))
                                    .memoryCacheKey("cam_thumb_${lastPage.id}_${lastPage.version}")
                                    .build()
                            }
                            AsyncImage(
                                model = req,
                                contentDescription = "Última página escaneada",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(width = 30.dp, height = 38.dp)
                                    .clip(RoundedCornerShape(6.dp))
                            )
                        }
                        Column {
                            Text(
                                text = "${workingPages.size}",
                                style = MaterialTheme.typography.titleSmall,
                                color = Color.White,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Editar",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.9f)
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = "Ir al editor",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
            if (workingPages.isEmpty()) {
                Spacer(modifier = Modifier.width(64.dp))
            }
        }
    }
}

@Composable
private fun ScannerHudPill(
    active: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
    testTag: String
) {
    Surface(
        shape = RoundedCornerShape(99.dp),
        color = if (active) CobaltPrimary else Color.White.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, if (active) CyanTertiary else Color.White.copy(alpha = 0.22f)),
        modifier = Modifier
            .clip(RoundedCornerShape(99.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
            Text(label, style = MaterialTheme.typography.labelSmall, color = Color.White)
        }
    }
}

@Composable
private fun CameraPermissionFallback(
    onRequestPermission: () -> Unit,
    onImportGallery: () -> Unit,
    onClose: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(76.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.CameraAlt,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(38.dp)
                )
            }
            Spacer(modifier = Modifier.height(20.dp))
            Text(
                text = "Permiso de cámara necesario",
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "FolioScan utiliza la cámara únicamente para detectar bordes y escanear tus documentos en local. También puedes importar fotos directamente desde la galería sin permisos.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(24.dp))
            Button(
                onClick = onRequestPermission,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("scanner_grant_permission_btn")
            ) {
                Text("Permitir acceso a cámara")
            }
            Spacer(modifier = Modifier.height(10.dp))
            OutlinedButton(
                onClick = onImportGallery,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Filled.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Importar desde galería")
            }
            Spacer(modifier = Modifier.height(10.dp))
            OutlinedButton(onClick = onClose, modifier = Modifier.fillMaxWidth()) {
                Text("Volver")
            }
        }
    }
}
