package com.example.ui.flashlight

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Build
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.Highlight
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Sos
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.components.InstrumentCard
import com.example.ui.components.StatusPill
import com.example.ui.components.ToolsLogTopBar
import com.example.ui.theme.ScreenLightRed
import com.example.ui.theme.ScreenLightWarm
import com.example.ui.theme.ScreenLightWhite
import com.example.utils.ImageUtils
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private enum class FlashMode(val labelRes: Int, val icon: ImageVector) {
    SOLID(R.string.flash_mode_solid, Icons.Rounded.FlashOn),
    STROBE(R.string.flash_mode_strobe, Icons.Rounded.Highlight),
    SOS(R.string.flash_mode_sos, Icons.Rounded.Sos),
    SCREEN(R.string.flash_mode_screen, Icons.Rounded.PhoneAndroid)
}

private enum class ScreenColor(val labelRes: Int, val color: Color) {
    WHITE(R.string.flash_screen_white, ScreenLightWhite),
    WARM(R.string.flash_screen_warm, ScreenLightWarm),
    RED(R.string.flash_screen_red, ScreenLightRed)
}

private data class MorseStep(val on: Boolean, val durationMs: Long, val symbol: String)

private val SOS_SEQUENCE = listOf(
    MorseStep(true, 180, "·"), MorseStep(false, 180, ""),
    MorseStep(true, 180, "·"), MorseStep(false, 180, ""),
    MorseStep(true, 180, "·"), MorseStep(false, 420, ""),
    MorseStep(true, 540, "—"), MorseStep(false, 180, ""),
    MorseStep(true, 540, "—"), MorseStep(false, 180, ""),
    MorseStep(true, 540, "—"), MorseStep(false, 420, ""),
    MorseStep(true, 180, "·"), MorseStep(false, 180, ""),
    MorseStep(true, 180, "·"), MorseStep(false, 180, ""),
    MorseStep(true, 180, "·"), MorseStep(false, 1000, "")
)

@Composable
fun FlashlightScreen(
    historyCount: Int,
    onOpenHistory: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val cameraManager = remember { context.getSystemService(Context.CAMERA_SERVICE) as CameraManager }
    val flashCameraId = remember { ImageUtils.findRearFlashCameraId(context) }
    val hasHardwareFlash = flashCameraId != null

    val maxTorchLevel = remember(flashCameraId) {
        if (flashCameraId != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            try {
                cameraManager.getCameraCharacteristics(flashCameraId)
                    .get(CameraCharacteristics.FLASH_INFO_STRENGTH_MAXIMUM_LEVEL) ?: 1
            } catch (_: Exception) {
                1
            }
        } else {
            1
        }
    }

    var selectedMode by remember { mutableStateOf(if (hasHardwareFlash) FlashMode.SOLID else FlashMode.SCREEN) }
    var isActive by remember { mutableStateOf(false) }
    var hardwarePulseOn by remember { mutableStateOf(false) }
    var brightnessFraction by remember { mutableFloatStateOf(1f) }
    var strobeHz by remember { mutableFloatStateOf(5f) }
    var selectedScreenColor by remember { mutableStateOf(ScreenColor.WHITE) }
    var screenFullscreen by remember { mutableStateOf(false) }
    var sosStepIndex by remember { mutableIntStateOf(0) }

    fun setTorchOutput(enabled: Boolean) {
        val id = flashCameraId ?: return
        try {
            if (enabled && maxTorchLevel > 1 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val level = (brightnessFraction * maxTorchLevel).roundToInt().coerceIn(1, maxTorchLevel)
                cameraManager.turnOnTorchWithStrengthLevel(id, level)
            } else {
                cameraManager.setTorchMode(id, enabled)
            }
        } catch (_: Exception) {
            // Device torch unavailable or busy
        }
    }

    // Drive torch output cleanly based on mode, active flag, strobe Hz, and SOS sequence
    LaunchedEffect(isActive, selectedMode, brightnessFraction, strobeHz, flashCameraId) {
        if (!isActive || selectedMode == FlashMode.SCREEN || !hasHardwareFlash) {
            hardwarePulseOn = false
            setTorchOutput(false)
            return@LaunchedEffect
        }
        when (selectedMode) {
            FlashMode.SOLID -> {
                hardwarePulseOn = true
                setTorchOutput(true)
            }
            FlashMode.STROBE -> {
                val halfPeriodMs = (500f / strobeHz.coerceIn(1f, 12f)).toLong().coerceAtLeast(40L)
                while (true) {
                    hardwarePulseOn = true
                    setTorchOutput(true)
                    delay(halfPeriodMs)
                    hardwarePulseOn = false
                    setTorchOutput(false)
                    delay(halfPeriodMs)
                }
            }
            FlashMode.SOS -> {
                var idx = 0
                while (true) {
                    sosStepIndex = idx
                    val step = SOS_SEQUENCE[idx]
                    hardwarePulseOn = step.on
                    setTorchOutput(step.on)
                    delay(step.durationMs)
                    idx = (idx + 1) % SOS_SEQUENCE.size
                }
            }
            FlashMode.SCREEN -> Unit
        }
    }

    // Always release torch when leaving Flashlight screen so Lupa can claim camera hardware
    DisposableEffect(Unit) {
        onDispose {
            setTorchOutput(false)
        }
    }

    // Fullscreen screen-light overlay with max window brightness
    if (screenFullscreen) {
        ScreenLightOverlay(
            color = selectedScreenColor.color,
            brightness = brightnessFraction,
            onBrightnessChange = { brightnessFraction = it },
            onSelectColor = { selectedScreenColor = it },
            onClose = {
                screenFullscreen = false
                isActive = false
            }
        )
        return
    }

    val primaryColor = MaterialTheme.colorScheme.primary
    val glowAlpha by animateFloatAsState(
        targetValue = if (isActive && (hardwarePulseOn || selectedMode == FlashMode.SCREEN)) 1f else 0f,
        animationSpec = spring(stiffness = 400f),
        label = "flash_glow"
    )
    val buttonColor by animateColorAsState(
        targetValue = if (isActive) primaryColor else MaterialTheme.colorScheme.surfaceContainer,
        label = "button_color"
    )
    val buttonScale by animateFloatAsState(
        targetValue = if (isActive) 1.03f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 450f),
        label = "button_scale"
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        ToolsLogTopBar(
            toolTitle = stringResource(R.string.flash_title),
            toolSubtitle = if (hasHardwareFlash) {
                if (maxTorchLevel > 1) "LED regulable · $maxTorchLevel niveles" else "Flash LED de alta potencia"
            } else {
                "Modo luz de pantalla"
            },
            historyCount = historyCount,
            onOpenHistory = onOpenHistory
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 560.dp)
                .padding(horizontal = 20.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (!hasHardwareFlash) {
                InstrumentCard(
                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                    borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.flash_no_hardware),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }

            // Status pill
            StatusPill(
                text = if (isActive) stringResource(R.string.flash_state_on) else stringResource(R.string.flash_state_off),
                accentColor = if (isActive) primaryColor else MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(18.dp))

            // Tactile precision power dial
            Box(
                modifier = Modifier
                    .size(240.dp)
                    .scale(buttonScale),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val outerRadius = size.minDimension / 2f
                    if (glowAlpha > 0.01f) {
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    primaryColor.copy(alpha = 0.38f * glowAlpha),
                                    primaryColor.copy(alpha = 0.12f * glowAlpha),
                                    Color.Transparent
                                ),
                                center = center,
                                radius = outerRadius
                            ),
                            radius = outerRadius,
                            center = center
                        )
                    }
                    // Precision outer tick ring
                    val tickRadius = outerRadius - 10.dp.toPx()
                    for (i in 0 until 24) {
                        val angleRad = (i * 15.0) * PI / 180.0
                        val inner = if (i % 3 == 0) tickRadius - 10.dp.toPx() else tickRadius - 5.dp.toPx()
                        val start = Offset(
                            center.x + (inner * cos(angleRad)).toFloat(),
                            center.y + (inner * sin(angleRad)).toFloat()
                        )
                        val end = Offset(
                            center.x + (tickRadius * cos(angleRad)).toFloat(),
                            center.y + (tickRadius * sin(angleRad)).toFloat()
                        )
                        val lit = isActive && (hardwarePulseOn || selectedMode == FlashMode.SCREEN)
                        drawLine(
                            color = if (lit) primaryColor.copy(alpha = 0.85f) else Color(0xFF334155),
                            start = start,
                            end = end,
                            strokeWidth = if (i % 3 == 0) 2.5.dp.toPx() else 1.5.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                    }
                    // Thin precision inner circle
                    drawCircle(
                        color = if (isActive) primaryColor else Color(0xFF2E3846),
                        radius = tickRadius - 22.dp.toPx(),
                        center = center,
                        style = Stroke(width = 1.5.dp.toPx())
                    )
                }

                Box(
                    modifier = Modifier
                        .size(144.dp)
                        .clip(CircleShape)
                        .background(buttonColor)
                        .border(
                            width = 2.dp,
                            color = if (isActive) Color(0xFFFFB04D) else MaterialTheme.colorScheme.outline,
                            shape = CircleShape
                        )
                        .testTag("flashlight_power_button")
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            if (selectedMode == FlashMode.SCREEN) {
                                isActive = true
                                screenFullscreen = true
                            } else {
                                isActive = !isActive
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = if (selectedMode == FlashMode.SCREEN) Icons.Rounded.PhoneAndroid else Icons.Rounded.PowerSettingsNew,
                            contentDescription = if (isActive) "Apagar linterna" else "Encender linterna",
                            tint = if (isActive) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(48.dp)
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = if (isActive) "ON" else "OFF",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (isActive) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = if (selectedMode == FlashMode.SOS && isActive) {
                    stringResource(R.string.flash_sos_caption)
                } else {
                    stringResource(R.string.flash_tap_to_toggle)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )

            // Live SOS Morse indicator
            if (selectedMode == FlashMode.SOS) {
                Spacer(modifier = Modifier.height(14.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    listOf("·", "·", "·", "—", "—", "—", "·", "·", "·").forEachIndexed { idx, sym ->
                        val activeSym = isActive && SOS_SEQUENCE.getOrNull(sosStepIndex)?.on == true &&
                            (sosStepIndex / 2 == idx)
                        Box(
                            modifier = Modifier
                                .width(if (sym == "—") 28.dp else 12.dp)
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(
                                    if (activeSym) primaryColor else MaterialTheme.colorScheme.surfaceContainerHigh
                                )
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(22.dp))

            // Mode selector
            InstrumentCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FlashMode.entries.forEach { mode ->
                        val selected = selectedMode == mode
                        val enabled = hasHardwareFlash || mode == FlashMode.SCREEN
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (selected) MaterialTheme.colorScheme.primaryContainer
                                    else Color.Transparent
                                )
                                .border(
                                    width = if (selected) 1.dp else 0.dp,
                                    color = if (selected) primaryColor.copy(alpha = 0.6f) else Color.Transparent,
                                    shape = RoundedCornerShape(14.dp)
                                )
                                .testTag("flash_mode_${mode.name.lowercase()}")
                                .clickable(enabled = enabled) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    selectedMode = mode
                                    if (mode == FlashMode.SCREEN) {
                                        isActive = false
                                    }
                                }
                                .padding(vertical = 12.dp, horizontal = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = mode.icon,
                                contentDescription = stringResource(mode.labelRes),
                                tint = when {
                                    !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                                    selected -> primaryColor
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = stringResource(mode.labelRes),
                                style = MaterialTheme.typography.labelMedium,
                                color = when {
                                    !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                                    selected -> MaterialTheme.colorScheme.onPrimaryContainer
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Mode-specific controls
            when (selectedMode) {
                FlashMode.SOLID -> {
                    if (maxTorchLevel > 1) {
                        InstrumentCard {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = stringResource(R.string.flash_brightness),
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "${(brightnessFraction * 100).roundToInt()}%",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = primaryColor
                                    )
                                }
                                Slider(
                                    value = brightnessFraction,
                                    onValueChange = { brightnessFraction = it },
                                    valueRange = 0.1f..1f,
                                    colors = SliderDefaults.colors(
                                        thumbColor = primaryColor,
                                        activeTrackColor = primaryColor
                                    ),
                                    modifier = Modifier.testTag("flash_brightness_slider")
                                )
                            }
                        }
                    }
                }
                FlashMode.STROBE -> {
                    InstrumentCard {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = stringResource(R.string.flash_strobe_freq),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "${strobeHz.roundToInt()} Hz",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = primaryColor
                                )
                            }
                            Slider(
                                value = strobeHz,
                                onValueChange = { strobeHz = it },
                                valueRange = 1f..12f,
                                steps = 10,
                                colors = SliderDefaults.colors(
                                    thumbColor = primaryColor,
                                    activeTrackColor = primaryColor
                                ),
                                modifier = Modifier.testTag("flash_strobe_slider")
                            )
                        }
                    }
                }
                FlashMode.SCREEN -> {
                    InstrumentCard {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                text = "Color de pantalla",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                ScreenColor.entries.forEach { sc ->
                                    val isSel = selectedScreenColor == sc
                                    Row(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(
                                                if (isSel) MaterialTheme.colorScheme.surfaceContainerHigh
                                                else MaterialTheme.colorScheme.surfaceContainer
                                            )
                                            .border(
                                                width = if (isSel) 2.dp else 1.dp,
                                                color = if (isSel) sc.color else MaterialTheme.colorScheme.outlineVariant,
                                                shape = RoundedCornerShape(12.dp)
                                            )
                                            .clickable { selectedScreenColor = sc }
                                            .padding(horizontal = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(14.dp)
                                                .clip(CircleShape)
                                                .background(sc.color)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = stringResource(sc.labelRes),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(14.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = stringResource(R.string.flash_brightness),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "${(brightnessFraction * 100).roundToInt()}%",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = primaryColor
                                )
                            }
                            Slider(
                                value = brightnessFraction,
                                onValueChange = { brightnessFraction = it },
                                valueRange = 0.2f..1f,
                                colors = SliderDefaults.colors(
                                    thumbColor = primaryColor,
                                    activeTrackColor = primaryColor
                                )
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Button(
                                onClick = {
                                    isActive = true
                                    screenFullscreen = true
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("open_screen_light_button"),
                                colors = ButtonDefaults.buttonColors(containerColor = primaryColor)
                            ) {
                                Text(text = stringResource(R.string.flash_screen_fullscreen))
                            }
                        }
                    }
                }
                FlashMode.SOS -> Unit
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun ScreenLightOverlay(
    color: Color,
    brightness: Float,
    onBrightnessChange: (Float) -> Unit,
    onSelectColor: (ScreenColor) -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    BackHandler { onClose() }

    DisposableEffect(brightness) {
        val window = context.findActivity()?.window
        val prevBrightness = window?.attributes?.screenBrightness ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        window?.let {
            val lp = it.attributes
            lp.screenBrightness = brightness.coerceIn(0.1f, 1f)
            it.attributes = lp
        }
        onDispose {
            window?.let {
                val lp = it.attributes
                lp.screenBrightness = prevBrightness
                it.attributes = lp
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(color)
    ) {
        Surface(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 20.dp, vertical = 32.dp)
                .widthIn(max = 460.dp),
            shape = RoundedCornerShape(24.dp),
            color = Color(0xCC0E1114)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ScreenColor.entries.forEach { sc ->
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .clickable { onSelectColor(sc) },
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .background(sc.color)
                                        .border(
                                            width = if (sc.color == color) 3.dp else 1.dp,
                                            color = if (sc.color == color) Color(0xFFFF8A00) else Color.Gray,
                                            shape = CircleShape
                                        )
                                )
                            }
                        }
                    }
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.testTag("close_screen_light_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.action_close),
                            tint = Color.White
                        )
                    }
                }
                Slider(
                    value = brightness,
                    onValueChange = onBrightnessChange,
                    valueRange = 0.2f..1f,
                    colors = SliderDefaults.colors(
                        thumbColor = Color(0xFFFF8A00),
                        activeTrackColor = Color(0xFFFF8A00)
                    )
                )
            }
        }
    }
}

private tailrec fun Context?.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
