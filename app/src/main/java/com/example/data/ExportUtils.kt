package com.example.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object ExportUtils {

    private val fileDateFormatter = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
    private val displayDateFormatter = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())

    fun formatTimestamp(millis: Long): String {
        return displayDateFormatter.format(Date(millis))
    }

    fun formatMeasurementValue(value: Double, unit: String): String {
        val formatted = when (unit) {
            "m" -> String.format(Locale.US, "%.2f", value)
            "cm", "in" -> String.format(Locale.US, "%.2f", value)
            else -> String.format(Locale.US, "%.1f", value)
        }
        return "$formatted $unit"
    }

    fun suggestedCsvFileName(): String {
        return "ToolsLog_Mediciones_${fileDateFormatter.format(Date())}.csv"
    }

    fun buildCsvContent(records: List<MeasurementRecord>): String {
        val sb = StringBuilder()
        // UTF-8 BOM for clean accent handling in spreadsheet apps
        sb.append('\uFEFF')
        sb.appendLine("Fecha,Nombre,Tipo,Medida,Unidad,Referencia,TamañoRefMM,Focal35mm,Nota")
        records.forEach { rec ->
            val modeLabel = if (rec.mode == MeasureMode.DISTANCE.name) "Distancia" else "Objeto"
            val focalStr = rec.focalLength35mm?.let { String.format(Locale.US, "%.1f", it) } ?: ""
            sb.append(csvCell(formatTimestamp(rec.createdAt))).append(',')
            sb.append(csvCell(rec.label)).append(',')
            sb.append(csvCell(modeLabel)).append(',')
            sb.append(csvCell(String.format(Locale.US, "%.3f", rec.value))).append(',')
            sb.append(csvCell(rec.unit)).append(',')
            sb.append(csvCell(rec.referenceName)).append(',')
            sb.append(csvCell(String.format(Locale.US, "%.2f", rec.referenceRealSizeMm))).append(',')
            sb.append(csvCell(focalStr)).append(',')
            sb.append(csvCell(rec.note))
            sb.appendLine()
        }
        return sb.toString()
    }

    fun buildSummaryText(records: List<MeasurementRecord>): String {
        val sb = StringBuilder()
        sb.appendLine("ToolsLog · Historial de mediciones (${records.size})")
        sb.appendLine("-----------------------------------")
        records.forEachIndexed { index, rec ->
            val modeLabel = if (rec.mode == MeasureMode.DISTANCE.name) "Distancia a cámara" else "Medida de objeto"
            sb.appendLine("${index + 1}. ${rec.label} — ${formatMeasurementValue(rec.value, rec.unit)}")
            sb.appendLine("   $modeLabel · Ref: ${rec.referenceName} (${formatTimestamp(rec.createdAt)})")
            if (rec.note.isNotBlank()) {
                sb.appendLine("   Nota: ${rec.note}")
            }
            sb.appendLine()
        }
        return sb.toString().trim()
    }

    fun shareTextSummary(context: Context, title: String, text: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(intent, title))
    }

    fun shareCsvFile(context: Context, records: List<MeasurementRecord>): Result<Unit> {
        return try {
            val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val file = File(exportDir, suggestedCsvFileName())
            file.writeText(buildCsvContent(records), Charsets.UTF_8)
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/csv"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "ToolsLog · Mediciones CSV")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "Exportar CSV"))
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun writeCsvToUri(context: Context, uri: Uri, records: List<MeasurementRecord>): Result<Unit> {
        return try {
            context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(buildCsvContent(records).toByteArray(Charsets.UTF_8))
                out.flush()
            } ?: return Result.failure(IllegalStateException("No se pudo abrir el destino."))
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun csvCell(raw: String): String {
        val escaped = raw.replace("\"", "\"\"")
        return if (escaped.contains(',') || escaped.contains('"') || escaped.contains('\n') || escaped.contains('\r')) {
            "\"$escaped\""
        } else {
            escaped
        }
    }
}
