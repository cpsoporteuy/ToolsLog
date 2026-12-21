package com.example.ui.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Looper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.LocationOff
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.data.ExportUtils
import com.example.data.LocationPoint
import com.example.ui.components.InstrumentCard
import com.example.ui.components.StatusPill
import com.example.ui.components.ToolsLogTopBar
import com.example.utils.LocationUtils
import java.util.Locale

@Composable
fun LocationScreen(
    savedPoints: List<LocationPoint>,
    historyCount: Int,
    onOpenHistory: () -> Unit,
    onSavePoint: (LocationPoint) -> Unit,
    onDeletePoint: (Long) -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val locationManager = remember { context.getSystemService(Context.LOCATION_SERVICE) as LocationManager }

    var hasLocationPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    var currentLocation by remember { mutableStateOf<Location?>(null) }
    var isFetching by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var showSaveDialog by remember { mutableStateOf(false) }

    var activeSignal by remember { mutableStateOf<CancellationSignal?>(null) }
    var activeListener by remember { mutableStateOf<LocationListener?>(null) }

    fun stopListening() {
        activeSignal?.cancel()
        activeSignal = null
        activeListener?.let {
            try {
                locationManager.removeUpdates(it)
            } catch (_: Exception) {
            }
        }
        activeListener = null
    }

    DisposableEffect(Unit) {
        onDispose { stopListening() }
    }

    @SuppressLint("MissingPermission")
    fun captureCurrentLocation() {
        stopListening()
        statusMessage = null
        val providers = buildList {
            if (locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) add(LocationManager.GPS_PROVIDER)
            if (locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) add(LocationManager.NETWORK_PROVIDER)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                locationManager.isProviderEnabled(LocationManager.FUSED_PROVIDER)
            ) {
                add(0, LocationManager.FUSED_PROVIDER)
            }
        }

        if (providers.isEmpty()) {
            isFetching = false
            statusMessage = "Activa el GPS o la ubicación del dispositivo para obtener coordenadas."
            return
        }

        isFetching = true
        // Immediately surface freshest cached location while refining
        var bestCached: Location? = null
        for (p in providers) {
            try {
                val last = locationManager.getLastKnownLocation(p)
                bestCached = LocationUtils.betterLocation(bestCached, last)
            } catch (_: Exception) {
            }
        }
        if (bestCached != null) {
            currentLocation = bestCached
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val primaryProvider = providers.first()
            val signal = CancellationSignal()
            activeSignal = signal
            try {
                locationManager.getCurrentLocation(
                    primaryProvider,
                    signal,
                    ContextCompat.getMainExecutor(context)
                ) { location ->
                    isFetching = false
                    activeSignal = null
                    if (location != null) {
                        currentLocation = location
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onShowMessage("Punto de ubicación actualizado")
                    } else if (currentLocation == null) {
                        statusMessage = "No se obtuvo señal GPS todavía. Intenta al aire libre o en unos segundos."
                    }
                }
            } catch (e: Exception) {
                isFetching = false
                statusMessage = "Error al consultar ubicación: ${e.localizedMessage ?: "desconocido"}"
            }
        } else {
            val listener = object : LocationListener {
                override fun onLocationChanged(location: Location) {
                    currentLocation = location
                    isFetching = false
                    stopListening()
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onShowMessage("Punto de ubicación actualizado")
                }

                @Deprecated("Deprecated in Java")
                override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
                override fun onProviderEnabled(provider: String) = Unit
                override fun onProviderDisabled(provider: String) = Unit
            }
            activeListener = listener
            try {
                locationManager.requestLocationUpdates(
                    providers.first(),
                    0L,
                    0f,
                    listener,
                    Looper.getMainLooper()
                )
            } catch (e: Exception) {
                isFetching = false
                statusMessage = "Error al iniciar GPS: ${e.localizedMessage ?: "desconocido"}"
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        val granted = result[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            result[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        hasLocationPermission = granted
        if (granted) {
            captureCurrentLocation()
        } else {
            statusMessage = "Permiso de ubicación denegado."
        }
    }

    val primaryColor = MaterialTheme.colorScheme.primary
    val secondaryColor = MaterialTheme.colorScheme.secondary
    val tertiaryColor = MaterialTheme.colorScheme.tertiary

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        ToolsLogTopBar(
            toolTitle = stringResource(R.string.nav_location),
            toolSubtitle = "Coordenadas DD / DMS · GPS",
            historyCount = historyCount,
            onOpenHistory = onOpenHistory
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 560.dp)
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Capture current location button card
            InstrumentCard(
                containerColor = MaterialTheme.colorScheme.surface,
                borderColor = if (currentLocation != null) tertiaryColor.copy(alpha = 0.45f)
                else MaterialTheme.colorScheme.outlineVariant
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (!hasLocationPermission) {
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.LocationOff,
                                contentDescription = null,
                                tint = primaryColor,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "Acceso a ubicación",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Permite el acceso al GPS para tomar el punto actual, copiar coordenadas DD/DMS o compartirlas en mapa.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        Button(
                            onClick = {
                                permissionLauncher.launch(
                                    arrayOf(
                                        Manifest.permission.ACCESS_FINE_LOCATION,
                                        Manifest.permission.ACCESS_COARSE_LOCATION
                                    )
                                )
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("location_request_permission_button")
                        ) {
                            Text(text = "Permitir ubicación")
                        }
                    } else {
                        Button(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                captureCurrentLocation()
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .testTag("location_capture_button"),
                            colors = ButtonDefaults.buttonColors(containerColor = primaryColor)
                        ) {
                            if (isFetching) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    strokeWidth = 2.dp
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(text = "Obteniendo punto GPS...")
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.MyLocation,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(text = if (currentLocation == null) "Tomar punto actual" else "Actualizar ubicación")
                            }
                        }

                        statusMessage?.let { msg ->
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = msg,
                                style = MaterialTheme.typography.bodyMedium,
                                color = primaryColor,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }

            // Active captured location readout
            currentLocation?.let { loc ->
                val ddPair = LocationUtils.formatDecimalPair(loc.latitude, loc.longitude)
                val dmsPair = LocationUtils.formatDmsPair(loc.latitude, loc.longitude)
                val accMeters = if (loc.hasAccuracy()) loc.accuracy else null
                val altMeters = if (loc.hasAltitude()) loc.altitude else null
                val quality = LocationUtils.accuracyQuality(accMeters)
                val qualityColor = when (quality) {
                    "Alta" -> tertiaryColor
                    "Media" -> primaryColor
                    else -> MaterialTheme.colorScheme.error
                }

                InstrumentCard(
                    borderColor = primaryColor.copy(alpha = 0.45f)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Punto actual",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            StatusPill(
                                text = "${LocationUtils.providerDisplayName(loc.provider)} · $quality",
                                accentColor = qualityColor
                            )
                        }

                        // DD Coordinate box
                        CoordinateRowCard(
                            label = "Grados decimales (DD)",
                            value = ddPair,
                            accent = primaryColor,
                            onCopy = {
                                LocationUtils.copyToClipboard(context, "Coordenadas DD", ddPair)
                                onShowMessage("Coordenadas DD copiadas")
                            },
                            copyTag = "location_copy_dd"
                        )

                        // DMS Coordinate box
                        CoordinateRowCard(
                            label = "Grados, min y seg (DMS)",
                            value = dmsPair,
                            accent = secondaryColor,
                            onCopy = {
                                LocationUtils.copyToClipboard(context, "Coordenadas DMS", dmsPair)
                                onShowMessage("Coordenadas DMS copiadas")
                            },
                            copyTag = "location_copy_dms"
                        )

                        // Telemetry strip
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            MiniMetric(
                                label = "Precisión",
                                value = accMeters?.let { "±${String.format(Locale.US, "%.1f m", it)}" } ?: "—",
                                modifier = Modifier.weight(1f)
                            )
                            MiniMetric(
                                label = "Altitud",
                                value = altMeters?.let { String.format(Locale.US, "%.1f m", it) } ?: "—",
                                modifier = Modifier.weight(1f)
                            )
                            MiniMetric(
                                label = "Hora",
                                value = ExportUtils.formatTimestamp(loc.time).substringAfter(" "),
                                modifier = Modifier.weight(1f)
                            )
                        }

                        // Share / Map / Save actions
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    val msg = LocationUtils.buildShareMessage(
                                        label = "Punto GPS",
                                        lat = loc.latitude,
                                        lon = loc.longitude,
                                        accuracyMeters = accMeters,
                                        altitudeMeters = altMeters
                                    )
                                    LocationUtils.shareText(context, "Ubicación ToolsLog", msg)
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("location_share_button")
                            ) {
                                Icon(Icons.Rounded.Share, null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Compartir", maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = {
                                    val opened = LocationUtils.openInMaps(context, loc.latitude, loc.longitude, "Punto ToolsLog")
                                    if (!opened) onShowMessage("No hay aplicación de mapas instalada")
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("location_open_map_button")
                            ) {
                                Icon(Icons.Rounded.Map, null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Mapa", maxLines = 1)
                            }
                        }

                        Button(
                            onClick = { showSaveDialog = true },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("location_save_point_button"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = tertiaryColor,
                                contentColor = MaterialTheme.colorScheme.onTertiary
                            )
                        ) {
                            Icon(Icons.Rounded.BookmarkAdd, null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Guardar punto con nota")
                        }
                    }
                }
            }

            // Saved location points list
            if (savedPoints.isNotEmpty()) {
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Puntos guardados (${savedPoints.size})",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "Guardado local",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                savedPoints.forEach { point ->
                    val dd = LocationUtils.formatDecimalPair(point.latitude, point.longitude)
                    InstrumentCard {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = point.label,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = dd,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = primaryColor
                                    )
                                }
                                Text(
                                    text = ExportUtils.formatTimestamp(point.createdAt),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (point.note.isNotBlank()) {
                                Text(
                                    text = point.note,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                IconButton(
                                    onClick = {
                                        LocationUtils.copyToClipboard(context, point.label, dd)
                                        onShowMessage("Coordenadas copiadas")
                                    }
                                ) {
                                    Icon(Icons.Rounded.ContentCopy, "Copiar", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                                }
                                IconButton(
                                    onClick = {
                                        val msg = LocationUtils.buildShareMessage(
                                            point.label, point.latitude, point.longitude,
                                            point.accuracyMeters, point.altitudeMeters, point.note
                                        )
                                        LocationUtils.shareText(context, point.label, msg)
                                    }
                                ) {
                                    Icon(Icons.Rounded.Share, "Compartir", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                                }
                                IconButton(
                                    onClick = {
                                        val opened = LocationUtils.openInMaps(context, point.latitude, point.longitude, point.label)
                                        if (!opened) onShowMessage("No hay aplicación de mapas instalada")
                                    }
                                ) {
                                    Icon(Icons.Rounded.Map, "Abrir en mapa", tint = secondaryColor, modifier = Modifier.size(20.dp))
                                }
                                IconButton(
                                    onClick = {
                                        onDeletePoint(point.id)
                                        onShowMessage("Punto eliminado")
                                    }
                                ) {
                                    Icon(Icons.Rounded.DeleteOutline, "Eliminar", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(20.dp))
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
        }
    }

    if (showSaveDialog && currentLocation != null) {
        val loc = currentLocation!!
        var labelText by remember { mutableStateOf("Punto ${savedPoints.size + 1}") }
        var noteText by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showSaveDialog = false },
            title = { Text("Guardar punto GPS") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = LocationUtils.formatDecimalPair(loc.latitude, loc.longitude),
                        style = MaterialTheme.typography.labelSmall,
                        color = primaryColor
                    )
                    OutlinedTextField(
                        value = labelText,
                        onValueChange = { labelText = it },
                        label = { Text("Nombre del punto") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = noteText,
                        onValueChange = { noteText = it },
                        label = { Text("Nota opcional") },
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSavePoint(
                            LocationPoint(
                                label = labelText.trim().ifBlank { "Punto GPS" },
                                latitude = loc.latitude,
                                longitude = loc.longitude,
                                accuracyMeters = if (loc.hasAccuracy()) loc.accuracy else null,
                                altitudeMeters = if (loc.hasAltitude()) loc.altitude else null,
                                provider = LocationUtils.providerDisplayName(loc.provider),
                                note = noteText.trim()
                            )
                        )
                        showSaveDialog = false
                        onShowMessage("Punto guardado")
                    }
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
private fun CoordinateRowCard(
    label: String,
    value: String,
    accent: androidx.compose.ui.graphics.Color,
    onCopy: () -> Unit,
    copyTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(1.dp, accent.copy(alpha = 0.25f), RoundedCornerShape(14.dp))
            .padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = accent
            )
        }
        IconButton(
            onClick = onCopy,
            modifier = Modifier.testTag(copyTag)
        ) {
            Icon(
                imageVector = Icons.Rounded.ContentCopy,
                contentDescription = "Copiar $label",
                tint = accent,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun MiniMetric(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1
        )
    }
}
