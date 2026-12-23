package com.example.utils

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import android.media.ExifInterface
import android.graphics.Matrix
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object GalleryUtils {
    private const val ALBUM_FOLDER = "ToolsLog"

    fun needsLegacyStoragePermission(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.Q

    fun hasLegacyStoragePermission(context: Context): Boolean {
        if (!needsLegacyStoragePermission()) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.WRITE_EXTERNAL_STORAGE
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun buildFileName(prefix: String): String {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())
        return "${prefix}_$stamp.jpg"
    }

    fun applyColorMatrix(source: Bitmap, matrixValues: FloatArray): Bitmap {
        val out = Bitmap.createBitmap(
            source.width,
            source.height,
            Bitmap.Config.ARGB_8888
        )
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(ColorMatrix(matrixValues))
        }
        canvas.drawBitmap(source, 0f, 0f, paint)
        return out
    }

    fun saveBitmapToGallery(
        context: Context,
        bitmap: Bitmap,
        colorMatrixValues: FloatArray? = null,
        prefix: String = "ToolsLog"
    ): Result<Uri> = runCatching {
        val toSave = if (colorMatrixValues != null) {
            applyColorMatrix(bitmap, colorMatrixValues)
        } else {
            bitmap
        }
        val ownsCopy = toSave !== bitmap
        try {
            saveStreamToGallery(context, buildFileName(prefix)) { out ->
                val ok = toSave.compress(Bitmap.CompressFormat.JPEG, 92, out)
                if (!ok) error("No se pudo comprimir la imagen")
            }
        } finally {
            if (ownsCopy) {
                toSave.recycle()
            }
        }
    }

    fun saveImageFileToGallery(
        context: Context,
        sourceFile: File,
        colorMatrixValues: FloatArray? = null,
        prefix: String = "ToolsLog"
    ): Result<Uri> = runCatching {
        if (!sourceFile.exists() || sourceFile.length() == 0L) {
            error("Archivo de foto inválido")
        }
        if (colorMatrixValues == null) {
            saveStreamToGallery(context, buildFileName(prefix)) { out ->
                sourceFile.inputStream().use { input ->
                    input.copyTo(out)
                }
            }
        } else {
            val raw = BitmapFactory.decodeFile(sourceFile.absolutePath)
                ?: error("No se pudo decodificar la captura")
            val oriented = applyExifOrientation(raw, sourceFile)
            val filtered = applyColorMatrix(oriented, colorMatrixValues)
            try {
                saveStreamToGallery(context, buildFileName(prefix)) { out ->
                    val ok = filtered.compress(Bitmap.CompressFormat.JPEG, 92, out)
                    if (!ok) error("No se pudo comprimir la imagen")
                }
            } finally {
                filtered.recycle()
                if (oriented !== raw) oriented.recycle()
                raw.recycle()
            }
        }
    }

    private fun applyExifOrientation(bitmap: Bitmap, file: File): Bitmap {
        val orientation = try {
            ExifInterface(file.absolutePath).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        } catch (_: Exception) {
            ExifInterface.ORIENTATION_NORMAL
        }
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
            else -> return bitmap
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    private fun saveStreamToGallery(
        context: Context,
        displayName: String,
        writer: (java.io.OutputStream) -> Unit
    ): Uri {
        val resolver = context.contentResolver
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(
                    MediaStore.Images.Media.RELATIVE_PATH,
                    "${Environment.DIRECTORY_PICTURES}/$ALBUM_FOLDER"
                )
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: error("No se pudo crear el archivo en la galería")
            try {
                val stream = resolver.openOutputStream(uri)
                    ?: error("No se pudo abrir el flujo de salida")
                stream.use { writer(it) }
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                uri
            } catch (e: Exception) {
                resolver.delete(uri, null, null)
                throw e
            }
        } else {
            @Suppress("DEPRECATION")
            val picturesDir = Environment.getExternalStoragePublicDirectory(
                Environment.DIRECTORY_PICTURES
            )
            val targetDir = File(picturesDir, ALBUM_FOLDER).apply { mkdirs() }
            val targetFile = File(targetDir, displayName)
            FileOutputStream(targetFile).use { writer(it) }
            MediaScannerConnection.scanFile(
                context,
                arrayOf(targetFile.absolutePath),
                arrayOf("image/jpeg"),
                null
            )
            Uri.fromFile(targetFile)
        }
    }
}
