package com.vortex.view.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.IOException
import java.io.OutputStream

/**
 * Turns a photo into JPEG, PNG or WebP at its full size. The picture is
 * turned the right way up first, and the camera details (date, camera,
 * location…) are carried over with the "rotate me" note reset, since the
 * pixels no longer need it.
 */
class Converter(context: Context) {
    private val resolver = context.applicationContext.contentResolver
    private val scratch = File(context.cacheDir, "convert").apply { mkdirs() }

    /** Writes [source] as [extension] ("jpg", "png" or "webp") into [out]. */
    fun encode(source: Uri, extension: String, out: OutputStream) {
        val picture = decodeUpright(source)
        // Encoded to a file first, so the camera details can be written into it.
        val file = File.createTempFile("converted", ".$extension", scratch)
        try {
            val flat = if (extension == "jpg" && picture.hasAlpha()) onWhite(picture) else picture
            val written = file.outputStream().use { stream ->
                when (extension) {
                    "jpg" -> flat.compress(Bitmap.CompressFormat.JPEG, 92, stream)
                    "png" -> flat.compress(Bitmap.CompressFormat.PNG, 100, stream)
                    "webp" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        flat.compress(Bitmap.CompressFormat.WEBP_LOSSY, 90, stream)
                    } else {
                        @Suppress("DEPRECATION")
                        flat.compress(Bitmap.CompressFormat.WEBP, 90, stream)
                    }
                    else -> throw IOException("can't write .$extension")
                }
            }
            if (flat !== picture) flat.recycle()
            if (!written) throw IOException("Android couldn't write the $extension")
            copyCameraDetails(source, file)
            file.inputStream().use { it.copyTo(out) }
        } finally {
            picture.recycle()
            file.delete()
        }
    }

    private fun decodeUpright(uri: Uri): Bitmap {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            // Full size; ImageDecoder turns photos the right way up itself.
            return ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, _, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        }
        val raw = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
            ?: throw IOException("not a picture Android can read")
        val degrees = runCatching {
            resolver.openInputStream(uri)?.use { ExifInterface(it).rotationDegrees }
        }.getOrNull() ?: 0
        if (degrees == 0) return raw
        val turned = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, Matrix().apply { postRotate(degrees.toFloat()) }, true)
        if (turned !== raw) raw.recycle()
        return turned
    }

    /** JPEG has no transparency: what was see-through becomes white. */
    private fun onWhite(picture: Bitmap): Bitmap {
        val flat = Bitmap.createBitmap(picture.width, picture.height, Bitmap.Config.ARGB_8888)
        Canvas(flat).apply {
            drawColor(Color.WHITE)
            drawBitmap(picture, 0f, 0f, null)
        }
        return flat
    }

    /** The source's camera details, written into [target]; quietly skipped where a format can't hold them. */
    private fun copyCameraDetails(source: Uri, target: File) {
        runCatching {
            val from = resolver.openInputStream(source)?.use { ExifInterface(it) } ?: return
            val to = ExifInterface(target)
            var any = false
            for (tag in CAMERA_TAGS) {
                val value = from.getAttribute(tag) ?: continue
                to.setAttribute(tag, value)
                any = true
            }
            if (!any) return
            to.setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL.toString())
            to.saveAttributes()
        }
    }

    private companion object {
        val CAMERA_TAGS = listOf(
            ExifInterface.TAG_DATETIME,
            ExifInterface.TAG_DATETIME_ORIGINAL,
            ExifInterface.TAG_DATETIME_DIGITIZED,
            ExifInterface.TAG_OFFSET_TIME,
            ExifInterface.TAG_OFFSET_TIME_ORIGINAL,
            ExifInterface.TAG_MAKE,
            ExifInterface.TAG_MODEL,
            ExifInterface.TAG_SOFTWARE,
            ExifInterface.TAG_ARTIST,
            ExifInterface.TAG_COPYRIGHT,
            ExifInterface.TAG_IMAGE_DESCRIPTION,
            ExifInterface.TAG_F_NUMBER,
            ExifInterface.TAG_EXPOSURE_TIME,
            ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY,
            ExifInterface.TAG_FOCAL_LENGTH,
            ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM,
            ExifInterface.TAG_FLASH,
            ExifInterface.TAG_WHITE_BALANCE,
            ExifInterface.TAG_LENS_MAKE,
            ExifInterface.TAG_LENS_MODEL,
            ExifInterface.TAG_GPS_LATITUDE,
            ExifInterface.TAG_GPS_LATITUDE_REF,
            ExifInterface.TAG_GPS_LONGITUDE,
            ExifInterface.TAG_GPS_LONGITUDE_REF,
            ExifInterface.TAG_GPS_ALTITUDE,
            ExifInterface.TAG_GPS_ALTITUDE_REF,
            ExifInterface.TAG_GPS_TIMESTAMP,
            ExifInterface.TAG_GPS_DATESTAMP,
        )
    }
}
