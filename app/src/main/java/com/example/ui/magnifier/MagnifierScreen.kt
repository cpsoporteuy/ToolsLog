package com.example.ui.magnifier

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.ColorMatrix as AndroidColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.RenderEffect
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Exposure
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.ui.components.InstrumentCard
import com.example.ui.components.StatusPill
import com.example.ui.components.ToolsLogTopBar
import com.example.utils.GalleryUtils
import com.example.utils.ImageUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

private enum class MagFilter(val labelRes: Int) {
    NORMAL(R.string.mag_filter_normal),
    HIGH_CONTRAST(R.string.mag_filter_contrast),
    INVERT(R.string.mag_filter_invert),
    AMBER(R.string.mag_filter_amber)
}

private fun filterMatrixValues(filter: MagFilter): FloatArray {
    return when (filter) {
        MagFilter.NORMAL -> floatArrayOf(
            1f, 0f, 0f, 0f, 0f,
            0f, 1f, 0f, 0f, 0f,
            0f, 0f, 1f, 0f, 0f,
            0f, 0f, 0f, 1f, 0f
        )
        // High-contrast luminance boost for crisp text legibility in low light
        MagFilter.HIGH_CONTRAST -> floatArrayOf(
            0.9f, 1.75f, 0.35f, 0f, -190f,
            0.9f, 1.75f, 0.35f, 0f, -190f,
            0.9f, 1.75f, 0.35f, 0f, -190f,
            0f, 0f, 0f, 1f, 0f
        )
        MagFilter.INVERT -> floatArrayOf(
            -1f, 0f, 0f, 0f, 255f,
            0f, -1f, 0f, 0f, 255f,
            0f, 0f, -1f, 0f, 255f,
            0f, 0f, 0f, 1f, 0f
        )
        // High-contrast amber night reading filter
        MagFilter.AMBER -> floatArrayOf(
            0.95f, 1.4f, 0.3f, 0f, -95f,
            0.55f, 0.8f, 0.15f, 0f, -75f,
            0.05f, 0.08f, 0.02f, 0f, -20f,
            0f, 0f, 0f, 1f, 0f
        )
    }
}

@Composable
fun MagnifierScreen(
    historyCount: Int,
    onOpenHistory: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var cameraAvailable by remember { mutableStateOf(true) }
    var cameraError by remember { mutableStateOf<String?>(null) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
    }

    var cameraRef by remember { mutableStateOf<Camera?>(null) }
    var imageCaptureRef by remember { mutableStateOf<ImageCapture?>(null) }
    var previewViewRef by remember { mutableStateOf<PreviewView?>(null) }
    var isSavingPhoto by remember { mutableStateOf(false) }

    var zoomRatio by remember { mutableFloatStateOf(1f) }
    var minZoom by remember { mutableFloatStateOf(1f) }
    var maxZoom by remember { mutableFloatStateOf(8f) }
    var hasTorch by remember { mutableStateOf(false) }
    var torchOn by remember { mutableStateOf(false) }

    var exposureIndex by remember { mutableIntStateOf(0) }
    var exposureRange by remember { mutableStateOf(0..0) }
    var showExposureSlider by remember { mutableStateOf(false) }

    var activeFilter by remember { mutableStateOf(MagFilter.NORMAL) }
    var nightMode by remember { mutableStateOf(false) }
    var previousFilterBeforeNight by remember { mutableStateOf(MagFilter.NORMAL) }
    var autoTorchByNight by remember { mutableStateOf(false) }

    var frozenBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var frozenZoom by remember { mutableFloatStateOf(1f) }
    var frozenOffset by remember { mutableStateOf(Offset.Zero) }
    var focusTapOffset by remember { mutableStateOf<Offset?>(null) }

    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val bmp = withContext(Dispatchers.IO) {
                    ImageUtils.decodeOrientedBitmap(context, uri, maxDim = 2000)
                }
                if (bmp != null) {
                    frozenBitmap = bmp
                    frozenZoom = 1f
                    frozenOffset = Offset.Zero
                }
            }
        }
    }

    val savedMsg = stringResource(R.string.gallery_photo_saved)
    val errorMsg = stringResource(R.string.gallery_photo_error)
    val storagePermMsg = stringResource(R.string.gallery_permission_required)

    fun performSaveToGallery() {
        if (isSavingPhoto) return
        val filterMatrix = if (activeFilter == MagFilter.NORMAL) null else filterMatrixValues(activeFilter)
        val snapFrozen = frozenBitmap
        if (snapFrozen != null) {
            isSavingPhoto = true
            scope.launch {
                val res = withContext(Dispatchers.IO) {
                    GalleryUtils.saveBitmapToGallery(
                        context = context,
                        bitmap = snapFrozen,
                        colorMatrixValues = filterMatrix,
                        prefix = "ToolsLog_Lupa"
                    )
                }
                isSavingPhoto = false
                if (res.isSuccess) {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onShowMessage(savedMsg)
                } else {
                    onShowMessage(errorMsg)
                }
            }
            return
        }

        val capture = imageCaptureRef
        if (capture != null) {
            isSavingPhoto = true
            val tempFile = File(context.cacheDir, "lupa_capture_${System.currentTimeMillis()}.jpg")
            val outputOptions = ImageCapture.OutputFileOptions.Builder(tempFile).build()
            capture.takePicture(
                outputOptions,
                ContextCompat.getMainExecutor(context),
                object : ImageCapture.OnImageSavedCallback {
                    override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                        scope.launch {
                            val res = withContext(Dispatchers.IO) {
                                try {
                                    GalleryUtils.saveImageFileToGallery(
                                        context = context,
                                        sourceFile = tempFile,
                                        colorMatrixValues = filterMatrix,
                                        prefix = "ToolsLog_Lupa"
                                    )
                                } finally {
                                    tempFile.delete()
                                }
                            }
                            isSavingPhoto = false
                            if (res.isSuccess) {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onShowMessage(savedMsg)
                            } else {
                                onShowMessage(errorMsg)
                            }
                        }
                    }

                    override fun onError(exception: ImageCaptureException) {
                        tempFile.delete()
                        val fallback = previewViewRef?.bitmap
                        if (fallback != null) {
                            scope.launch {
                                val res = withContext(Dispatchers.IO) {
                                    GalleryUtils.saveBitmapToGallery(
                                        context = context,
                                        bitmap = fallback,
                                        colorMatrixValues = filterMatrix,
                                        prefix = "ToolsLog_Lupa"
                                    )
                                }
                                isSavingPhoto = false
                                onShowMessage(if (res.isSuccess) savedMsg else errorMsg)
                            }
                        } else {
                            isSavingPhoto = false
                            onShowMessage(errorMsg)
                        }
                    }
                }
            )
            return
        }

        val previewSnap = previewViewRef?.bitmap
        if (previewSnap != null) {
            isSavingPhoto = true
            scope.launch {
                val res = withContext(Dispatchers.IO) {
                    GalleryUtils.saveBitmapToGallery(
                        context = context,
                        bitmap = previewSnap,
                        colorMatrixValues = filterMatrix,
                        prefix = "ToolsLog_Lupa"
                    )
                }
                isSavingPhoto = false
                onShowMessage(if (res.isSuccess) savedMsg else errorMsg)
            }
        } else {
            onShowMessage(errorMsg)
        }
    }

    val legacyStoragePermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) performSaveToGallery()
        else onShowMessage(storagePermMsg)
    }

    fun requestSavePhoto() {
        if (GalleryUtils.hasLegacyStoragePermission(context)) {
            performSaveToGallery()
        } else {
            legacyStoragePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
    }

    fun toggleNightMode(enable: Boolean) {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        nightMode = enable
        if (enable) {
            previousFilterBeforeNight = activeFilter
            activeFilter = MagFilter.HIGH_CONTRAST
            if (hasTorch && !torchOn) {
                torchOn = true
                autoTorchByNight = true
                cameraRef?.cameraControl?.enableTorch(true)
            }
            // Gently bump exposure in dark scenes when supported
            if (exposureRange.last > 0 && exposureIndex == 0) {
                val targetEv = (exposureRange.last / 3).coerceAtLeast(1)
                exposureIndex = targetEv
                cameraRef?.cameraControl?.setExposureCompensationIndex(targetEv)
            }
        } else {
            activeFilter = previousFilterBeforeNight
            if (autoTorchByNight && torchOn) {
                torchOn = false
                autoTorchByNight = false
                cameraRef?.cameraControl?.enableTorch(false)
            }
            if (exposureIndex != 0 && exposureRange.first <= 0 && exposureRange.last >= 0) {
                exposureIndex = 0
                cameraRef?.cameraControl?.setExposureCompensationIndex(0)
            }
        }
    }

    // Keep torch synced whenever CameraX finishes binding while Night Mode is active
    LaunchedEffect(cameraRef, nightMode, torchOn) {
        val cam = cameraRef ?: return@LaunchedEffect
        if (cam.cameraInfo.hasFlashUnit()) {
            cam.cameraControl.enableTorch(torchOn)
        }
    }

    // Hide tap-to-focus ring after brief moment
    LaunchedEffect(focusTapOffset) {
        if (focusTapOffset != null) {
            delay(900)
            focusTapOffset = null
        }
    }

    // Apply live hardware-accelerated RenderEffect filter on API 31+ PreviewView
    LaunchedEffect(previewViewRef, activeFilter) {
        val pv = previewViewRef ?: return@LaunchedEffect
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (activeFilter == MagFilter.NORMAL) {
                pv.setRenderEffect(null)
            } else {
                val cm = AndroidColorMatrix(filterMatrixValues(activeFilter))
                pv.setRenderEffect(RenderEffect.createColorFilterEffect(ColorMatrixColorFilter(cm)))
            }
        }
    }

    // Cleanup torch & camera binding when leaving Magnifier
    DisposableEffect(Unit) {
        onDispose {
            try {
                cameraRef?.cameraControl?.enableTorch(false)
            } catch (_: Exception) {
            }
        }
    }

    val composeColorFilter = remember(activeFilter) {
        if (activeFilter == MagFilter.NORMAL) null
        else ColorFilter.colorMatrix(ColorMatrix(filterMatrixValues(activeFilter)))
    }

    Column(modifier = modifier.fillMaxSize()) {
        ToolsLogTopBar(
            toolTitle = stringResource(R.string.mag_title),
            toolSubtitle = if (frozenBitmap != null) "Imagen congelada" else String.format(Locale.US, "Zoom en vivo · %.1f×", zoomRatio),
            historyCount = historyCount,
            onOpenHistory = onOpenHistory,
            trailingAction = {
                IconButton(
                    onClick = {
                        photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    modifier = Modifier.testTag("mag_pick_photo_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Image,
                        contentDescription = stringResource(R.string.mag_pick_photo),
                        tint = MaterialTheme.colorScheme.onBackground
                    )
                }
            }
        )

        // Prominent Night Mode control card
        InstrumentCard(
            modifier = Modifier.padding(horizontal = 16.dp),
            containerColor = if (nightMode) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.surface
            },
            borderColor = if (nightMode) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)
            } else {
                MaterialTheme.colorScheme.outlineVariant
            }
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("mag_night_mode_card")
                    .clickable { toggleNightMode(!nightMode) }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(
                            if (nightMode) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.surfaceContainerHigh
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DarkMode,
                        contentDescription = stringResource(R.string.mag_night_mode),
                        tint = if (nightMode) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.mag_night_mode),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(R.string.mag_night_mode_desc),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Switch(
                    checked = nightMode,
                    onCheckedChange = { toggleNightMode(it) },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                        checkedTrackColor = MaterialTheme.colorScheme.primary
                    ),
                    modifier = Modifier.testTag("mag_night_mode_switch")
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Viewport (Live CameraX or Frozen/Loaded Bitmap)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 16.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(Color(0xFF07090B))
                .border(
                    width = if (nightMode) 2.dp else 1.dp,
                    color = if (nightMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                    shape = RoundedCornerShape(24.dp)
                )
        ) {
            when {
                frozenBitmap != null -> {
                    val bmp = frozenBitmap!!
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(Unit) {
                                detectTransformGestures { _, pan, zoom, _ ->
                                    val newZoom = (frozenZoom * zoom).coerceIn(1f, 12f)
                                    frozenZoom = newZoom
                                    if (newZoom > 1f) {
                                        val maxPan = (newZoom - 1f) * 420f
                                        frozenOffset = Offset(
                                            x = (frozenOffset.x + pan.x).coerceIn(-maxPan, maxPan),
                                            y = (frozenOffset.y + pan.y).coerceIn(-maxPan, maxPan)
                                        )
                                    } else {
                                        frozenOffset = Offset.Zero
                                    }
                                }
                            }
                    ) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Imagen ampliada",
                            contentScale = ContentScale.Fit,
                            colorFilter = composeColorFilter,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer(
                                    scaleX = frozenZoom,
                                    scaleY = frozenZoom,
                                    translationX = frozenOffset.x,
                                    translationY = frozenOffset.y
                                )
                        )
                    }
                }

                !hasCameraPermission -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CameraAlt,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(32.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = stringResource(R.string.mag_permission_title),
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = stringResource(R.string.mag_permission_body),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(20.dp))
                        Button(
                            onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("mag_request_camera_button")
                        ) {
                            Text(text = stringResource(R.string.action_grant_permission))
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        OutlinedButton(
                            onClick = {
                                photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            },
                            modifier = Modifier.height(48.dp)
                        ) {
                            Text(text = stringResource(R.string.mag_pick_photo))
                        }
                    }
                }

                !cameraAvailable -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ZoomIn,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(44.dp)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = cameraError ?: stringResource(R.string.mag_no_camera),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Button(
                            onClick = {
                                photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            },
                            modifier = Modifier.height(48.dp)
                        ) {
                            Text(text = stringResource(R.string.mag_pick_photo))
                        }
                    }
                }

                else -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(cameraRef) {
                                detectTransformGestures { _, _, zoom, _ ->
                                    val newRatio = (zoomRatio * zoom).coerceIn(minZoom, maxZoom)
                                    zoomRatio = newRatio
                                    cameraRef?.cameraControl?.setZoomRatio(newRatio)
                                }
                            }
                            .pointerInput(previewViewRef, cameraRef) {
                                detectTapGestures { offset ->
                                    val pv = previewViewRef ?: return@detectTapGestures
                                    val cam = cameraRef ?: return@detectTapGestures
                                    focusTapOffset = offset
                                    val point = pv.meteringPointFactory.createPoint(offset.x, offset.y)
                                    val action = FocusMeteringAction.Builder(point).build()
                                    cam.cameraControl.startFocusAndMetering(action)
                                }
                            }
                    ) {
                        AndroidView(
                            factory = { ctx ->
                                val previewView = PreviewView(ctx).apply {
                                    implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                                    scaleType = PreviewView.ScaleType.FILL_CENTER
                                }
                                previewViewRef = previewView
                                val future = ProcessCameraProvider.getInstance(ctx)
                                future.addListener({
                                    try {
                                        val provider = future.get()
                                        val preview = Preview.Builder().build().also {
                                            it.setSurfaceProvider(previewView.surfaceProvider)
                                        }
                                        val imageCapture = ImageCapture.Builder()
                                            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                                            .build()
                                        val selector = when {
                                            provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA) -> CameraSelector.DEFAULT_BACK_CAMERA
                                            provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA) -> CameraSelector.DEFAULT_FRONT_CAMERA
                                            else -> null
                                        }
                                        if (selector == null) {
                                            cameraAvailable = false
                                            return@addListener
                                        }
                                        provider.unbindAll()
                                        val cam = try {
                                            val bound = provider.bindToLifecycle(lifecycleOwner, selector, preview, imageCapture)
                                            imageCaptureRef = imageCapture
                                            bound
                                        } catch (_: Exception) {
                                            imageCaptureRef = null
                                            provider.bindToLifecycle(lifecycleOwner, selector, preview)
                                        }
                                        cameraRef = cam
                                        hasTorch = cam.cameraInfo.hasFlashUnit()
                                        cam.cameraInfo.zoomState.value?.let { zs ->
                                            minZoom = zs.minZoomRatio
                                            maxZoom = zs.maxZoomRatio.coerceAtLeast(4f)
                                            zoomRatio = zs.zoomRatio
                                        }
                                        val expState = cam.cameraInfo.exposureState
                                        if (expState.isExposureCompensationSupported) {
                                            exposureRange = expState.exposureCompensationRange.lower..expState.exposureCompensationRange.upper
                                            exposureIndex = expState.exposureCompensationIndex
                                        }
                                        if (nightMode && hasTorch) {
                                            torchOn = true
                                            autoTorchByNight = true
                                            cam.cameraControl.enableTorch(true)
                                        }
                                    } catch (e: Exception) {
                                        cameraAvailable = false
                                        cameraError = "No se pudo iniciar la cámara: ${e.localizedMessage ?: "error desconocido"}"
                                    }
                                }, ContextCompat.getMainExecutor(ctx))
                                previewView
                            },
                            modifier = Modifier.fillMaxSize()
                        )

                        // Tap-to-focus precision reticle
                        focusTapOffset?.let { tap ->
                            Box(
                                modifier = Modifier
                                    .offset {
                                        IntOffset(
                                            (tap.x - 28.dp.toPx()).roundToInt(),
                                            (tap.y - 28.dp.toPx()).roundToInt()
                                        )
                                    }
                                    .size(56.dp)
                                    .border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(10.dp))
                            )
                        }

                        // Pre-API-31 subtle contrast/amber visual hint overlay on live camera
                        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S && activeFilter == MagFilter.AMBER) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color(0x55FF8A00))
                            )
                        }
                    }
                }
            }

            // Status badges overlay inside viewport
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (nightMode) {
                    StatusPill(
                        text = stringResource(R.string.mag_night_badge),
                        accentColor = MaterialTheme.colorScheme.primary
                    )
                }
                if (frozenBitmap != null) {
                    StatusPill(
                        text = stringResource(R.string.mag_frozen_badge),
                        accentColor = MaterialTheme.colorScheme.secondary
                    )
                }
            }

            // Floating zoom readout badge
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(12.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xBB0E1114))
                    .border(1.dp, Color(0x44FFFFFF), RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            ) {
                val displayZoom = if (frozenBitmap != null) frozenZoom else zoomRatio
                Text(
                    text = String.format(Locale.US, "%.1f×", displayZoom),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            // Bottom viewport tip
            Text(
                text = if (frozenBitmap != null) stringResource(R.string.mag_frozen_tip)
                else stringResource(R.string.mag_live_tip),
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.85f),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 10.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color(0xAA0E1114))
                    .padding(horizontal = 12.dp, vertical = 4.dp)
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Bottom control deck
        InstrumentCard(
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .padding(bottom = 10.dp)
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                // Filter selector row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MagFilter.entries.forEach { filter ->
                        val selected = activeFilter == filter
                        Box(
                            modifier = Modifier
                                .height(48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (selected) MaterialTheme.colorScheme.primaryContainer
                                    else MaterialTheme.colorScheme.surfaceContainer
                                )
                                .border(
                                    width = 1.dp,
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .testTag("mag_filter_${filter.name.lowercase()}")
                                .clickable { activeFilter = filter }
                                .padding(horizontal = 14.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = stringResource(filter.labelRes),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Zoom slider
                val sliderVal = if (frozenBitmap != null) frozenZoom else zoomRatio
                val sliderMax = if (frozenBitmap != null) 12f else maxZoom.coerceAtLeast(2f)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.mag_zoom),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Slider(
                        value = sliderVal.coerceIn(1f, sliderMax),
                        onValueChange = { value ->
                            if (frozenBitmap != null) {
                                frozenZoom = value
                                if (value <= 1f) frozenOffset = Offset.Zero
                            } else {
                                zoomRatio = value
                                cameraRef?.cameraControl?.setZoomRatio(value)
                            }
                        },
                        valueRange = 1f..sliderMax,
                        colors = SliderDefaults.colors(
                            thumbColor = MaterialTheme.colorScheme.primary,
                            activeTrackColor = MaterialTheme.colorScheme.primary
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 10.dp)
                            .testTag("mag_zoom_slider")
                    )
                    Text(
                        text = String.format(Locale.US, "%.1f×", sliderVal),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                AnimatedVisibility(visible = showExposureSlider && exposureRange.last > exposureRange.first && frozenBitmap == null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "EV",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Slider(
                            value = exposureIndex.toFloat(),
                            onValueChange = { v ->
                                val idx = v.roundToInt()
                                exposureIndex = idx
                                cameraRef?.cameraControl?.setExposureCompensationIndex(idx)
                            },
                            valueRange = exposureRange.first.toFloat()..exposureRange.last.toFloat(),
                            colors = SliderDefaults.colors(
                                thumbColor = MaterialTheme.colorScheme.secondary,
                                activeTrackColor = MaterialTheme.colorScheme.secondary
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 10.dp)
                        )
                        Text(
                            text = if (exposureIndex > 0) "+$exposureIndex" else "$exposureIndex",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Action buttons: Torch, Freeze/Resume, Save to gallery, Exposure
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = {
                            val next = !torchOn
                            torchOn = next
                            if (!next) autoTorchByNight = false
                            cameraRef?.cameraControl?.enableTorch(next)
                        },
                        enabled = hasTorch && frozenBitmap == null,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(
                                if (torchOn) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surfaceContainer
                            )
                            .testTag("mag_torch_button")
                    ) {
                        Icon(
                            imageVector = if (torchOn) Icons.Rounded.FlashOn else Icons.Rounded.FlashOff,
                            contentDescription = stringResource(R.string.mag_torch),
                            tint = if (torchOn) MaterialTheme.colorScheme.primary
                            else if (hasTorch && frozenBitmap == null) MaterialTheme.colorScheme.onSurface
                            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                        )
                    }

                    Button(
                        onClick = { requestSavePhoto() },
                        enabled = !isSavingPhoto && (frozenBitmap != null || (hasCameraPermission && cameraAvailable)),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("mag_save_photo_button"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        )
                    ) {
                        if (isSavingPhoto) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.SaveAlt,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.action_save),
                            maxLines = 1
                        )
                    }

                    OutlinedButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            if (frozenBitmap != null) {
                                frozenBitmap = null
                                frozenZoom = 1f
                                frozenOffset = Offset.Zero
                            } else {
                                previewViewRef?.bitmap?.let { snap ->
                                    frozenBitmap = snap
                                    frozenZoom = 1f
                                    frozenOffset = Offset.Zero
                                }
                            }
                        },
                        enabled = frozenBitmap != null || (hasCameraPermission && cameraAvailable),
                        modifier = Modifier
                            .weight(1.1f)
                            .height(48.dp)
                            .testTag("mag_freeze_button"),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = if (frozenBitmap != null) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
                            contentColor = if (frozenBitmap != null) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface
                        )
                    ) {
                        Icon(
                            imageVector = if (frozenBitmap != null) Icons.Rounded.PlayArrow else Icons.Rounded.AcUnit,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (frozenBitmap != null) stringResource(R.string.mag_resume)
                            else stringResource(R.string.mag_freeze),
                            maxLines = 1
                        )
                    }

                    IconButton(
                        onClick = { showExposureSlider = !showExposureSlider },
                        enabled = exposureRange.last > exposureRange.first && frozenBitmap == null,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(
                                if (showExposureSlider) MaterialTheme.colorScheme.secondaryContainer
                                else MaterialTheme.colorScheme.surfaceContainer
                            )
                            .testTag("mag_exposure_toggle")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Exposure,
                            contentDescription = stringResource(R.string.mag_exposure),
                            tint = if (showExposureSlider) MaterialTheme.colorScheme.secondary
                            else if (exposureRange.last > exposureRange.first && frozenBitmap == null) MaterialTheme.colorScheme.onSurface
                            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                        )
                    }
                }
            }
        }
    }
}
