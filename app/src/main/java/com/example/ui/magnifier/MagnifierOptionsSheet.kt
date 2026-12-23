package com.example.ui.magnifier

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.InvertColors
import androidx.compose.material.icons.rounded.Nightlight
import androidx.compose.material.icons.rounded.PanoramaFishEye
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import java.util.Locale

internal enum class MagFilter(val labelRes: Int, val icon: ImageVector) {
    NORMAL(R.string.mag_filter_normal, Icons.Rounded.PanoramaFishEye),
    HIGH_CONTRAST(R.string.mag_filter_contrast, Icons.Rounded.Contrast),
    INVERT(R.string.mag_filter_invert, Icons.Rounded.InvertColors),
    AMBER(R.string.mag_filter_amber, Icons.Rounded.Nightlight)
}

internal enum class ZoomSide(val label: String) {
    RIGHT("Derecha"),
    LEFT("Izquierda")
}

internal enum class ControlsOrder(val label: String) {
    SAVE_FIRST("Guardar · Congelar"),
    FREEZE_FIRST("Congelar · Guardar")
}

internal enum class ControlsStyle(val label: String) {
    FLOATING("Flotante"),
    DOCKED("Panel inferior")
}

internal data class MagLayoutPrefs(
    val zoomSide: ZoomSide = ZoomSide.RIGHT,
    val controlsOrder: ControlsOrder = ControlsOrder.SAVE_FIRST,
    val controlsStyle: ControlsStyle = ControlsStyle.FLOATING
)

internal object MagPrefsStore {
    private const val PREFS_NAME = "toolslog_mag_prefs"
    private const val KEY_ZOOM_SIDE = "zoom_side"
    private const val KEY_CONTROLS_ORDER = "controls_order"
    private const val KEY_CONTROLS_STYLE = "controls_style"

    fun load(context: Context): MagLayoutPrefs {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val zoomSide = prefs.getString(KEY_ZOOM_SIDE, null)
            ?.let { runCatching { ZoomSide.valueOf(it) }.getOrNull() }
            ?: ZoomSide.RIGHT
        val order = prefs.getString(KEY_CONTROLS_ORDER, null)
            ?.let { runCatching { ControlsOrder.valueOf(it) }.getOrNull() }
            ?: ControlsOrder.SAVE_FIRST
        val style = prefs.getString(KEY_CONTROLS_STYLE, null)
            ?.let { runCatching { ControlsStyle.valueOf(it) }.getOrNull() }
            ?: ControlsStyle.FLOATING
        return MagLayoutPrefs(
            zoomSide = zoomSide,
            controlsOrder = order,
            controlsStyle = style
        )
    }

    fun save(context: Context, value: MagLayoutPrefs) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_ZOOM_SIDE, value.zoomSide.name)
            .putString(KEY_CONTROLS_ORDER, value.controlsOrder.name)
            .putString(KEY_CONTROLS_STYLE, value.controlsStyle.name)
            .apply()
    }
}

internal fun filterMatrixValues(filter: MagFilter): FloatArray {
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
internal fun VerticalZoomSlider(
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(0.01f)
    val fraction = ((value - valueRange.start) / span).coerceIn(0f, 1f)
    val primary = MaterialTheme.colorScheme.primary
    val currentRange by rememberUpdatedState(valueRange)
    val currentCallback by rememberUpdatedState(onValueChange)
    var trackHeightPx by remember { mutableFloatStateOf(1f) }

    fun updateFromY(y: Float) {
        val paddingPx = 22f
        val usable = (trackHeightPx - paddingPx * 2f).coerceAtLeast(1f)
        val normalized = (1f - ((y - paddingPx) / usable)).coerceIn(0f, 1f)
        val next = currentRange.start + normalized * (currentRange.endInclusive - currentRange.start)
        currentCallback(next)
    }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Translucent numeric zoom readout above track
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(Color(0x880D1117))
                .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(999.dp))
                .padding(horizontal = 8.dp, vertical = 3.dp)
        ) {
            Text(
                text = String.format(Locale.US, "%.1f×", value),
                style = MaterialTheme.typography.labelSmall,
                color = primary,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Vertical translucent pill with full 48dp touch width
        Box(
            modifier = Modifier
                .width(48.dp)
                .height(210.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(Color(0x520D1117))
                .border(1.dp, Color(0x2EFFFFFF), RoundedCornerShape(999.dp))
                .testTag("mag_zoom_slider")
                .onSizeChanged { trackHeightPx = it.height.toFloat().coerceAtLeast(1f) }
                .pointerInput(Unit) {
                    detectTapGestures { offset -> updateFromY(offset.y) }
                }
                .pointerInput(Unit) {
                    detectVerticalDragGestures { change, _ ->
                        change.consume()
                        updateFromY(change.position.y)
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(
                modifier = Modifier
                    .width(48.dp)
                    .height(210.dp)
            ) {
                val padY = 14.dp.toPx()
                val usableH = (size.height - padY * 2f).coerceAtLeast(1f)
                val cx = size.width / 2f
                val trackW = 4.dp.toPx()

                // Background translucent rail
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.28f),
                    topLeft = Offset(cx - trackW / 2f, padY),
                    size = Size(trackW, usableH),
                    cornerRadius = CornerRadius(trackW / 2f, trackW / 2f)
                )

                // Subtle graduated ticks along rail
                val steps = 8
                for (i in 0..steps) {
                    val ty = padY + (usableH * i / steps)
                    val tickHalfW = if (i % 4 == 0) 9.dp.toPx() else 5.5.dp.toPx()
                    drawLine(
                        color = Color.White.copy(alpha = if (i % 4 == 0) 0.42f else 0.2f),
                        start = Offset(cx - tickHalfW, ty),
                        end = Offset(cx + tickHalfW, ty),
                        strokeWidth = 1.dp.toPx()
                    )
                }

                // Active zoom fill rising from bottom
                val thumbY = padY + usableH * (1f - fraction)
                val activeH = (padY + usableH - thumbY).coerceAtLeast(0f)
                drawRoundRect(
                    color = primary.copy(alpha = 0.88f),
                    topLeft = Offset(cx - trackW / 2f, thumbY),
                    size = Size(trackW, activeH),
                    cornerRadius = CornerRadius(trackW / 2f, trackW / 2f)
                )

                // Thumb halo + solid dot
                drawCircle(
                    color = Color(0xAA0D1117),
                    radius = 11.dp.toPx(),
                    center = Offset(cx, thumbY)
                )
                drawCircle(
                    color = primary,
                    radius = 8.dp.toPx(),
                    center = Offset(cx, thumbY)
                )
                drawCircle(
                    color = Color.White,
                    radius = 2.8.dp.toPx(),
                    center = Offset(cx, thumbY)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MagnifierOptionsSheet(
    activeFilter: MagFilter,
    nightMode: Boolean,
    layoutPrefs: MagLayoutPrefs,
    onSelectFilter: (MagFilter) -> Unit,
    onToggleNightMode: (Boolean) -> Unit,
    onUpdateLayoutPrefs: (MagLayoutPrefs) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
                .testTag("mag_options_sheet"),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Sheet Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = "Opciones de cámara",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Filtros, modo nocturno y disposición",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("mag_options_close")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.action_close),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Section 1: Image filters (Normal, Contraste, Invertir, Ámbar)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Filtro de imagen",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                val rows = MagFilter.entries.chunked(2)
                rows.forEach { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        pair.forEach { filter ->
                            val selected = activeFilter == filter
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 52.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(
                                        if (selected) MaterialTheme.colorScheme.primaryContainer
                                        else MaterialTheme.colorScheme.surfaceContainer
                                    )
                                    .border(
                                        width = if (selected) 1.5.dp else 1.dp,
                                        color = if (selected) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.outlineVariant,
                                        shape = RoundedCornerShape(14.dp)
                                    )
                                    .clickable { onSelectFilter(filter) }
                                    .testTag("mag_filter_${filter.name.lowercase()}")
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = filter.icon,
                                    contentDescription = null,
                                    tint = if (selected) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = stringResource(filter.labelRes),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                                    else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            // Section 2: Night mode switch (moved from top of camera screen)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(
                        if (nightMode) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                        else MaterialTheme.colorScheme.surfaceContainer
                    )
                    .border(
                        width = 1.dp,
                        color = if (nightMode) MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)
                        else MaterialTheme.colorScheme.outlineVariant,
                        shape = RoundedCornerShape(16.dp)
                    )
                    .clickable { onToggleNightMode(!nightMode) }
                    .testTag("mag_night_mode_card")
                    .padding(horizontal = 14.dp, vertical = 12.dp),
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
                        contentDescription = null,
                        tint = if (nightMode) MaterialTheme.colorScheme.onPrimary
                        else MaterialTheme.colorScheme.primary,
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
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Switch(
                    checked = nightMode,
                    onCheckedChange = onToggleNightMode,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                        checkedTrackColor = MaterialTheme.colorScheme.primary
                    ),
                    modifier = Modifier.testTag("mag_night_mode_switch")
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Section 3: Button & control layout preferences
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Disposición de botones",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OptionSegmentRow(
                    title = "Lado del zoom",
                    options = ZoomSide.entries.map { it.label },
                    selectedIndex = ZoomSide.entries.indexOf(layoutPrefs.zoomSide),
                    tagPrefix = "mag_opt_zoom_side",
                    onSelect = { idx ->
                        onUpdateLayoutPrefs(layoutPrefs.copy(zoomSide = ZoomSide.entries[idx]))
                    }
                )

                OptionSegmentRow(
                    title = "Orden de botones principales",
                    options = ControlsOrder.entries.map { it.label },
                    selectedIndex = ControlsOrder.entries.indexOf(layoutPrefs.controlsOrder),
                    tagPrefix = "mag_opt_order",
                    onSelect = { idx ->
                        onUpdateLayoutPrefs(layoutPrefs.copy(controlsOrder = ControlsOrder.entries[idx]))
                    }
                )

                OptionSegmentRow(
                    title = "Ubicación de la barra de control",
                    options = ControlsStyle.entries.map { it.label },
                    selectedIndex = ControlsStyle.entries.indexOf(layoutPrefs.controlsStyle),
                    tagPrefix = "mag_opt_style",
                    onSelect = { idx ->
                        onUpdateLayoutPrefs(layoutPrefs.copy(controlsStyle = ControlsStyle.entries[idx]))
                    }
                )
            }
        }
    }
}

@Composable
private fun OptionSegmentRow(
    title: String,
    options: List<String>,
    selectedIndex: Int,
    tagPrefix: String,
    onSelect: (Int) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            options.forEachIndexed { idx, label ->
                val selected = idx == selectedIndex
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (selected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.surfaceContainer
                        )
                        .border(
                            width = 1.dp,
                            color = if (selected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.outlineVariant,
                            shape = RoundedCornerShape(12.dp)
                        )
                        .clickable { onSelect(idx) }
                        .testTag("${tagPrefix}_$idx")
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) MaterialTheme.colorScheme.onPrimary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
