package com.example.ui.measure

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.RestartAlt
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
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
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
import com.example.data.ExportUtils
import com.example.data.MeasureMode
import com.example.data.MeasurementRecord
import com.example.ui.components.InstrumentCard
import com.example.ui.components.StatusPill
import com.example.ui.components.ToolsLogTopBar
import com.example.utils.ImageUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

private data class RefPreset(val label: String, val sizeMm: Double)

private val OBJECT_REF_PRESETS = listOf(
    RefPreset("Tarjeta (85.6 mm)", 85.6),
    RefPreset("Tarjeta ancho (54 mm)", 53.98),
    RefPreset("Hoja A4 (210 mm)", 210.0),
    RefPreset("Hoja A4 alto (297 mm)", 297.0),
    RefPreset("Moneda 1€ (23.3 mm)", 23.25),
    RefPreset("Quarter US (24.3 mm)", 24.26)
)

private val DISTANCE_REF_PRESETS = listOf(
    RefPreset("Puerta (200 cm)", 2000.0),
    RefPreset("Persona (170 cm)", 1700.0),
    RefPreset("Hoja A4 (29.7 cm)", 297.0),
    RefPreset("Tarjeta (8.56 cm)", 85.6),
    RefPreset("Auto alto (150 cm)", 1500.0)
)

private enum class ActiveHandle { REF_START, REF_END, TARGET_START, TARGET_END }

private enum class DisplayUnit(val code: String, val fromMm: Double) {
    MM("mm", 1.0),
    CM("cm", 0.1),
    M("m", 0.001),
    IN("in", 1.0 / 25.4)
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

    val deviceFocal35mm = remember { ImageUtils.getDeviceFocalLength35mm(context) }

    var mode by remember { mutableStateOf(MeasureMode.OBJECT) }
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var pendingCaptureUri by remember { mutableStateOf<Uri?>(null) }

    var refName by remember { mutableStateOf(OBJECT_REF_PRESETS.first().label) }
    var refSizeMm by remember { mutableDoubleStateOf(OBJECT_REF_PRESETS.first().sizeMm) }
    var focal35mm by remember { mutableDoubleStateOf(deviceFocal35mm) }
    var displayUnit by remember { mutableStateOf(DisplayUnit.CM) }

    // Normalized image coordinates (0f..1f) so measurements stay exact under zoom/resize!
    var refStart by remember { mutableStateOf(Offset(0.20f, 0.58f)) }
    var refEnd by remember { mutableStateOf(Offset(0.50f, 0.58f)) }
    var targetStart by remember { mutableStateOf(Offset(0.25f, 0.36f)) }
    var targetEnd by remember { mutableStateOf(Offset(0.75f, 0.36f)) }

    var viewZoom by remember { mutableFloatStateOf(1f) }
    var viewPan by remember { mutableStateOf(Offset.Zero) }
    var draggingHandle by remember { mutableStateOf<ActiveHandle?>(null) }

    var showCustomRefDialog by remember { mutableStateOf(false) }
    var showSaveDialog by remember { mutableStateOf(false) }
    var showFocalDialog by remember { mutableStateOf(false) }

    fun loadUri(uri: Uri) {
        scope.launch {
            val loaded = withContext(Dispatchers.IO) {
                ImageUtils.decodeOrientedBitmap(context, uri, maxDim = 1800)
            }
            if (loaded != null) {
                bitmap = loaded
                viewZoom = 1f
                viewPan = Offset.Zero
                refStart = Offset(0.22f, 0.60f)
                refEnd = Offset(0.52f, 0.60f)
                targetStart = Offset(0.24f, 0.36f)
                targetEnd = Offset(0.76f, 0.36f)
            } else {
                onShowMessage("No se pudo cargar la imagen")
            }
        }
    }

    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) loadUri(uri)
    }

    val takePictureLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingCaptureUri
        if (success && uri != null) {
            loadUri(uri)
        }
    }

    fun launchCameraCapture() {
        try {
            val dir = File(context.cacheDir, "photos").apply { mkdirs() }
            val file = File(dir, "toolslog_${System.currentTimeMillis()}.jpg")
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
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

    // Calculate live metric in millimeters directly in original image pixel space
    val imageWidthPx = bitmap?.width?.toDouble() ?: 0.0
    val imageHeightPx = bitmap?.height?.toDouble() ?: 0.0
    val refPx = if (imageWidthPx > 0 && imageHeightPx > 0) {
        hypot(
            (refEnd.x - refStart.x) * imageWidthPx,
            (refEnd.y - refStart.y) * imageHeightPx
        )
    } else 0.0
    val targetPx = if (imageWidthPx > 0 && imageHeightPx > 0) {
        hypot(
            (targetEnd.x - targetStart.x) * imageWidthPx,
            (targetEnd.y - targetStart.y) * imageHeightPx
        )
    } else 0.0

    val calculatedMm: Double? = when (mode) {
        MeasureMode.OBJECT -> {
            if (refPx > 1.0 && refSizeMm > 0.0) (targetPx / refPx) * refSizeMm else null
        }
        MeasureMode.DISTANCE -> {
            // Pinhole camera model: d = (realSize * f_px) / objectSpanPx
            // where f_px = (focal35mm / 43.2666mm) * imageDiagonalPx
            if (refPx > 1.0 && refSizeMm > 0.0 && imageWidthPx > 0 && imageHeightPx > 0) {
                val diagPx = hypot(imageWidthPx, imageHeightPx)
                val focalPx = (focal35mm / 43.2666) * diagPx
                (refSizeMm * focalPx) / refPx
            } else null
        }
    }

    val displayValue = calculatedMm?.let { it * displayUnit.fromMm }
    val primaryColor = MaterialTheme.colorScheme.primary
    val refColor = MaterialTheme.colorScheme.tertiary // Emerald green
    val targetColor = MaterialTheme.colorScheme.secondary // Ice cyan

    Column(modifier = modifier.fillMaxSize()) {
        ToolsLogTopBar(
            toolTitle = stringResource(R.string.measure_title),
            toolSubtitle = if (mode == MeasureMode.OBJECT) "Calibración por referencia" else "Distancia estimada a cámara",
            historyCount = historyCount,
            onOpenHistory = onOpenHistory,
            trailingAction = {
                if (bitmap != null) {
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

        // Mode switcher (Objeto | Distancia) + Result header when photo loaded
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            MeasureMode.entries.forEach { m ->
                val selected = mode == m
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (selected) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surface
                        )
                        .border(
                            width = 1.dp,
                            color = if (selected) primaryColor else MaterialTheme.colorScheme.outlineVariant,
                            shape = RoundedCornerShape(12.dp)
                        )
                        .testTag("measure_mode_${m.name.lowercase()}")
                        .clickable {
                            mode = m
                            val presets = if (m == MeasureMode.OBJECT) OBJECT_REF_PRESETS else DISTANCE_REF_PRESETS
                            refName = presets.first().label
                            refSizeMm = presets.first().sizeMm
                            displayUnit = if (m == MeasureMode.DISTANCE) DisplayUnit.M else DisplayUnit.CM
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (m == MeasureMode.OBJECT) stringResource(R.string.measure_mode_object)
                        else stringResource(R.string.measure_mode_distance),
                        style = MaterialTheme.typography.labelLarge,
                        color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        if (bitmap == null) {
            // Empty / onboarding state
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
                        .size(84.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .border(2.dp, primaryColor.copy(alpha = 0.5f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SquareFoot,
                        contentDescription = null,
                        tint = primaryColor,
                        modifier = Modifier.size(40.dp)
                    )
                }
                Spacer(modifier = Modifier.height(20.dp))
                Text(
                    text = stringResource(R.string.measure_empty_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.measure_empty_body),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(26.dp))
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
                        Text(stringResource(R.string.measure_take_photo), maxLines = 1)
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
                        Text(stringResource(R.string.measure_pick_photo), maxLines = 1)
                    }
                }
            }
        } else {
            val loadedBitmap = bitmap!!
            val density = LocalDensity.current

            // Measurement readout banner
            InstrumentCard(
                modifier = Modifier.padding(horizontal = 16.dp),
                borderColor = if (mode == MeasureMode.OBJECT) targetColor.copy(alpha = 0.5f) else refColor.copy(alpha = 0.5f)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            text = if (mode == MeasureMode.OBJECT) stringResource(R.string.measure_result_object)
                            else stringResource(R.string.measure_result_distance),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = displayValue?.let { ExportUtils.formatMeasurementValue(it, displayUnit.code) } ?: "—",
                            style = MaterialTheme.typography.headlineMedium,
                            color = if (mode == MeasureMode.OBJECT) targetColor else refColor,
                            modifier = Modifier.testTag("measure_result_text")
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        DisplayUnit.entries.forEach { u ->
                            val sel = displayUnit == u
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (sel) MaterialTheme.colorScheme.surfaceContainerHigh else Color.Transparent)
                                    .border(
                                        1.dp,
                                        if (sel) primaryColor else MaterialTheme.colorScheme.outlineVariant,
                                        RoundedCornerShape(10.dp)
                                    )
                                    .clickable { displayUnit = u },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = u.code,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal,
                                    color = if (sel) primaryColor else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Interactive zoomable measurement canvas with 3x precision corner loupe
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 16.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color(0xFF07090B))
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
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

                fun screenDeltaToNorm(delta: Offset): Offset {
                    return Offset(
                        x = delta.x / (baseW * viewZoom),
                        y = delta.y / (baseH * viewZoom)
                    )
                }

                val touchRadiusPx = with(density) { 28.dp.toPx() }

                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(boxW, boxH, mode, viewZoom, viewPan) {
                            detectDragGestures(
                                onDragStart = { startPos ->
                                    val candidates = buildList {
                                        add(ActiveHandle.REF_START to normToScreen(refStart))
                                        add(ActiveHandle.REF_END to normToScreen(refEnd))
                                        if (mode == MeasureMode.OBJECT) {
                                            add(ActiveHandle.TARGET_START to normToScreen(targetStart))
                                            add(ActiveHandle.TARGET_END to normToScreen(targetEnd))
                                        }
                                    }
                                    val nearest = candidates.minByOrNull { (_, pt) ->
                                        hypot(pt.x - startPos.x, pt.y - startPos.y)
                                    }
                                    draggingHandle = if (nearest != null &&
                                        hypot(nearest.second.x - startPos.x, nearest.second.y - startPos.y) <= touchRadiusPx
                                    ) {
                                        nearest.first
                                    } else {
                                        null
                                    }
                                },
                                onDragEnd = { draggingHandle = null },
                                onDragCancel = { draggingHandle = null },
                                onDrag = { change, dragAmount ->
                                    val handle = draggingHandle
                                    if (handle != null) {
                                        change.consume()
                                        val dn = screenDeltaToNorm(dragAmount)
                                        when (handle) {
                                            ActiveHandle.REF_START -> refStart = Offset((refStart.x + dn.x).coerceIn(0f, 1f), (refStart.y + dn.y).coerceIn(0f, 1f))
                                            ActiveHandle.REF_END -> refEnd = Offset((refEnd.x + dn.x).coerceIn(0f, 1f), (refEnd.y + dn.y).coerceIn(0f, 1f))
                                            ActiveHandle.TARGET_START -> targetStart = Offset((targetStart.x + dn.x).coerceIn(0f, 1f), (targetStart.y + dn.y).coerceIn(0f, 1f))
                                            ActiveHandle.TARGET_END -> targetEnd = Offset((targetEnd.x + dn.x).coerceIn(0f, 1f), (targetEnd.y + dn.y).coerceIn(0f, 1f))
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
                                if (zoom != 1f && draggingHandle == null) {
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
                    // Draw photo transformed with current zoom & pan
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

                    val refS = normToScreen(refStart)
                    val refE = normToScreen(refEnd)
                    // Draw reference calibration line (emerald green)
                    drawLine(
                        color = Color.Black.copy(alpha = 0.55f),
                        start = refS,
                        end = refE,
                        strokeWidth = 6.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        color = refColor,
                        start = refS,
                        end = refE,
                        strokeWidth = 3.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                    drawHandle(refS, refColor, "R1", draggingHandle == ActiveHandle.REF_START)
                    drawHandle(refE, refColor, "R2", draggingHandle == ActiveHandle.REF_END)

                    // Draw target measurement line in Object mode (ice cyan)
                    if (mode == MeasureMode.OBJECT) {
                        val tS = normToScreen(targetStart)
                        val tE = normToScreen(targetEnd)
                        drawLine(
                            color = Color.Black.copy(alpha = 0.55f),
                            start = tS,
                            end = tE,
                            strokeWidth = 6.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                        drawLine(
                            color = targetColor,
                            start = tS,
                            end = tE,
                            strokeWidth = 3.dp.toPx(),
                            cap = StrokeCap.Round,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 8f))
                        )
                        drawHandle(tS, targetColor, "M1", draggingHandle == ActiveHandle.TARGET_START)
                        drawHandle(tE, targetColor, "M2", draggingHandle == ActiveHandle.TARGET_END)

                        // Floating inline label at midpoint
                        displayValue?.let { valNum ->
                            val mid = Offset((tS.x + tE.x) / 2f, (tS.y + tE.y) / 2f - 18.dp.toPx())
                            val text = ExportUtils.formatMeasurementValue(valNum, displayUnit.code)
                            val paint = android.graphics.Paint().apply {
                                color = android.graphics.Color.WHITE
                                textSize = 14.dp.toPx()
                                isFakeBoldText = true
                                isAntiAlias = true
                                textAlign = android.graphics.Paint.Align.CENTER
                            }
                            val bgPaint = android.graphics.Paint().apply {
                                color = android.graphics.Color.argb(215, 8, 45, 66)
                                isAntiAlias = true
                            }
                            val tw = paint.measureText(text)
                            drawContext.canvas.nativeCanvas.drawRoundRect(
                                mid.x - tw / 2f - 14f,
                                mid.y - 28f,
                                mid.x + tw / 2f + 14f,
                                mid.y + 12f,
                                12f,
                                12f,
                                bgPaint
                            )
                            drawContext.canvas.nativeCanvas.drawText(text, mid.x, mid.y, paint)
                        }
                    }

                    // 3x Precision Magnifier Loupe in top-right corner when dragging any handle
                    draggingHandle?.let { handle ->
                        val normPt = when (handle) {
                            ActiveHandle.REF_START -> refStart
                            ActiveHandle.REF_END -> refEnd
                            ActiveHandle.TARGET_START -> targetStart
                            ActiveHandle.TARGET_END -> targetEnd
                        }
                        val loupeRadius = 46.dp.toPx()
                        val loupeCenter = Offset(size.width - loupeRadius - 12.dp.toPx(), loupeRadius + 12.dp.toPx())
                        val srcSize = (min(loadedBitmap.width, loadedBitmap.height) * 0.16f).roundToInt().coerceAtLeast(32)
                        val srcCenterX = (normPt.x * loadedBitmap.width).roundToInt()
                        val srcCenterY = (normPt.y * loadedBitmap.height).roundToInt()
                        val srcLeft = (srcCenterX - srcSize / 2).coerceIn(0, (loadedBitmap.width - srcSize).coerceAtLeast(0))
                        val srcTop = (srcCenterY - srcSize / 2).coerceIn(0, (loadedBitmap.height - srcSize).coerceAtLeast(0))
                        val actualW = min(srcSize, loadedBitmap.width - srcLeft).coerceAtLeast(1)
                        val actualH = min(srcSize, loadedBitmap.height - srcTop).coerceAtLeast(1)

                        val accent = if (handle == ActiveHandle.REF_START || handle == ActiveHandle.REF_END) refColor else targetColor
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

                StatusPill(
                    text = if (mode == MeasureMode.OBJECT) "Verde: ref · Cian: objetivo" else "Verde: obj. conocido",
                    accentColor = primaryColor,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(10.dp),
                    leadingDot = false
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Controls deck
            InstrumentCard(
                modifier = Modifier
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 10.dp)
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    // Preset chips
                    val presets = if (mode == MeasureMode.OBJECT) OBJECT_REF_PRESETS else DISTANCE_REF_PRESETS
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        presets.forEach { preset ->
                            val selected = refName == preset.label
                            Box(
                                modifier = Modifier
                                    .height(44.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.surfaceContainer)
                                    .border(
                                        1.dp,
                                        if (selected) refColor else MaterialTheme.colorScheme.outlineVariant,
                                        RoundedCornerShape(10.dp)
                                    )
                                    .clickable {
                                        refName = preset.label
                                        refSizeMm = preset.sizeMm
                                    }
                                    .padding(horizontal = 12.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = preset.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (selected) refColor else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .height(44.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainer)
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp))
                                .clickable { showCustomRefDialog = true }
                                .padding(horizontal = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = stringResource(R.string.measure_custom),
                                style = MaterialTheme.typography.labelMedium,
                                color = primaryColor
                            )
                        }
                        if (mode == MeasureMode.DISTANCE) {
                            Box(
                                modifier = Modifier
                                    .height(44.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainer)
                                    .border(1.dp, primaryColor.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                                    .clickable { showFocalDialog = true }
                                    .padding(horizontal = 12.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = String.format(Locale.US, "Focal %.0fmm", focal35mm),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = primaryColor
                                )
                            }
                        }
                    }

                    // Bottom action buttons: New Photo + Save to History
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                        ) {
                            Icon(Icons.Rounded.PhotoLibrary, null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Foto", maxLines = 1)
                        }
                        OutlinedButton(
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
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Cámara", maxLines = 1)
                        }
                        Button(
                            onClick = { showSaveDialog = true },
                            enabled = displayValue != null && displayValue > 0.0,
                            modifier = Modifier
                                .weight(1.3f)
                                .height(48.dp)
                                .testTag("measure_save_button"),
                            colors = ButtonDefaults.buttonColors(containerColor = primaryColor)
                        ) {
                            Icon(Icons.Rounded.BookmarkAdd, null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.measure_save_log), maxLines = 1)
                        }
                    }
                }
            }
        }
    }

    if (showCustomRefDialog) {
        var customName by remember { mutableStateOf("Referencia") }
        var customMm by remember { mutableStateOf(String.format(Locale.US, "%.1f", refSizeMm)) }
        AlertDialog(
            onDismissRequest = { showCustomRefDialog = false },
            title = { Text(stringResource(R.string.measure_ref_size)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = customName,
                        onValueChange = { customName = it },
                        label = { Text("Nombre") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = customMm,
                        onValueChange = { customMm = it },
                        label = { Text("Tamaño real en milímetros (mm)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val parsed = customMm.replace(',', '.').toDoubleOrNull()
                        if (parsed != null && parsed > 0.0) {
                            refSizeMm = parsed
                            refName = "${customName.trim().ifBlank { "Personalizado" }} (${String.format(Locale.US, "%.1f", parsed)} mm)"
                            showCustomRefDialog = false
                        }
                    }
                ) {
                    Text("Aplicar")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCustomRefDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    if (showFocalDialog) {
        var focalInput by remember { mutableStateOf(String.format(Locale.US, "%.1f", focal35mm)) }
        AlertDialog(
            onDismissRequest = { showFocalDialog = false },
            title = { Text(stringResource(R.string.measure_focal_label)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Ajusta la distancia focal equivalente a 35mm de la cámara utilizada (por defecto detectada automáticamente del dispositivo).",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = focalInput,
                        onValueChange = { focalInput = it },
                        label = { Text("Focal equiv. 35mm (mm)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val parsed = focalInput.replace(',', '.').toDoubleOrNull()
                        if (parsed != null && parsed in 12.0..200.0) {
                            focal35mm = parsed
                            showFocalDialog = false
                        }
                    }
                ) { Text("Aplicar") }
            },
            dismissButton = {
                TextButton(onClick = { showFocalDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    if (showSaveDialog && displayValue != null) {
        var labelInput by remember {
            mutableStateOf(if (mode == MeasureMode.DISTANCE) "Distancia estimada" else "Medida de objeto")
        }
        var noteInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showSaveDialog = false },
            title = { Text(stringResource(R.string.measure_save_dialog_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = ExportUtils.formatMeasurementValue(displayValue, displayUnit.code),
                        style = MaterialTheme.typography.headlineMedium,
                        color = primaryColor
                    )
                    Text(
                        text = "Referencia: $refName",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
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
                                mode = mode.name,
                                value = displayValue,
                                unit = displayUnit.code,
                                referenceName = refName,
                                referenceRealSizeMm = refSizeMm,
                                focalLength35mm = if (mode == MeasureMode.DISTANCE) focal35mm else null,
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

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawHandle(
    center: Offset,
    color: Color,
    tag: String,
    active: Boolean
) {
    val outer = if (active) 19.dp.toPx() else 14.dp.toPx()
    drawCircle(color = color.copy(alpha = if (active) 0.35f else 0.2f), radius = outer + 6.dp.toPx(), center = center)
    drawCircle(color = Color(0xFF0E1114), radius = outer, center = center)
    drawCircle(color = color, radius = outer, center = center, style = Stroke(2.5.dp.toPx()))
    drawCircle(color = color, radius = 3.5.dp.toPx(), center = center)
    val paint = android.graphics.Paint().apply {
        this.color = android.graphics.Color.WHITE
        textSize = 10.dp.toPx()
        isFakeBoldText = true
        isAntiAlias = true
        textAlign = android.graphics.Paint.Align.CENTER
    }
    drawContext.canvas.nativeCanvas.drawText(tag, center.x, center.y - outer - 6.dp.toPx(), paint)
}
