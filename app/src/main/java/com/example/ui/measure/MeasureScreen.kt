package com.example.ui.measure

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.SquareFoot
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material.icons.rounded.ZoomOutMap
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.example.R
import com.example.data.MeasureMode
import com.example.data.MeasurementRecord
import com.example.ui.components.InstrumentCard
import com.example.ui.components.ToolsLogTopBar
import com.example.utils.GalleryUtils
import com.example.utils.ImageUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

private val RefBlue = Color(0xFF3B82F6)
private val RefBlueDark = Color(0xFF1D4ED8)
private val MeasureRed = Color(0xFFEF4444)
private val MeasureRedDark = Color(0xFF991B1B)

private data class KnownRef(
    val id: String,
    val label: String,
    val cm: Double
)

private val QUICK_REFS = listOf(
    KnownRef("bic", "Lapicera Bic", 14.8),
    KnownRef("a4_long", "Hoja A4 (largo)", 29.7),
    KnownRef("a4_short", "Hoja A4 (ancho)", 21.0)
)

private enum class MeasureStep {
    CALIBRATE_REF,
    DRAW_MEASURE
}

private enum class DragTarget {
    REF_START,
    REF_END,
    REF_WHOLE,
    MEAS_START,
    MEAS_END,
    MEAS_WHOLE,
    MEAS_NEW
}

@Composable
fun MeasureScreen(
    historyCount: Int,
    onOpenHistory: () -> Unit,
    onSaveMeasurement: (MeasurementRecord) -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var pendingCaptureUri by remember { mutableStateOf<Uri?>(null) }
    var pendingCaptureFile by remember { mutableStateOf<File?>(null) }
    var lastCapturedFile by remember { mutableStateOf<File?>(null) }
    var photoSavedToGallery by remember { mutableStateOf(false) }

    var step by remember { mutableStateOf(MeasureStep.CALIBRATE_REF) }
    var selectedRefId by remember { mutableStateOf(QUICK_REFS.first().id) }
    var refLabel by remember { mutableStateOf(QUICK_REFS.first().label) }
    var refCm by remember { mutableDoubleStateOf(QUICK_REFS.first().cm) }
    var refCmInput by remember { mutableStateOf(formatCmNumber(QUICK_REFS.first().cm)) }

    // Normalized image coordinates (0f..1f) so zoom & rotation stay mathematically exact
    var refStart by remember { mutableStateOf(Offset(0.22f, 0.56f)) }
    var refEnd by remember { mutableStateOf(Offset(0.68f, 0.56f)) }

    var hasMeasureLine by remember { mutableStateOf(false) }
    var measStart by remember { mutableStateOf(Offset(0.25f, 0.34f)) }
    var measEnd by remember { mutableStateOf(Offset(0.75f, 0.34f)) }

    var viewZoom by remember { mutableFloatStateOf(1f) }
    var viewPan by remember { mutableStateOf(Offset.Zero) }
    var activeDrag by remember { mutableStateOf<DragTarget?>(null) }

    var showSaveDialog by remember { mutableStateOf(false) }

    fun applyPreset(ref: KnownRef) {
        selectedRefId = ref.id
        refLabel = ref.label
        refCm = ref.cm
        refCmInput = formatCmNumber(ref.cm)
    }

    fun loadUri(uri: Uri) {
        scope.launch {
            val loaded = withContext(Dispatchers.IO) {
                ImageUtils.decodeOrientedBitmap(context, uri, maxDim = 1800)
            }
            if (loaded != null) {
                bitmap = loaded
                step = MeasureStep.CALIBRATE_REF
                hasMeasureLine = false
                viewZoom = 1f
                viewPan = Offset.Zero
                refStart = Offset(0.22f, 0.56f)
                refEnd = Offset(0.68f, 0.56f)
            } else {
                onShowMessage("No se pudo cargar la imagen")
            }
        }
    }

    val photoSavedMsg = stringResource(R.string.gallery_photo_saved)
    val photoErrorMsg = stringResource(R.string.gallery_photo_error)
    val storagePermMsg = stringResource(R.string.gallery_permission_required)

    fun saveCurrentPhotoToGallery() {
        val file = lastCapturedFile
        val bmp = bitmap
        if (file == null && bmp == null) return
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                if (file != null && file.exists()) {
                    GalleryUtils.saveImageFileToGallery(context, file, prefix = "ToolsLog_Medir")
                } else if (bmp != null) {
                    GalleryUtils.saveBitmapToGallery(context, bmp, prefix = "ToolsLog_Medir")
                } else {
                    Result.failure(IllegalStateException("Sin foto"))
                }
            }
            if (result.isSuccess) {
                photoSavedToGallery = true
                onShowMessage(photoSavedMsg)
            } else {
                onShowMessage(photoErrorMsg)
            }
        }
    }

    val legacyStorageLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) saveCurrentPhotoToGallery()
        else onShowMessage(storagePermMsg)
    }

    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            lastCapturedFile = null
            photoSavedToGallery = true
            loadUri(uri)
        }
    }

    val takePictureLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingCaptureUri
        val file = pendingCaptureFile
        if (success && uri != null) {
            lastCapturedFile = file
            photoSavedToGallery = false
            loadUri(uri)
            if (file != null && GalleryUtils.hasLegacyStoragePermission(context)) {
                saveCurrentPhotoToGallery()
            }
        }
    }

    fun launchCameraCapture() {
        try {
            val dir = File(context.cacheDir, "photos").apply { mkdirs() }
            val file = File(dir, "toolslog_${System.currentTimeMillis()}.jpg")
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            pendingCaptureFile = file
            pendingCaptureUri = uri
            takePictureLauncher.launch(uri)
        } catch (_: Exception) {
            onShowMessage("No se pudo abrir la cámara")
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) launchCameraCapture()
        else onShowMessage("Permiso de cámara necesario para tomar foto")
    }

    val imageW = bitmap?.width?.toDouble() ?: 0.0
    val imageH = bitmap?.height?.toDouble() ?: 0.0
    val refPx = if (imageW > 0 && imageH > 0) {
        hypot((refEnd.x - refStart.x) * imageW, (refEnd.y - refStart.y) * imageH)
    } else 0.0
    val measPx = if (hasMeasureLine && imageW > 0 && imageH > 0) {
        hypot((measEnd.x - measStart.x) * imageW, (measEnd.y - measStart.y) * imageH)
    } else 0.0

    val measuredCm: Double? = if (hasMeasureLine && refPx > 1.0 && measPx > 1.0 && refCm > 0.0) {
        (measPx / refPx) * refCm
    } else null

    val primaryColor = MaterialTheme.colorScheme.primary

    Column(modifier = modifier.fillMaxSize()) {
        ToolsLogTopBar(
            toolTitle = stringResource(R.string.measure_title),
            toolSubtitle = when {
                bitmap == null -> "Referencia con foto"
                step == MeasureStep.CALIBRATE_REF -> "Paso 1 · Ajusta la línea azul"
                else -> "Paso 2 · Traza la línea roja"
            },
            historyCount = historyCount,
            onOpenHistory = onOpenHistory,
            trailingAction = {
                if (bitmap != null && !photoSavedToGallery) {
                    IconButton(
                        onClick = {
                            if (GalleryUtils.hasLegacyStoragePermission(context)) {
                                saveCurrentPhotoToGallery()
                            } else {
                                legacyStorageLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                            }
                        },
                        modifier = Modifier.testTag("measure_save_photo_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SaveAlt,
                            contentDescription = stringResource(R.string.action_save_photo),
                            tint = MaterialTheme.colorScheme.onBackground
                        )
                    }
                }
                if (bitmap != null && viewZoom > 1.02f) {
                    IconButton(
                        onClick = {
                            viewZoom = 1f
                            viewPan = Offset.Zero
                        },
                        modifier = Modifier.testTag("measure_reset_zoom_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ZoomOutMap,
                            contentDescription = "Restablecer zoom",
                            tint = MaterialTheme.colorScheme.onBackground
                        )
                    }
                }
            }
        )

        if (bitmap == null) {
            // Simple, visual 2-step onboarding state
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(80.dp)
                        .clip(CircleShape)
                        .background(RefBlue.copy(alpha = 0.16f))
                        .border(2.dp, RefBlue.copy(alpha = 0.65f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SquareFoot,
                        contentDescription = null,
                        tint = RefBlue,
                        modifier = Modifier.size(38.dp)
                    )
                }
                Spacer(modifier = Modifier.height(18.dp))
                Text(
                    text = "Medir con una foto",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(14.dp))

                InstrumentCard(
                    containerColor = MaterialTheme.colorScheme.surface,
                    borderColor = MaterialTheme.colorScheme.outlineVariant
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        StepGuideRow(
                            number = "1",
                            accent = RefBlue,
                            title = "Ajusta la línea azul",
                            desc = "Elige Lapicera Bic (14.8 cm), Hoja A4 o escribe los cm de tu objeto conocido."
                        )
                        StepGuideRow(
                            number = "2",
                            accent = MeasureRed,
                            title = "Toca Medir y traza en rojo",
                            desc = "Dibuja la línea roja sobre el otro elemento para ver su medida estimada en cm."
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(primaryColor.copy(alpha = 0.12f))
                                .border(1.dp, primaryColor.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Consejo: coloca el objeto conocido junto a lo que quieres medir (en el mismo plano) para obtener mayor exactitud.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(22.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Button(
                        onClick = {
                            if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                                PackageManager.PERMISSION_GRANTED
                            ) {
                                launchCameraCapture()
                            } else {
                                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp)
                            .testTag("measure_take_photo_button"),
                        colors = ButtonDefaults.buttonColors(containerColor = primaryColor)
                    ) {
                        Icon(Icons.Rounded.CameraAlt, null, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Tomar foto", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = {
                            photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp)
                            .testTag("measure_pick_photo_button")
                    ) {
                        Icon(Icons.Rounded.PhotoLibrary, null, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Galería", maxLines = 1)
                    }
                }
            }
        } else {
            val loadedBitmap = bitmap!!
            val density = LocalDensity.current

            // Compact live status / measurement result strip
            InstrumentCard(
                modifier = Modifier.padding(horizontal = 16.dp),
                borderColor = if (step == MeasureStep.DRAW_MEASURE) MeasureRed.copy(alpha = 0.6f)
                else RefBlue.copy(alpha = 0.6f)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    if (step == MeasureStep.CALIBRATE_REF) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(12.dp)
                                    .clip(CircleShape)
                                    .background(RefBlue)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = "1. Ajusta la línea azul a tu referencia",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Arrastra los extremos o el centro de la línea",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "${formatCmNumber(refCm)} cm",
                            style = MaterialTheme.typography.titleLarge,
                            color = RefBlue,
                            fontWeight = FontWeight.Bold
                        )
                    } else {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(12.dp)
                                    .clip(CircleShape)
                                    .background(MeasureRed)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = if (hasMeasureLine) "Medida estimada (línea roja)"
                                    else "2. Dibuja una línea roja",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = measuredCm?.let { "${formatCmNumber(it)} cm" }
                                        ?: "Desliza tu dedo sobre el objeto",
                                    style = if (measuredCm != null) MaterialTheme.typography.headlineMedium
                                    else MaterialTheme.typography.titleMedium,
                                    color = if (measuredCm != null) MeasureRed else MaterialTheme.colorScheme.onSurface,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.testTag("measure_result_text")
                                )
                            }
                        }
                        Text(
                            text = "Ref: ${formatCmNumber(refCm)} cm",
                            style = MaterialTheme.typography.labelSmall,
                            color = RefBlue,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(RefBlue.copy(alpha = 0.14f))
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Interactive Photo Canvas
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 16.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color(0xFF07090B))
                    .border(
                        width = 1.5.dp,
                        color = if (step == MeasureStep.DRAW_MEASURE) MeasureRed.copy(alpha = 0.45f)
                        else RefBlue.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(20.dp)
                    )
            ) {
                val boxW = constraints.maxWidth.toFloat()
                val boxH = constraints.maxHeight.toFloat()
                val imgAspect = loadedBitmap.width.toFloat() / loadedBitmap.height.toFloat().coerceAtLeast(1f)
                val boxAspect = boxW / boxH.coerceAtLeast(1f)

                val baseW: Float
                val baseH: Float
                if (imgAspect > boxAspect) {
                    baseW = boxW
                    baseH = boxW / imgAspect
                } else {
                    baseH = boxH
                    baseW = boxH * imgAspect
                }
                val baseLeft = (boxW - baseW) / 2f
                val baseTop = (boxH - baseH) / 2f

                fun normToScreen(n: Offset): Offset {
                    val imgX = baseLeft + n.x * baseW
                    val imgY = baseTop + n.y * baseH
                    val cx = boxW / 2f
                    val cy = boxH / 2f
                    return Offset(
                        x = cx + (imgX - cx) * viewZoom + viewPan.x,
                        y = cy + (imgY - cy) * viewZoom + viewPan.y
                    )
                }

                fun screenToNorm(s: Offset): Offset {
                    val cx = boxW / 2f
                    val cy = boxH / 2f
                    val imgX = cx + (s.x - cx - viewPan.x) / viewZoom
                    val imgY = cy + (s.y - cy - viewPan.y) / viewZoom
                    return Offset(
                        x = ((imgX - baseLeft) / baseW).coerceIn(0f, 1f),
                        y = ((imgY - baseTop) / baseH).coerceIn(0f, 1f)
                    )
                }

                fun screenDeltaToNorm(delta: Offset): Offset = Offset(
                    x = delta.x / (baseW * viewZoom),
                    y = delta.y / (baseH * viewZoom)
                )

                val endpointHitPx = with(density) { 28.dp.toPx() }
                val segmentHitPx = with(density) { 20.dp.toPx() }

                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("measure_canvas")
                        .pointerInput(boxW, boxH, step, hasMeasureLine, viewZoom, viewPan) {
                            detectDragGestures(
                                onDragStart = { start ->
                                    val rS = normToScreen(refStart)
                                    val rE = normToScreen(refEnd)
                                    val mS = normToScreen(measStart)
                                    val mE = normToScreen(measEnd)

                                    activeDrag = when (step) {
                                        MeasureStep.CALIBRATE_REF -> when {
                                            dist(start, rS) <= endpointHitPx -> DragTarget.REF_START
                                            dist(start, rE) <= endpointHitPx -> DragTarget.REF_END
                                            distToSegment(start, rS, rE) <= segmentHitPx -> DragTarget.REF_WHOLE
                                            else -> null
                                        }
                                        MeasureStep.DRAW_MEASURE -> when {
                                            hasMeasureLine && dist(start, mS) <= endpointHitPx -> DragTarget.MEAS_START
                                            hasMeasureLine && dist(start, mE) <= endpointHitPx -> DragTarget.MEAS_END
                                            hasMeasureLine && distToSegment(start, mS, mE) <= segmentHitPx -> DragTarget.MEAS_WHOLE
                                            else -> {
                                                val normP = screenToNorm(start)
                                                measStart = normP
                                                measEnd = normP
                                                hasMeasureLine = true
                                                DragTarget.MEAS_NEW
                                            }
                                        }
                                    }
                                },
                                onDragEnd = { activeDrag = null },
                                onDragCancel = { activeDrag = null },
                                onDrag = { change, dragAmount ->
                                    val target = activeDrag
                                    if (target != null) {
                                        change.consume()
                                        val dn = screenDeltaToNorm(dragAmount)
                                        when (target) {
                                            DragTarget.REF_START -> refStart = clampNorm(refStart + dn)
                                            DragTarget.REF_END -> refEnd = clampNorm(refEnd + dn)
                                            DragTarget.REF_WHOLE -> {
                                                val shifted = shiftSegment(refStart, refEnd, dn)
                                                refStart = shifted.first
                                                refEnd = shifted.second
                                            }
                                            DragTarget.MEAS_START -> measStart = clampNorm(measStart + dn)
                                            DragTarget.MEAS_END -> measEnd = clampNorm(measEnd + dn)
                                            DragTarget.MEAS_WHOLE -> {
                                                val shifted = shiftSegment(measStart, measEnd, dn)
                                                measStart = shifted.first
                                                measEnd = shifted.second
                                            }
                                            DragTarget.MEAS_NEW -> {
                                                measEnd = screenToNorm(change.position)
                                            }
                                        }
                                    } else if (viewZoom > 1f) {
                                        change.consume()
                                        val maxPanX = (baseW * (viewZoom - 1f)) / 2f + 80f
                                        val maxPanY = (baseH * (viewZoom - 1f)) / 2f + 80f
                                        viewPan = Offset(
                                            (viewPan.x + dragAmount.x).coerceIn(-maxPanX, maxPanX),
                                            (viewPan.y + dragAmount.y).coerceIn(-maxPanY, maxPanY)
                                        )
                                    }
                                }
                            )
                        }
                        .pointerInput(Unit) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                if (zoom != 1f && activeDrag == null) {
                                    val newZoom = (viewZoom * zoom).coerceIn(1f, 6f)
                                    viewZoom = newZoom
                                    if (newZoom <= 1.02f) {
                                        viewPan = Offset.Zero
                                    } else {
                                        val maxPanX = (baseW * (newZoom - 1f)) / 2f + 80f
                                        val maxPanY = (baseH * (newZoom - 1f)) / 2f + 80f
                                        viewPan = Offset(
                                            (viewPan.x + pan.x).coerceIn(-maxPanX, maxPanX),
                                            (viewPan.y + pan.y).coerceIn(-maxPanY, maxPanY)
                                        )
                                    }
                                }
                            }
                        }
                ) {
                    val topLeft = normToScreen(Offset.Zero)
                    val bottomRight = normToScreen(Offset(1f, 1f))
                    drawImage(
                        image = loadedBitmap.asImageBitmap(),
                        dstOffset = IntOffset(topLeft.x.roundToInt(), topLeft.y.roundToInt()),
                        dstSize = IntSize(
                            (bottomRight.x - topLeft.x).roundToInt().coerceAtLeast(1),
                            (bottomRight.y - topLeft.y).roundToInt().coerceAtLeast(1)
                        )
                    )

                    // Draw BLUE reference line
                    val rS = normToScreen(refStart)
                    val rE = normToScreen(refEnd)
                    val isRefActive = step == MeasureStep.CALIBRATE_REF
                    drawLine(
                        color = Color.Black.copy(alpha = 0.5f),
                        start = rS,
                        end = rE,
                        strokeWidth = if (isRefActive) 7.dp.toPx() else 5.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        color = if (isRefActive) RefBlue else RefBlue.copy(alpha = 0.85f),
                        start = rS,
                        end = rE,
                        strokeWidth = if (isRefActive) 3.5.dp.toPx() else 2.5.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                    drawEndpointHandle(
                        center = rS,
                        color = RefBlue,
                        radiusDp = if (isRefActive) 13f else 8f,
                        active = activeDrag == DragTarget.REF_START
                    )
                    drawEndpointHandle(
                        center = rE,
                        color = RefBlue,
                        radiusDp = if (isRefActive) 13f else 8f,
                        active = activeDrag == DragTarget.REF_END
                    )
                    drawPillLabel(
                        mid = Offset((rS.x + rE.x) / 2f, (rS.y + rE.y) / 2f - 20.dp.toPx()),
                        text = "REF ${formatCmNumber(refCm)} cm",
                        bgColor = RefBlueDark
                    )

                    // Draw RED measurement line
                    if (hasMeasureLine) {
                        val mS = normToScreen(measStart)
                        val mE = normToScreen(measEnd)
                        drawLine(
                            color = Color.Black.copy(alpha = 0.55f),
                            start = mS,
                            end = mE,
                            strokeWidth = 7.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                        drawLine(
                            color = MeasureRed,
                            start = mS,
                            end = mE,
                            strokeWidth = 3.5.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                        drawEndpointHandle(
                            center = mS,
                            color = MeasureRed,
                            radiusDp = 13f,
                            active = activeDrag == DragTarget.MEAS_START
                        )
                        drawEndpointHandle(
                            center = mE,
                            color = MeasureRed,
                            radiusDp = 13f,
                            active = activeDrag == DragTarget.MEAS_END || activeDrag == DragTarget.MEAS_NEW
                        )
                        measuredCm?.let { cm ->
                            drawPillLabel(
                                mid = Offset((mS.x + mE.x) / 2f, (mS.y + mE.y) / 2f - 22.dp.toPx()),
                                text = "${formatCmNumber(cm)} cm",
                                bgColor = MeasureRedDark
                            )
                        }
                    }

                    // 3x corner magnifying loupe when adjusting any endpoint
                    val loupePoint: Pair<Offset, Color>? = when (activeDrag) {
                        DragTarget.REF_START -> refStart to RefBlue
                        DragTarget.REF_END -> refEnd to RefBlue
                        DragTarget.MEAS_START -> measStart to MeasureRed
                        DragTarget.MEAS_END, DragTarget.MEAS_NEW -> measEnd to MeasureRed
                        else -> null
                    }
                    loupePoint?.let { (normPt, accent) ->
                        val loupeRadius = 46.dp.toPx()
                        val loupeCenter = Offset(size.width - loupeRadius - 12.dp.toPx(), loupeRadius + 12.dp.toPx())
                        val srcSize = (min(loadedBitmap.width, loadedBitmap.height) * 0.16f).roundToInt().coerceAtLeast(32)
                        val srcLeft = ((normPt.x * loadedBitmap.width).roundToInt() - srcSize / 2)
                            .coerceIn(0, (loadedBitmap.width - srcSize).coerceAtLeast(0))
                        val srcTop = ((normPt.y * loadedBitmap.height).roundToInt() - srcSize / 2)
                            .coerceIn(0, (loadedBitmap.height - srcSize).coerceAtLeast(0))
                        val actualW = min(srcSize, loadedBitmap.width - srcLeft).coerceAtLeast(1)
                        val actualH = min(srcSize, loadedBitmap.height - srcTop).coerceAtLeast(1)

                        drawCircle(color = Color(0xFF0E1114), radius = loupeRadius + 3.dp.toPx(), center = loupeCenter)
                        drawImage(
                            image = loadedBitmap.asImageBitmap(),
                            srcOffset = IntOffset(srcLeft, srcTop),
                            srcSize = IntSize(actualW, actualH),
                            dstOffset = IntOffset((loupeCenter.x - loupeRadius).roundToInt(), (loupeCenter.y - loupeRadius).roundToInt()),
                            dstSize = IntSize((loupeRadius * 2).roundToInt(), (loupeRadius * 2).roundToInt())
                        )
                        drawCircle(color = accent, radius = loupeRadius, center = loupeCenter, style = Stroke(3.dp.toPx()))
                        drawLine(accent, Offset(loupeCenter.x - 10.dp.toPx(), loupeCenter.y), Offset(loupeCenter.x + 10.dp.toPx(), loupeCenter.y), 1.8.dp.toPx())
                        drawLine(accent, Offset(loupeCenter.x, loupeCenter.y - 10.dp.toPx()), Offset(loupeCenter.x, loupeCenter.y + 10.dp.toPx()), 1.8.dp.toPx())
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Clean step-specific control deck
            InstrumentCard(
                modifier = Modifier
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 10.dp)
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (step == MeasureStep.CALIBRATE_REF) {
                        // Quick preset chips: Lapicera Bic / Hoja A4
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            QUICK_REFS.forEach { ref ->
                                val selected = selectedRefId == ref.id
                                Box(
                                    modifier = Modifier
                                        .height(48.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(
                                            if (selected) RefBlue.copy(alpha = 0.22f)
                                            else MaterialTheme.colorScheme.surfaceContainer
                                        )
                                        .border(
                                            width = if (selected) 1.5.dp else 1.dp,
                                            color = if (selected) RefBlue else MaterialTheme.colorScheme.outlineVariant,
                                            shape = RoundedCornerShape(12.dp)
                                        )
                                        .testTag("measure_preset_${ref.id}")
                                        .clickable { applyPreset(ref) }
                                        .padding(horizontal = 12.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "${ref.label} (${formatCmNumber(ref.cm)} cm)",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (selected) RefBlue else MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1
                                    )
                                }
                            }
                        }

                        // Direct cm input + main "Medir" button
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = refCmInput,
                                onValueChange = { raw ->
                                    refCmInput = raw
                                    val parsed = raw.replace(',', '.').toDoubleOrNull()
                                    if (parsed != null && parsed > 0.0) {
                                        refCm = parsed
                                        val matching = QUICK_REFS.firstOrNull { kotlin.math.abs(it.cm - parsed) < 0.01 }
                                        if (matching != null) {
                                            selectedRefId = matching.id
                                            refLabel = matching.label
                                        } else {
                                            selectedRefId = "custom"
                                            refLabel = "Referencia (${formatCmNumber(parsed)} cm)"
                                        }
                                    }
                                },
                                label = { Text("Ref. en cm") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = RefBlue,
                                    focusedLabelColor = RefBlue
                                ),
                                modifier = Modifier
                                    .weight(0.9f)
                                    .testTag("measure_ref_cm_input")
                            )

                            Button(
                                onClick = {
                                    if (refCm <= 0.0 || refPx <= 1.0) {
                                        onShowMessage("Ingresa una medida válida en cm")
                                    } else {
                                        step = MeasureStep.DRAW_MEASURE
                                    }
                                },
                                modifier = Modifier
                                    .weight(1.1f)
                                    .height(54.dp)
                                    .testTag("measure_start_red_button"),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MeasureRed,
                                    contentColor = Color.White
                                )
                            ) {
                                Icon(Icons.Rounded.Straighten, null, modifier = Modifier.size(20.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Medir", style = MaterialTheme.typography.titleMedium)
                            }
                        }
                    } else {
                        // Step 2 buttons: Adjust blue reference, clear/new red line, Save
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = { step = MeasureStep.CALIBRATE_REF },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("measure_edit_ref_button")
                            ) {
                                Icon(Icons.Rounded.Edit, null, modifier = Modifier.size(18.dp), tint = RefBlue)
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Ref. azul", maxLines = 1, color = RefBlue)
                            }
                            OutlinedButton(
                                onClick = {
                                    hasMeasureLine = false
                                    onShowMessage("Desliza en la foto para trazar la línea roja")
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("measure_new_line_button")
                            ) {
                                Icon(Icons.Rounded.Straighten, null, modifier = Modifier.size(18.dp), tint = MeasureRed)
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Medir", maxLines = 1, color = MeasureRed)
                            }
                            Button(
                                onClick = { showSaveDialog = true },
                                enabled = measuredCm != null && measuredCm > 0.0,
                                modifier = Modifier
                                    .weight(1.05f)
                                    .height(48.dp)
                                    .testTag("measure_save_button"),
                                colors = ButtonDefaults.buttonColors(containerColor = primaryColor)
                            ) {
                                Icon(Icons.Rounded.BookmarkAdd, null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Guardar", maxLines = 1)
                            }
                        }
                    }

                    // Compact photo switch row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TextButton(
                            onClick = {
                                photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                        ) {
                            Icon(Icons.Rounded.PhotoLibrary, null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Cambiar foto", maxLines = 1)
                        }
                        TextButton(
                            onClick = {
                                if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                                    PackageManager.PERMISSION_GRANTED
                                ) {
                                    launchCameraCapture()
                                } else {
                                    cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                        ) {
                            Icon(Icons.Rounded.CameraAlt, null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Nueva con cámara", maxLines = 1)
                        }
                    }
                }
            }
        }
    }

    if (showSaveDialog && measuredCm != null) {
        var labelInput by remember { mutableStateOf("Medida estimada") }
        var noteInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showSaveDialog = false },
            title = { Text(stringResource(R.string.measure_save_dialog_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "${formatCmNumber(measuredCm)} cm",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MeasureRed,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Referencia: $refLabel (${formatCmNumber(refCm)} cm)",
                        style = MaterialTheme.typography.labelMedium,
                        color = RefBlue
                    )
                    OutlinedTextField(
                        value = labelInput,
                        onValueChange = { labelInput = it },
                        label = { Text(stringResource(R.string.measure_label_hint)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("measure_save_label_input")
                    )
                    OutlinedTextField(
                        value = noteInput,
                        onValueChange = { noteInput = it },
                        label = { Text(stringResource(R.string.measure_note_hint)) },
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth().testTag("measure_save_note_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSaveMeasurement(
                            MeasurementRecord(
                                label = labelInput.trim().ifBlank { "Medición" },
                                mode = MeasureMode.OBJECT.name,
                                value = measuredCm,
                                unit = "cm",
                                referenceName = refLabel,
                                referenceRealSizeMm = refCm * 10.0,
                                focalLength35mm = null,
                                note = noteInput.trim()
                            )
                        )
                        showSaveDialog = false
                        onShowMessage(context.getString(R.string.measure_saved_snackbar))
                    },
                    modifier = Modifier.testTag("measure_confirm_save_button")
                ) {
                    Text(stringResource(R.string.action_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { showSaveDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

@Composable
private fun StepGuideRow(
    number: String,
    accent: Color,
    title: String,
    desc: String
) {
    Row(verticalAlignment = Alignment.Top) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(accent),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = number,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = desc,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun formatCmNumber(value: Double): String {
    return if (kotlin.math.abs(value - value.roundToInt()) < 0.05) {
        String.format(Locale.US, "%.1f", value)
    } else {
        String.format(Locale.US, "%.1f", value)
    }
}

private fun dist(a: Offset, b: Offset): Float = hypot(a.x - b.x, a.y - b.y)

private fun distToSegment(p: Offset, a: Offset, b: Offset): Float {
    val abx = b.x - a.x
    val aby = b.y - a.y
    val lenSq = abx * abx + aby * aby
    if (lenSq < 1e-4f) return dist(p, a)
    val t = (((p.x - a.x) * abx + (p.y - a.y) * aby) / lenSq).coerceIn(0f, 1f)
    val proj = Offset(a.x + t * abx, a.y + t * aby)
    return dist(p, proj)
}

private fun clampNorm(p: Offset): Offset = Offset(p.x.coerceIn(0f, 1f), p.y.coerceIn(0f, 1f))

private fun shiftSegment(a: Offset, b: Offset, delta: Offset): Pair<Offset, Offset> {
    var dx = delta.x
    var dy = delta.y
    val minX = min(a.x, b.x)
    val maxX = maxOf(a.x, b.x)
    val minY = min(a.y, b.y)
    val maxY = maxOf(a.y, b.y)
    if (minX + dx < 0f) dx = -minX
    if (maxX + dx > 1f) dx = 1f - maxX
    if (minY + dy < 0f) dy = -minY
    if (maxY + dy > 1f) dy = 1f - maxY
    return Offset(a.x + dx, a.y + dy) to Offset(b.x + dx, b.y + dy)
}

private fun DrawScope.drawEndpointHandle(
    center: Offset,
    color: Color,
    radiusDp: Float,
    active: Boolean
) {
    val r = (if (active) radiusDp + 4f else radiusDp).dp.toPx()
    drawCircle(color = color.copy(alpha = if (active) 0.38f else 0.22f), radius = r + 6.dp.toPx(), center = center)
    drawCircle(color = Color(0xFF0E1114), radius = r, center = center)
    drawCircle(color = color, radius = r, center = center, style = Stroke(2.5.dp.toPx()))
    drawCircle(color = Color.White, radius = (r * 0.28f), center = center)
}

private fun DrawScope.drawPillLabel(
    mid: Offset,
    text: String,
    bgColor: Color
) {
    val paint = android.graphics.Paint().apply {
        color = android.graphics.Color.WHITE
        textSize = 13.dp.toPx()
        isFakeBoldText = true
        isAntiAlias = true
        textAlign = android.graphics.Paint.Align.CENTER
    }
    val bgPaint = android.graphics.Paint().apply {
        color = android.graphics.Color.argb(
            230,
            (bgColor.red * 255).roundToInt(),
            (bgColor.green * 255).roundToInt(),
            (bgColor.blue * 255).roundToInt()
        )
        isAntiAlias = true
    }
    val tw = paint.measureText(text)
    val padH = 10.dp.toPx()
    val padTop = 16.dp.toPx()
    val padBottom = 6.dp.toPx()
    drawContext.canvas.nativeCanvas.drawRoundRect(
        mid.x - tw / 2f - padH,
        mid.y - padTop,
        mid.x + tw / 2f + padH,
        mid.y + padBottom,
        10.dp.toPx(),
        10.dp.toPx(),
        bgPaint
    )
    drawContext.canvas.nativeCanvas.drawText(text, mid.x, mid.y, paint)
}
