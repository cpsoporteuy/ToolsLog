package com.example.utils

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.location.Location
import android.net.Uri
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor

object LocationUtils {

    fun formatDecimalPair(lat: Double, lon: Double): String {
        return String.format(Locale.US, "%.6f, %.6f", lat, lon)
    }

    fun formatDms(coordinate: Double, isLatitude: Boolean): String {
        val dir = if (isLatitude) {
            if (coordinate >= 0) "N" else "S"
        } else {
            if (coordinate >= 0) "E" else "O"
        }
        val absCoord = abs(coordinate)
        val degrees = floor(absCoord).toInt()
        val minutesFull = (absCoord - degrees) * 60.0
        val minutes = floor(minutesFull).toInt()
        val seconds = (minutesFull - minutes) * 60.0
        return String.format(Locale.US, "%d° %02d' %04.1f\" %s", degrees, minutes, seconds, dir)
    }

    fun formatDmsPair(lat: Double, lon: Double): String {
        return "${formatDms(lat, true)}, ${formatDms(lon, false)}"
    }

    fun mapsUrl(lat: Double, lon: Double): String {
        val latStr = String.format(Locale.US, "%.6f", lat)
        val lonStr = String.format(Locale.US, "%.6f", lon)
        return "https://maps.google.com/?q=$latStr,$lonStr"
    }

    fun osmUrl(lat: Double, lon: Double): String {
        val latStr = String.format(Locale.US, "%.6f", lat)
        val lonStr = String.format(Locale.US, "%.6f", lon)
        return "https://www.openstreetmap.org/?mlat=$latStr&mlon=$lonStr#map=17/$latStr/$lonStr"
    }

    fun buildShareMessage(
        label: String,
        lat: Double,
        lon: Double,
        accuracyMeters: Float?,
        altitudeMeters: Double?,
        note: String = ""
    ): String {
        val sb = StringBuilder()
        sb.appendLine("ToolsLog · $label")
        sb.appendLine("DD: ${formatDecimalPair(lat, lon)}")
        sb.appendLine("DMS: ${formatDmsPair(lat, lon)}")
        accuracyMeters?.let { sb.appendLine("Precisión: ±${String.format(Locale.US, "%.1f", it)} m") }
        altitudeMeters?.let { sb.appendLine("Altitud: ${String.format(Locale.US, "%.1f", it)} m") }
        if (note.isNotBlank()) sb.appendLine("Nota: $note")
        sb.appendLine("Mapa: ${mapsUrl(lat, lon)}")
        return sb.toString().trim()
    }

    fun copyToClipboard(context: Context, label: String, text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
    }

    fun shareText(context: Context, title: String, text: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(intent, title))
    }

    fun openInMaps(context: Context, lat: Double, lon: Double, label: String): Boolean {
        val latStr = String.format(Locale.US, "%.6f", lat)
        val lonStr = String.format(Locale.US, "%.6f", lon)
        val geoUri = Uri.parse("geo:$latStr,$lonStr?q=$latStr,$lonStr(${Uri.encode(label)})")
        val geoIntent = Intent(Intent.ACTION_VIEW, geoUri)
        if (geoIntent.resolveActivity(context.packageManager) != null) {
            context.startActivity(geoIntent)
            return true
        }
        val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse(mapsUrl(lat, lon)))
        return try {
            context.startActivity(webIntent)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun providerDisplayName(provider: String?): String {
        return when (provider?.lowercase(Locale.US)) {
            "gps" -> "GPS"
            "network" -> "Red"
            "fused" -> "Fusionado"
            "passive" -> "Pasivo"
            else -> provider ?: "Sistema"
        }
    }

    fun accuracyQuality(accuracyMeters: Float?): String {
        if (accuracyMeters == null) return "Sin datos"
        return when {
            accuracyMeters <= 8f -> "Alta"
            accuracyMeters <= 25f -> "Media"
            else -> "Baja"
        }
    }

    fun betterLocation(a: Location?, b: Location?): Location? {
        if (a == null) return b
        if (b == null) return a
        val timeDelta = b.time - a.time
        val isMuchNewer = timeDelta > 120_000
        val isMuchOlder = timeDelta < -120_000
        if (isMuchNewer) return b
        if (isMuchOlder) return a
        val accuracyDelta = b.accuracy - a.accuracy
        return if (accuracyDelta <= 0f || (timeDelta > 0 && accuracyDelta < 20f)) b else a
    }
}
