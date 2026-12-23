package com.example.ui.compass

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.Surface
import android.view.WindowManager
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.ui.components.InstrumentCard
import com.example.ui.components.StatusPill
import com.example.ui.components.ToolsLogTopBar
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private val NorthRed = Color(0xFFEF4444)
private val NorthRedLight = Color(0xFFF87171)
private val NorthRedDark = Color(0xFFDC2626)

private fun normalizeDeg(angle: Float): Float {
    var a = angle % 360f
    if (a < 0f) a += 360f
    return a
}

private fun shortestDeltaDeg(from: Float, to: Float): Float {
    var diff = (to - from + 540f) % 360f - 180f
    if (diff < -180f) diff += 360f
    return diff
}

private fun cardinalFullSpanish(deg: Float): String {
    val dirs = listOf(
        "NORTE",
        "NORESTE",
        "ESTE",
        "SURESTE",
        "SUR",
        "SUROESTE",
        "OESTE",
        "NOROESTE"
    )
    val index = (((normalizeDeg(deg) + 22.5f) / 45f).toInt()) % 8
    return dirs[index]
}

@Composable
fun CompassScreen(
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val haptic = LocalHapticFeedback.current

    val sensorManager = remember { context.getSystemService(Context.SENSOR_SERVICE) as SensorManager }
    val rotationVectorSensor = remember { sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR) }
    val accelerometerSensor = remember { sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) }
    val magnetometerSensor = remember { sensorManager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD) }
    val hasCompassSensor = rotationVectorSensor != null || (accelerometerSensor != null && magnetometerSensor != null)

    var azimuthDeg by remember { mutableFloatStateOf(0f) }
    var accuracyLevel by remember { mutableIntStateOf(SensorManager.SENSOR_STATUS_ACCURACY_HIGH) }
    var lastAlignedNorth by remember { mutableIntStateOf(0) }

    DisposableEffect(lifecycleOwner, hasCompassSensor) {
        if (!hasCompassSensor) return@DisposableEffect onDispose {}

        val accelReading = FloatArray(3)
        val magnetReading = FloatArray(3)
        var hasAccel = false
        var hasMagnet = false
        val rotationMatrix = FloatArray(9)
        val remappedMatrix = FloatArray(9)
        val orientation = FloatArray(3)
        var initialized = false

        fun updateOrientation(rawMatrix: FloatArray) {
            val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            @Suppress("DEPRECATION")
            val rotation = wm.defaultDisplay?.rotation ?: Surface.ROTATION_0
            val (axisX, axisY) = when (rotation) {
                Surface.ROTATION_90 -> SensorManager.AXIS_Y to SensorManager.AXIS_MINUS_X
                Surface.ROTATION_180 -> SensorManager.AXIS_MINUS_X to SensorManager.AXIS_MINUS_Y
                Surface.ROTATION_270 -> SensorManager.AXIS_MINUS_Y to SensorManager.AXIS_X
                else -> SensorManager.AXIS_X to SensorManager.AXIS_Y
            }
            SensorManager.remapCoordinateSystem(rawMatrix, axisX, axisY, remappedMatrix)
            SensorManager.getOrientation(remappedMatrix, orientation)

            val rawAzimuth = normalizeDeg(Math.toDegrees(orientation[0].toDouble()).toFloat())
            if (!initialized) {
                azimuthDeg = rawAzimuth
                initialized = true
            } else {
                val delta = shortestDeltaDeg(azimuthDeg, rawAzimuth)
                azimuthDeg = normalizeDeg(azimuthDeg + delta * 0.18f)
            }

            val alignedNow = if (azimuthDeg <= 4f || azimuthDeg >= 356f) 1 else 0
            if (alignedNow == 1 && lastAlignedNorth == 0) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            }
            lastAlignedNorth = alignedNow
        }

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                when (event.sensor.type) {
                    Sensor.TYPE_ROTATION_VECTOR -> {
                        SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)
                        updateOrientation(rotationMatrix)
                    }
                    Sensor.TYPE_ACCELEROMETER -> {
                        System.arraycopy(event.values, 0, accelReading, 0, 3)
                        hasAccel = true
                        if (hasMagnet && rotationVectorSensor == null) {
                            if (SensorManager.getRotationMatrix(rotationMatrix, null, accelReading, magnetReading)) {
                                updateOrientation(rotationMatrix)
                            }
                        }
                    }
                    Sensor.TYPE_MAGNETIC_FIELD -> {
                        System.arraycopy(event.values, 0, magnetReading, 0, 3)
                        hasMagnet = true
                        if (hasAccel && rotationVectorSensor == null) {
                            if (SensorManager.getRotationMatrix(rotationMatrix, null, accelReading, magnetReading)) {
                                updateOrientation(rotationMatrix)
                            }
                        }
                    }
                }
            }

            override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) {
                if (sensor.type == Sensor.TYPE_MAGNETIC_FIELD || sensor.type == Sensor.TYPE_ROTATION_VECTOR) {
                    accuracyLevel = accuracy
                }
            }
        }

        fun register() {
            rotationVectorSensor?.let {
                sensorManager.registerListener(listener, it, SensorManager.SENSOR_DELAY_UI)
            } ?: run {
                accelerometerSensor?.let { sensorManager.registerListener(listener, it, SensorManager.SENSOR_DELAY_UI) }
                magnetometerSensor?.let { sensorManager.registerListener(listener, it, SensorManager.SENSOR_DELAY_UI) }
            }
        }

        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> register()
                Lifecycle.Event.ON_PAUSE -> sensorManager.unregisterListener(listener)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            register()
        }

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            sensorManager.unregisterListener(listener)
        }
    }

    val roundedDeg = azimuthDeg.roundToInt() % 360
    val isPointingNorth = roundedDeg <= 8 || roundedDeg >= 352
    val needsCalibration = accuracyLevel == SensorManager.SENSOR_STATUS_UNRELIABLE ||
        accuracyLevel == SensorManager.SENSOR_STATUS_ACCURACY_LOW

    val headingAccent by animateColorAsState(
        targetValue = if (isPointingNorth) NorthRed else MaterialTheme.colorScheme.primary,
        label = "heading_accent"
    )
    val ringBorderColor by animateColorAsState(
        targetValue = if (isPointingNorth) NorthRed.copy(alpha = 0.8f) else Color(0xFF2E3846),
        label = "ring_border"
    )
    val dialBg = MaterialTheme.colorScheme.surfaceContainer

    Column(
        modifier = modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        ToolsLogTopBar(
            toolTitle = stringResource(R.string.compass_title),
            toolSubtitle = if (hasCompassSensor) "Norte magnético" else "Sin sensor magnético"
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .widthIn(max = 520.dp)
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceEvenly
        ) {
            if (!hasCompassSensor) {
                InstrumentCard(
                    containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                    borderColor = NorthRed.copy(alpha = 0.55f)
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = NorthRed,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.compass_no_sensor),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            // Simple, clear primary heading readout
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = String.format(Locale.US, "%03d°", roundedDeg),
                    style = MaterialTheme.typography.displayLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.testTag("compass_azimuth_text")
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = cardinalFullSpanish(azimuthDeg),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = headingAccent
                )
                Spacer(modifier = Modifier.height(8.dp))
                if (isPointingNorth) {
                    StatusPill(
                        text = "APUNTANDO AL NORTE",
                        accentColor = NorthRed
                    )
                } else if (needsCalibration) {
                    StatusPill(
                        text = "Calibra moviendo en forma de 8",
                        accentColor = MaterialTheme.colorScheme.primary
                    )
                } else {
                    Spacer(modifier = Modifier.height(26.dp))
                }
            }

            // Minimalist, bold classic compass dial with unmistakable red North needle
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 320.dp)
                    .aspectRatio(1f)
                    .padding(4.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    val center = Offset(cx, cy)
                    val outerRadius = size.minDimension / 2f - 10.dp.toPx()

                    // Dial plate
                    drawCircle(
                        color = dialBg,
                        radius = outerRadius,
                        center = center
                    )
                    drawCircle(
                        color = ringBorderColor,
                        radius = outerRadius,
                        center = center,
                        style = Stroke(width = 3.dp.toPx())
                    )

                    // Fixed top indicator showing where the phone points
                    val topPointer = Path().apply {
                        moveTo(cx, cy - outerRadius + 8.dp.toPx())
                        lineTo(cx - 8.dp.toPx(), cy - outerRadius - 8.dp.toPx())
                        lineTo(cx + 8.dp.toPx(), cy - outerRadius - 8.dp.toPx())
                        close()
                    }
                    drawPath(
                        path = topPointer,
                        color = if (isPointingNorth) NorthRed else Color(0xFFF1F5F9)
                    )

                    // Rotating rose + bold magnetic needle pointing straight to North (0°)
                    rotate(degrees = -azimuthDeg, pivot = center) {
                        val tickOuter = outerRadius - 12.dp.toPx()

                        // Subtle 30° graduation ticks (clean, low-clutter)
                        for (deg in 0 until 360 step 30) {
                            val rad = (deg - 90.0) * PI / 180.0
                            val isCardinal = deg % 90 == 0
                            val len = if (isCardinal) 18.dp.toPx() else 10.dp.toPx()
                            val start = Offset(
                                cx + ((tickOuter - len) * cos(rad)).toFloat(),
                                cy + ((tickOuter - len) * sin(rad)).toFloat()
                            )
                            val end = Offset(
                                cx + (tickOuter * cos(rad)).toFloat(),
                                cy + (tickOuter * sin(rad)).toFloat()
                            )
                            drawLine(
                                color = when {
                                    deg == 0 -> NorthRed
                                    isCardinal -> Color(0xFFE2E8F0)
                                    else -> Color(0xFF475569)
                                },
                                start = start,
                                end = end,
                                strokeWidth = when {
                                    deg == 0 -> 4.dp.toPx()
                                    isCardinal -> 3.dp.toPx()
                                    else -> 1.8.dp.toPx()
                                },
                                cap = StrokeCap.Round
                            )
                        }

                        // Highlight circle behind bold red "N"
                        val labelRadius = tickOuter - 34.dp.toPx()
                        val northCenter = Offset(cx, cy - labelRadius)
                        drawCircle(
                            color = NorthRed,
                            radius = 16.dp.toPx(),
                            center = northCenter
                        )

                        // Bold cardinal labels (N / E / S / O)
                        val textPaint = android.graphics.Paint().apply {
                            textAlign = android.graphics.Paint.Align.CENTER
                            textSize = 20.dp.toPx()
                            isFakeBoldText = true
                            isAntiAlias = true
                        }
                        val cardinals = listOf(0 to "N", 90 to "E", 180 to "S", 270 to "O")
                        cardinals.forEach { (deg, label) ->
                            val rad = (deg - 90.0) * PI / 180.0
                            val lx = cx + (labelRadius * cos(rad)).toFloat()
                            val ly = cy + (labelRadius * sin(rad)).toFloat() + 7.dp.toPx()
                            textPaint.color = if (deg == 0) {
                                android.graphics.Color.WHITE
                            } else {
                                android.graphics.Color.rgb(203, 213, 225)
                            }
                            drawContext.canvas.nativeCanvas.drawText(label, lx, ly, textPaint)
                        }

                        // Subtle inner ring guiding eye to the needle
                        val innerRingRadius = outerRadius * 0.50f
                        drawCircle(
                            color = Color(0x22FFFFFF),
                            radius = innerRingRadius,
                            center = center,
                            style = Stroke(width = 1.dp.toPx())
                        )

                        // Classic bold magnetic compass needle: RED side = NORTH
                        val needleTipN = outerRadius * 0.52f
                        val needleTipS = outerRadius * 0.44f
                        val needleHalfW = 14.dp.toPx()

                        // South half (muted light steel)
                        val southNeedle = Path().apply {
                            moveTo(cx, cy + needleTipS)
                            lineTo(cx - needleHalfW, cy)
                            lineTo(cx + needleHalfW, cy)
                            close()
                        }
                        drawPath(southNeedle, color = Color(0xFF94A3B8))

                        // North half — vivid two-tone red arrow pointing directly to North
                        val northLeft = Path().apply {
                            moveTo(cx, cy - needleTipN)
                            lineTo(cx - needleHalfW, cy)
                            lineTo(cx, cy)
                            close()
                        }
                        val northRight = Path().apply {
                            moveTo(cx, cy - needleTipN)
                            lineTo(cx + needleHalfW, cy)
                            lineTo(cx, cy)
                            close()
                        }
                        drawPath(northLeft, color = NorthRedLight)
                        drawPath(northRight, color = NorthRedDark)

                        // Crisp center pivot pin
                        drawCircle(
                            color = Color(0xFF0E1114),
                            radius = 9.dp.toPx(),
                            center = center
                        )
                        drawCircle(
                            color = Color(0xFFF1F5F9),
                            radius = 5.dp.toPx(),
                            center = center
                        )
                    }
                }
            }

            // Simple one-line legend reinforcing what the red needle indicates
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(999.dp))
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(NorthRed)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "La aguja roja siempre apunta al Norte",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}
