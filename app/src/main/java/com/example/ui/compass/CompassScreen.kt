package com.example.ui.compass

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.Surface
import android.view.WindowManager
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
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
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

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

private fun cardinalSpanish(deg: Float): String {
    val dirs = listOf("N", "NE", "E", "SE", "S", "SO", "O", "NO")
    val index = (((normalizeDeg(deg) + 22.5f) / 45f).toInt()) % 8
    return dirs[index]
}

@Composable
fun CompassScreen(
    historyCount: Int,
    onOpenHistory: () -> Unit,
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
    var pitchDeg by remember { mutableFloatStateOf(0f) }
    var rollDeg by remember { mutableFloatStateOf(0f) }
    var magneticMicroTesla by remember { mutableFloatStateOf(0f) }
    var accuracyLevel by remember { mutableIntStateOf(SensorManager.SENSOR_STATUS_ACCURACY_HIGH) }
    var lockedHeading by remember { mutableStateOf<Float?>(null) }
    var lastCardinalBucket by remember { mutableIntStateOf(-1) }
    var lastAlignedLock by remember { mutableStateOf(false) }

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
            val rawPitch = Math.toDegrees(orientation[1].toDouble()).toFloat()
            val rawRoll = Math.toDegrees(orientation[2].toDouble()).toFloat()

            if (!initialized) {
                azimuthDeg = rawAzimuth
                pitchDeg = rawPitch
                rollDeg = rawRoll
                initialized = true
            } else {
                val delta = shortestDeltaDeg(azimuthDeg, rawAzimuth)
                azimuthDeg = normalizeDeg(azimuthDeg + delta * 0.18f)
                pitchDeg += (rawPitch - pitchDeg) * 0.15f
                rollDeg += (rawRoll - rollDeg) * 0.15f
            }

            val cardinalBucket = when {
                azimuthDeg < 2f || azimuthDeg > 358f -> 0
                abs(azimuthDeg - 90f) < 2f -> 1
                abs(azimuthDeg - 180f) < 2f -> 2
                abs(azimuthDeg - 270f) < 2f -> 3
                else -> -1
            }
            if (cardinalBucket != -1 && cardinalBucket != lastCardinalBucket) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
            lastCardinalBucket = cardinalBucket

            lockedHeading?.let { lock ->
                val aligned = abs(shortestDeltaDeg(azimuthDeg, lock)) <= 1.5f
                if (aligned && !lastAlignedLock) {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                }
                lastAlignedLock = aligned
            }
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
                        val mx = event.values[0]
                        val my = event.values[1]
                        val mz = event.values[2]
                        magneticMicroTesla = sqrt(mx * mx + my * my + mz * mz)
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
            }
            magnetometerSensor?.let {
                sensorManager.registerListener(listener, it, SensorManager.SENSOR_DELAY_UI)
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

    val primaryColor = MaterialTheme.colorScheme.primary
    val secondaryColor = MaterialTheme.colorScheme.secondary
    val tertiaryColor = MaterialTheme.colorScheme.tertiary
    val redColor = MaterialTheme.colorScheme.error
    val surfaceColor = MaterialTheme.colorScheme.surfaceContainer

    val accuracyText = when (accuracyLevel) {
        SensorManager.SENSOR_STATUS_ACCURACY_HIGH -> stringResource(R.string.compass_accuracy_high)
        SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM -> stringResource(R.string.compass_accuracy_medium)
        else -> stringResource(R.string.compass_accuracy_low)
    }
    val accuracyColor = when (accuracyLevel) {
        SensorManager.SENSOR_STATUS_ACCURACY_HIGH -> tertiaryColor
        SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM -> primaryColor
        else -> redColor
    }

    val deviationDeg = lockedHeading?.let { shortestDeltaDeg(azimuthDeg, it) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        ToolsLogTopBar(
            toolTitle = stringResource(R.string.compass_title),
            toolSubtitle = if (hasCompassSensor) "Norte magnético · Nivel integrado" else "Sin sensor magnético",
            historyCount = historyCount,
            onOpenHistory = onOpenHistory
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 560.dp)
                .padding(horizontal = 20.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (!hasCompassSensor) {
                InstrumentCard(
                    containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                    borderColor = redColor.copy(alpha = 0.55f)
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = redColor,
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
                Spacer(modifier = Modifier.height(12.dp))
            }

            // Primary azimuth readout
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.Center
            ) {
                Text(
                    text = String.format(Locale.US, "%03d°", azimuthDeg.roundToInt() % 360),
                    style = MaterialTheme.typography.displayLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.testTag("compass_azimuth_text")
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = cardinalSpanish(azimuthDeg),
                    style = MaterialTheme.typography.headlineMedium,
                    color = primaryColor,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
            }

            Spacer(modifier = Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatusPill(
                    text = "${stringResource(R.string.compass_accuracy_label)}: $accuracyText",
                    accentColor = accuracyColor
                )
                if (deviationDeg != null) {
                    val absDev = abs(deviationDeg).roundToInt()
                    val dirLabel = when {
                        absDev <= 1 -> "ALINEADO"
                        deviationDeg > 0 -> "+${absDev}° D"
                        else -> "-${absDev}° I"
                    }
                    StatusPill(
                        text = dirLabel,
                        accentColor = if (absDev <= 1) tertiaryColor else secondaryColor
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Precision compass rose + embedded spirit level
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 330.dp)
                    .aspectRatio(1f)
                    .padding(6.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    val center = Offset(cx, cy)
                    val outerRadius = size.minDimension / 2f - 6.dp.toPx()

                    // Dial background plate
                    drawCircle(
                        color = surfaceColor,
                        radius = outerRadius,
                        center = center
                    )
                    drawCircle(
                        color = Color(0xFF2E3846),
                        radius = outerRadius,
                        center = center,
                        style = Stroke(width = 2.dp.toPx())
                    )

                    // Fixed top lubber triangle (heading pointer)
                    val lubberPath = Path().apply {
                        moveTo(cx, cy - outerRadius - 4.dp.toPx())
                        lineTo(cx - 9.dp.toPx(), cy - outerRadius + 14.dp.toPx())
                        lineTo(cx + 9.dp.toPx(), cy - outerRadius + 14.dp.toPx())
                        close()
                    }
                    drawPath(lubberPath, color = primaryColor)

                    // Rotating compass rose
                    rotate(degrees = -azimuthDeg, pivot = center) {
                        val tickOuter = outerRadius - 12.dp.toPx()

                        // Locked bearing deviation arc
                        lockedHeading?.let { lock ->
                            val sweep = shortestDeltaDeg(azimuthDeg, lock)
                            drawArc(
                                color = secondaryColor.copy(alpha = 0.28f),
                                startAngle = azimuthDeg - 90f,
                                sweepAngle = sweep,
                                useCenter = false,
                                topLeft = Offset(cx - tickOuter, cy - tickOuter),
                                size = Size(tickOuter * 2, tickOuter * 2),
                                style = Stroke(width = 14.dp.toPx(), cap = StrokeCap.Butt)
                            )
                            val lockRad = (lock - 90f) * PI / 180.0
                            val marker = Offset(
                                cx + ((tickOuter + 4.dp.toPx()) * cos(lockRad)).toFloat(),
                                cy + ((tickOuter + 4.dp.toPx()) * sin(lockRad)).toFloat()
                            )
                            drawCircle(color = secondaryColor, radius = 6.dp.toPx(), center = marker)
                        }

                        // Degree ticks (every 5°)
                        for (deg in 0 until 360 step 5) {
                            val rad = (deg - 90.0) * PI / 180.0
                            val isCardinal = deg % 90 == 0
                            val isMajor = deg % 30 == 0
                            val len = when {
                                isCardinal -> 18.dp.toPx()
                                isMajor -> 13.dp.toPx()
                                deg % 15 == 0 -> 8.dp.toPx()
                                else -> 5.dp.toPx()
                            }
                            val start = Offset(
                                cx + ((tickOuter - len) * cos(rad)).toFloat(),
                                cy + ((tickOuter - len) * sin(rad)).toFloat()
                            )
                            val end = Offset(
                                cx + (tickOuter * cos(rad)).toFloat(),
                                cy + (tickOuter * sin(rad)).toFloat()
                            )
                            val tickColor = when {
                                deg == 0 -> redColor
                                isCardinal -> Color(0xFFF1F5F9)
                                isMajor -> Color(0xFF94A3B8)
                                else -> Color(0xFF475569)
                            }
                            drawLine(
                                color = tickColor,
                                start = start,
                                end = end,
                                strokeWidth = when {
                                    isCardinal -> 3.dp.toPx()
                                    isMajor -> 2.dp.toPx()
                                    else -> 1.2.dp.toPx()
                                },
                                cap = StrokeCap.Round
                            )
                        }

                        // Cardinal labels N / E / S / O
                        val labelRadius = tickOuter - 34.dp.toPx()
                        val cardinals = listOf(0 to "N", 90 to "E", 180 to "S", 270 to "O")
                        val textPaint = android.graphics.Paint().apply {
                            textAlign = android.graphics.Paint.Align.CENTER
                            textSize = 20.dp.toPx()
                            isFakeBoldText = true
                            isAntiAlias = true
                        }
                        cardinals.forEach { (deg, label) ->
                            val rad = (deg - 90.0) * PI / 180.0
                            val lx = cx + (labelRadius * cos(rad)).toFloat()
                            val ly = cy + (labelRadius * sin(rad)).toFloat() + 7.dp.toPx()
                            textPaint.color = if (deg == 0) {
                                android.graphics.Color.rgb(239, 68, 68)
                            } else {
                                android.graphics.Color.rgb(241, 245, 249)
                            }
                            drawContext.canvas.nativeCanvas.drawText(label, lx, ly, textPaint)
                        }
                    }

                    // Inner spirit-level chamber
                    val levelRadius = outerRadius * 0.34f
                    drawCircle(
                        color = Color(0xFF0E1114),
                        radius = levelRadius,
                        center = center
                    )
                    drawCircle(
                        color = Color(0xFF334155),
                        radius = levelRadius,
                        center = center,
                        style = Stroke(width = 1.5.dp.toPx())
                    )
                    // Crosshair lines inside level
                    drawLine(
                        color = Color(0xFF334155),
                        start = Offset(cx - levelRadius, cy),
                        end = Offset(cx + levelRadius, cy),
                        strokeWidth = 1.dp.toPx()
                    )
                    drawLine(
                        color = Color(0xFF334155),
                        start = Offset(cx, cy - levelRadius),
                        end = Offset(cx, cy + levelRadius),
                        strokeWidth = 1.dp.toPx()
                    )
                    val bubbleMax = levelRadius - 12.dp.toPx()
                    val bx = cx + ((rollDeg / 35f).coerceIn(-1f, 1f) * bubbleMax)
                    val by = cy - ((pitchDeg / 35f).coerceIn(-1f, 1f) * bubbleMax)
                    val isFlat = abs(pitchDeg) < 2.5f && abs(rollDeg) < 2.5f
                    drawCircle(
                        color = if (isFlat) tertiaryColor else primaryColor,
                        radius = 10.dp.toPx(),
                        center = Offset(bx, by)
                    )
                    drawCircle(
                        color = Color.White.copy(alpha = 0.5f),
                        radius = 3.5.dp.toPx(),
                        center = Offset(bx - 3.dp.toPx(), by - 3.dp.toPx())
                    )
                }
            }

            if (accuracyLevel == SensorManager.SENSOR_STATUS_UNRELIABLE || accuracyLevel == SensorManager.SENSOR_STATUS_ACCURACY_LOW) {
                Text(
                    text = stringResource(R.string.compass_calibrate_tip),
                    style = MaterialTheme.typography.bodyMedium,
                    color = primaryColor,
                    modifier = Modifier.padding(vertical = 4.dp)
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Lock / Unlock heading button
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (lockedHeading == null) {
                    Button(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            lockedHeading = azimuthDeg
                            lastAlignedLock = true
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("compass_lock_button"),
                        colors = ButtonDefaults.buttonColors(containerColor = primaryColor)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(text = stringResource(R.string.compass_lock))
                    }
                } else {
                    OutlinedButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            lockedHeading = null
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("compass_unlock_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.LockOpen,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(text = stringResource(R.string.compass_unlock))
                    }
                    Button(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            lockedHeading = azimuthDeg
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = secondaryColor, contentColor = MaterialTheme.colorScheme.onSecondary)
                    ) {
                        Text(text = "Fijar ${azimuthDeg.roundToInt()}°")
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Telemetry cards
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                InstrumentCard(modifier = Modifier.weight(1f)) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = stringResource(R.string.compass_magnetic),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = if (magneticMicroTesla > 0f) {
                                String.format(Locale.US, "%.1f µT", magneticMicroTesla)
                            } else "— µT",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                InstrumentCard(modifier = Modifier.weight(1f)) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = stringResource(R.string.compass_level),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = String.format(Locale.US, "%+.0f° / %+.0f°", pitchDeg, rollDeg),
                            style = MaterialTheme.typography.titleMedium,
                            color = if (abs(pitchDeg) < 2.5f && abs(rollDeg) < 2.5f) tertiaryColor
                            else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            if (lockedHeading != null) {
                Spacer(modifier = Modifier.height(10.dp))
                InstrumentCard(
                    borderColor = secondaryColor.copy(alpha = 0.45f)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.compass_target),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "${lockedHeading!!.roundToInt()}° ${cardinalSpanish(lockedHeading!!)}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = secondaryColor
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
