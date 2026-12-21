package com.example.utils

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.ExifInterface
import android.net.Uri
import kotlin.math.hypot
import kotlin.math.max

object ImageUtils {

    fun decodeOrientedBitmap(context: Context, uri: Uri, maxDim: Int = 1800): Bitmap? {
        return try {
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, boundsOpts)
            }
            val origW = boundsOpts.outWidth
            val origH = boundsOpts.outHeight
            if (origW <= 0 || origH <= 0) return null

            var sampleSize = 1
            val longest = max(origW, origH)
            while (longest / sampleSize > maxDim * 2) {
                sampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            } ?: return null

            val rotationDegrees = readExifRotation(context, uri)
            val scaledOrRotated = applyRotationAndScale(decoded, rotationDegrees, maxDim)
            if (scaledOrRotated !== decoded) decoded.recycle()
            scaledOrRotated
        } catch (_: Exception) {
            null
        }
    }

    private fun readExifRotation(context: Context, uri: Uri): Float {
        return try {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val exif = ExifInterface(stream)
                when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            } ?: 0f
        } catch (_: Exception) {
            0f
        }
    }

    private fun applyRotationAndScale(src: Bitmap, degrees: Float, maxDim: Int): Bitmap {
        val longest = max(src.width, src.height)
        val scale = if (longest > maxDim) maxDim.toFloat() / longest.toFloat() else 1f
        if (degrees == 0f && scale == 1f) return src
        val matrix = Matrix().apply {
            if (degrees != 0f) postRotate(degrees)
            if (scale != 1f) postScale(scale, scale)
        }
        return Bitmap.createBitmap(src, 0, 0, src.width, src.height, matrix, true)
    }

    /**
     * Reads back camera 35mm-equivalent focal length from Camera2 characteristics.
     * Falls back to typical smartphone wide lens (26 mm) if unavailable.
     */
    fun getDeviceFocalLength35mm(context: Context): Double {
        return try {
            val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            for (id in cm.cameraIdList) {
                val chars = cm.getCameraCharacteristics(id)
                val facing = chars.get(CameraCharacteristics.LENS_FACING)
                if (facing == CameraCharacteristics.LENS_FACING_BACK) {
                    val focalLengths = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)
                    val sensorSize = chars.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)
                    if (focalLengths != null && focalLengths.isNotEmpty() && sensorSize != null) {
                        val sensorDiag = hypot(sensorSize.width.toDouble(), sensorSize.height.toDouble())
                        if (sensorDiag > 0.0) {
                            val fullFrameDiag = hypot(36.0, 24.0)
                            val cropFactor = fullFrameDiag / sensorDiag
                            val equiv = focalLengths[0].toDouble() * cropFactor
                            if (equiv in 12.0..120.0) return equiv
                        }
                    }
                }
            }
            26.0
        } catch (_: Exception) {
            26.0
        }
    }

    fun findRearFlashCameraId(context: Context): String? {
        return try {
            val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            // Prefer back camera with flash
            for (id in cm.cameraIdList) {
                val chars = cm.getCameraCharacteristics(id)
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                val facing = chars.get(CameraCharacteristics.LENS_FACING)
                if (hasFlash && facing == CameraCharacteristics.LENS_FACING_BACK) return id
            }
            // Fallback to any camera with flash
            cm.cameraIdList.firstOrNull { id ->
                cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
        } catch (_: Exception) {
            null
        }
    }
}
