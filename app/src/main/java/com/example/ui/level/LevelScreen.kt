package com.example.ui.level

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.Surface
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ExposureZero
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.ui.components.InstrumentCard
import com.example.ui.components.StatusPill
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.sqrt
import kotlin.math.tan

private enum class LevelMode(val label: String) {
    SURFACE("Superficie 2D"),
    HORIZONTAL("Horizontal"),
    VERTICAL("Plomada"),
    ANGLE("Ángulo")
}

private enum class SlopeUnit(val label: String) {
    DEGREES("Grados (°)"),
    PERCENT("Pendiente (%)"),
    RATIO("mm/m")
}

private fun formatAngle(deg: Float, unit: SlopeUnit): String {
    val clamped = deg.coerceIn(-89.5f, 89.5f)
    return when (unit) {
        SlopeUnit.DEGREES -> String.format(Locale.US, "%+.1f°", deg)
        SlopeUnit.PERCENT -> {
            val pct = tan(clamped * PI / 180.0) * 100.0
            String.format(Locale.US, "%+.1f%%", pct)
        }
        SlopeUnit.RATIO -> {
            val mmPerM = tan(clamped * PI / 180.0) * 1000.0
            String.format(Locale.US, "%+.0f mm/m", mmPerM)
        }
    }
}

@Composable
fun LevelScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val haptic = LocalHapticFeedback.current

    val sensorManager = remember { context.getSystemService(Context.SENSOR_SERVICE) as SensorManager }
    val gravitySensor = remember { sensorManager.getDefaultSensor(Sensor.TYPE_GRAVITY) }
    val accelSensor = remember { sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) }
    val activeSensor = gravitySensor ?: accelSensor
    val hasSensor = activeSensor != null

    var selectedMode by remember { mutableStateOf(LevelMode.SURFACE) }
    var slopeUnit by remember { mutableStateOf(SlopeUnit.DEGREES) }
    var hapticOnLevel by remember { mutableStateOf(true) }
    var isFrozen by remember { mutableStateOf(false) }

    var rawPitchDeg by remember { mutableFloatStateOf(0f) }
    var rawRollDeg by remember { mutableFloatStateOf(0f) }
    var zeroOffsetPitch by remember { mutableFloatStateOf(0f) }
    var zeroOffsetRoll by remember { mutableFloatStateOf(0f) }

    var wasLevel by remember { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner, activeSensor, isFrozen, hapticOnLevel, selectedMode) {
        if (activeSensor == null || isFrozen) return@DisposableEffect onDispose {}

        val filtered = FloatArray(3)
        var initialized = false

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                if (!initialized) {
                    filtered[0] = event.values[0]
                    filtered[1] = event.values[1]
                    filtered[2] = event.values[2]
                    initialized = true
                } else {
                    val alpha = 0.16f
                    filtered[0] += (event.values[0] - filtered[0]) * alpha
                    filtered[1] += (event.values[1] - filtered[1]) * alpha
                    filtered[2] += (event.values[2] - filtered[2]) * alpha
                }

                val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
                @Suppress("DEPRECATION")
                val rot = wm.defaultDisplay?.rotation ?: Surface.ROTATION_0
                val gx: Float
                val gy: Float
                val gz = filtered[2]
                when (rot) {
                    Surface.ROTATION_90 -> {
                        gx = -filtered[1]
                        gy = filtered[0]
                    }
                    Surface.ROTATION_180 -> {
                        gx = -filtered[0]
                        gy = -filtered[1]
                    }
                    Surface.ROTATION_270 -> {
                        gx = filtered[1]
                        gy = -filtered[0]
                    }
                    else -> {
                        gx = filtered[0]
                        gy = filtered[1]
                    }
                }

                val roll = Math.toDegrees(atan2(-gx.toDouble(), hypot(gy.toDouble(), gz.toDouble()))).toFloat()
                val pitch = Math.toDegrees(atan2(gy.toDouble(), sqrt((gx * gx + gz * gz).toDouble()))).toFloat()

                rawRollDeg = roll
                rawPitchDeg = pitch

                val effPitch = pitch - zeroOffsetPitch
                val effRoll = roll - zeroOffsetRoll
                val isNowLevel = when (selectedMode) {
                    LevelMode.SURFACE -> abs(effPitch) <= 0.6f && abs(effRoll) <= 0.6f
                    LevelMode.HORIZONTAL -> abs(effRoll) <= 0.6f
                    LevelMode.VERTICAL -> abs(effPitch) <= 0.6f
                    LevelMode.ANGLE -> abs(effRoll) <= 0.6f || abs(effPitch) <= 0.6f
                }
                if (isNowLevel && !wasLevel && hapticOnLevel) {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                }
                wasLevel = isNowLevel
            }

            override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit
        }

        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> sensorManager.registerListener(listener, activeSensor, SensorManager.SENSOR_DELAY_UI)
                Lifecycle.Event.ON_PAUSE -> sensorManager.unregisterListener(listener)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            sensorManager.registerListener(listener, activeSensor, SensorManager.SENSOR_DELAY_UI)
        }

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            sensorManager.unregisterListener(listener)
        }
    }

    val effPitch = rawPitchDeg - zeroOffsetPitch
    val effRoll = rawRollDeg - zeroOffsetRoll
    val isCalibrated = abs(zeroOffsetPitch) > 0.05f || abs(zeroOffsetRoll) > 0.05f

    val isLevelNow = when (selectedMode) {
        LevelMode.SURFACE -> abs(effPitch) <= 0.7f && abs(effRoll) <= 0.7f
        LevelMode.HORIZONTAL -> abs(effRoll) <= 0.7f
        LevelMode.VERTICAL -> abs(effPitch) <= 0.7f
        LevelMode.ANGLE -> abs(effRoll) <= 0.7f || abs(effPitch) <= 0.7f
    }

    val primaryColor = MaterialTheme.colorScheme.primary
    val levelColor by animateColorAsState(
        targetValue = if (isLevelNow) MaterialTheme.colorScheme.tertiary else primaryColor,
        label = "level_accent"
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Header bar with Back arrow
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("level_back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.cd_back),
                    tint = MaterialTheme.colorScheme.onBackground
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Nivel",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "Superficie, horizontal, plomada e inclinómetro",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            StatusPill(
                text = if (isLevelNow) "NIVELADO" else if (isFrozen) "RETENIDO" else "ACTIVO",
                accentColor = if (isFrozen) MaterialTheme.colorScheme.secondary else levelColor,
                modifier = Modifier.padding(end = 10.dp)
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 560.dp)
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (!hasSensor) {
                InstrumentCard(
                    containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.4f),
                    borderColor = MaterialTheme.colorScheme.error.copy(alpha = 0.5f)
                ) {
                    Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.WarningAmber, null, tint = MaterialTheme.colorScheme.error)
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "No se detectó acelerómetro ni sensor de gravedad en este dispositivo.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            // Mode selector
            InstrumentCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(6.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    LevelMode.entries.forEach { mode ->
                        val selected = selectedMode == mode
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (selected) MaterialTheme.colorScheme.primaryContainer
                                    else Color.Transparent
                                )
                                .border(
                                    width = if (selected) 1.dp else 0.dp,
                                    color = if (selected) primaryColor.copy(alpha = 0.6f) else Color.Transparent,
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .testTag("level_mode_${mode.name.lowercase()}")
                                .clickable { selectedMode = mode }
                                .padding(horizontal = 4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = when (mode) {
                                    LevelMode.SURFACE -> "2D"
                                    LevelMode.HORIZONTAL -> "Horiz."
                                    LevelMode.VERTICAL -> "Vert."
                                    LevelMode.ANGLE -> "Ángulo"
                                },
                                style = MaterialTheme.typography.labelLarge,
                                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            // Unit selector (Degrees / Percent / mm/m)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SlopeUnit.entries.forEach { unit ->
                    val selected = slopeUnit == unit
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (selected) MaterialTheme.colorScheme.secondaryContainer
                                else MaterialTheme.colorScheme.surface
                            )
                            .border(
                                width = 1.dp,
                                color = if (selected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outlineVariant,
                                shape = RoundedCornerShape(12.dp)
                            )
                            .clickable { slopeUnit = unit },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = unit.label,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
            }

            // Primary Instrument Display
            InstrumentCard(
                borderColor = if (isLevelNow) MaterialTheme.colorScheme.tertiary.copy(alpha = 0.65f)
                else MaterialTheme.colorScheme.outlineVariant
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    when (selectedMode) {
                        LevelMode.SURFACE -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .widthIn(max = 260.dp)
                                    .aspectRatio(1f),
                                contentAlignment = Alignment.Center
                            ) {
                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    val cx = size.width / 2f
                                    val cy = size.height / 2f
                                    val maxR = size.minDimension / 2f - 6.dp.toPx()

                                    // Background chamber
                                    drawCircle(color = Color(0xFF0B0E11), radius = maxR, center = Offset(cx, cy))
                                    // Concentric calibration rings
                                    listOf(1f, 0.72f, 0.45f, 0.22f).forEachIndexed { i, frac ->
                                        drawCircle(
                                            color = if (i == 3) levelColor.copy(alpha = 0.7f) else Color(0xFF334155),
                                            radius = maxR * frac,
                                            center = Offset(cx, cy),
                                            style = Stroke(width = if (i == 0 || i == 3) 2.dp.toPx() else 1.dp.toPx())
                                        )
                                    }
                                    drawLine(Color(0xFF334155), Offset(cx - maxR, cy), Offset(cx + maxR, cy), 1.dp.toPx())
                                    drawLine(Color(0xFF334155), Offset(cx, cy - maxR), Offset(cx, cy + maxR), 1.dp.toPx())

                                    // Bubble position
                                    val bubbleR = 18.dp.toPx()
                                    val travel = maxR - bubbleR - 4.dp.toPx()
                                    val bx = cx + (effRoll / 25f).coerceIn(-1f, 1f) * travel
                                    val by = cy - (effPitch / 25f).coerceIn(-1f, 1f) * travel
                                    drawCircle(color = levelColor, radius = bubbleR, center = Offset(bx, by))
                                    drawCircle(
                                        color = Color.White.copy(alpha = 0.55f),
                                        radius = 6.dp.toPx(),
                                        center = Offset(bx - 5.dp.toPx(), by - 5.dp.toPx())
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly
                            ) {
                                AxisReadout(label = "Eje X (Roll)", value = formatAngle(effRoll, slopeUnit), color = levelColor)
                                AxisReadout(label = "Eje Y (Pitch)", value = formatAngle(effPitch, slopeUnit), color = levelColor)
                            }
                        }

                        LevelMode.HORIZONTAL -> {
                            Text(
                                text = formatAngle(effRoll, slopeUnit),
                                style = MaterialTheme.typography.displayLarge,
                                color = levelColor
                            )
                            Spacer(modifier = Modifier.height(18.dp))
                            BubbleTubeBar(
                                angleDeg = effRoll,
                                isVertical = false,
                                bubbleColor = levelColor,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(64.dp)
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = if (abs(effRoll) <= 0.7f) "Superficie horizontal nivelada"
                                else if (effRoll > 0) "Inclina ligeramente hacia la izquierda"
                                else "Inclina ligeramente hacia la derecha",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        LevelMode.VERTICAL -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceEvenly
                            ) {
                                BubbleTubeBar(
                                    angleDeg = effPitch,
                                    isVertical = true,
                                    bubbleColor = levelColor,
                                    modifier = Modifier
                                        .width(68.dp)
                                        .height(230.dp)
                                )
                                Column(horizontalAlignment = Alignment.Start) {
                                    Text(
                                        text = "Plomada",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = formatAngle(effPitch, slopeUnit),
                                        style = MaterialTheme.typography.displayMedium,
                                        color = levelColor
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(
                                        text = if (abs(effPitch) <= 0.7f) "Alineado verticalmente"
                                        else if (effPitch > 0) "Inclina hacia atrás"
                                        else "Inclina hacia adelante",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        LevelMode.ANGLE -> {
                            val dominant = if (abs(effRoll) >= abs(effPitch)) effRoll else effPitch
                            val dominantLabel = if (abs(effRoll) >= abs(effPitch)) "Eje X (Inclinación lateral)" else "Eje Y (Inclinación frontal)"
                            Text(
                                text = dominantLabel,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = formatAngle(dominant, slopeUnit),
                                style = MaterialTheme.typography.displayLarge,
                                color = levelColor
                            )
                            Spacer(modifier = Modifier.height(14.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly
                            ) {
                                AxisReadout(label = "Horizontal", value = formatAngle(effRoll, slopeUnit), color = MaterialTheme.colorScheme.onSurface)
                                AxisReadout(label = "Vertical", value = formatAngle(effPitch, slopeUnit), color = MaterialTheme.colorScheme.onSurface)
                            }
                        }
                    }
                }
            }

            // Action Controls: Calibrate Zero / Reset / Hold
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        zeroOffsetPitch = rawPitchDeg
                        zeroOffsetRoll = rawRollDeg
                    },
                    modifier = Modifier
                        .weight(1.2f)
                        .height(48.dp)
                        .testTag("level_zero_button"),
                    colors = ButtonDefaults.buttonColors(containerColor = primaryColor)
                ) {
                    Icon(Icons.Rounded.ExposureZero, null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (isCalibrated) "Re-tarar 0°" else "Tarar a 0°", maxLines = 1)
                }
                OutlinedButton(
                    onClick = {
                        isFrozen = !isFrozen
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("level_hold_button")
                ) {
                    Icon(
                        imageVector = if (isFrozen) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (isFrozen) "Seguir" else "Retener", maxLines = 1)
                }
                if (isCalibrated) {
                    IconButton(
                        onClick = {
                            zeroOffsetPitch = 0f
                            zeroOffsetRoll = 0f
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        },
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainer)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Restablecer calibración",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            // Haptic feedback preference toggle
            InstrumentCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Vibration,
                        contentDescription = null,
                        tint = if (hapticOnLevel) primaryColor else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Vibrar al nivelar",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Pulso háptico al alcanzar ±0.6° del eje cero",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = hapticOnLevel,
                        onCheckedChange = { hapticOnLevel = it },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                            checkedTrackColor = primaryColor
                        )
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun BubbleTubeBar(
    angleDeg: Float,
    isVertical: Boolean,
    bubbleColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val corner = CornerRadius(size.minDimension / 2f, size.minDimension / 2f)
        drawRoundRect(color = Color(0xFF0B0E11), cornerRadius = corner)
        drawRoundRect(
            color = Color(0xFF334155),
            cornerRadius = corner,
            style = Stroke(width = 2.dp.toPx())
        )

        if (!isVertical) {
            val cy = size.height / 2f
            val cx = size.width / 2f
            val bubbleW = 54.dp.toPx()
            val travel = (size.width - bubbleW - 12.dp.toPx()) / 2f
            val bx = cx + (angleDeg / 25f).coerceIn(-1f, 1f) * travel
            // Center marker lines
            drawLine(Color(0xFF64748B), Offset(cx - 28.dp.toPx(), 6.dp.toPx()), Offset(cx - 28.dp.toPx(), size.height - 6.dp.toPx()), 2.dp.toPx())
            drawLine(Color(0xFF64748B), Offset(cx + 28.dp.toPx(), 6.dp.toPx()), Offset(cx + 28.dp.toPx(), size.height - 6.dp.toPx()), 2.dp.toPx())
            // Bubble
            drawRoundRect(
                color = bubbleColor,
                topLeft = Offset(bx - bubbleW / 2f, 8.dp.toPx()),
                size = Size(bubbleW, size.height - 16.dp.toPx()),
                cornerRadius = CornerRadius((size.height - 16.dp.toPx()) / 2f),
            )
            drawLine(
                color = Color.White.copy(alpha = 0.5f),
                start = Offset(bx - bubbleW * 0.28f, 16.dp.toPx()),
                end = Offset(bx + bubbleW * 0.28f, 16.dp.toPx()),
                strokeWidth = 3.dp.toPx(),
                cap = StrokeCap.Round
            )
        } else {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val bubbleH = 54.dp.toPx()
            val travel = (size.height - bubbleH - 12.dp.toPx()) / 2f
            val by = cy - (angleDeg / 25f).coerceIn(-1f, 1f) * travel
            drawLine(Color(0xFF64748B), Offset(6.dp.toPx(), cy - 28.dp.toPx()), Offset(size.width - 6.dp.toPx(), cy - 28.dp.toPx()), 2.dp.toPx())
            drawLine(Color(0xFF64748B), Offset(6.dp.toPx(), cy + 28.dp.toPx()), Offset(size.width - 6.dp.toPx(), cy + 28.dp.toPx()), 2.dp.toPx())
            drawRoundRect(
                color = bubbleColor,
                topLeft = Offset(8.dp.toPx(), by - bubbleH / 2f),
                size = Size(size.width - 16.dp.toPx(), bubbleH),
                cornerRadius = CornerRadius((size.width - 16.dp.toPx()) / 2f)
            )
            drawLine(
                color = Color.White.copy(alpha = 0.5f),
                start = Offset(16.dp.toPx(), by - bubbleH * 0.28f),
                end = Offset(16.dp.toPx(), by + bubbleH * 0.28f),
                strokeWidth = 3.dp.toPx(),
                cap = StrokeCap.Round
            )
        }
    }
}

@Composable
private fun AxisReadout(
    label: String,
    value: String,
    color: Color
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge,
            color = color
        )
    }
}
