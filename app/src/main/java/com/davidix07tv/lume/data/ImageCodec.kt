package com.davidix07tv.lume.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.YuvImage
import androidx.camera.core.ImageProxy
import androidx.exifinterface.media.ExifInterface
import com.davidix07tv.lume.core.FrameSpec
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.min

data class DecodedImage(val argb: IntArray, val width: Int, val height: Int)

/** Decodifica, rotazione EXIF, crop 4:5, ridimensionamento e codifica JPEG (tutto on-device). */
object ImageCodec {
    const val QUALITY_ORIGINAL = 95
    const val QUALITY_ENHANCED = 93

    data class Result(val jpeg: ByteArray, val argb: IntArray, val width: Int, val height: Int)

    fun decode(bytes: ByteArray, maxLongSide: Int = FrameSpec.CAPTURE_MAX_LONG_SIDE): DecodedImage {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val rotation = exifRotation(bytes)
        val swapped = rotation == 90 || rotation == 270
        val srcW = if (swapped) bounds.outHeight else bounds.outWidth
        val srcH = if (swapped) bounds.outWidth else bounds.outHeight
        val sample = max(1, max(srcW, srcH) / maxLongSide)
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
            ?: throw IllegalArgumentException("Impossibile decodificare JPEG")
        return fromBitmap(rotated(raw, rotation))
    }

    fun decodeAsset(context: Context, assetPath: String): DecodedImage {
        val bytes = context.assets.open(assetPath).use { it.readBytes() }
        return decode(bytes)
    }

    /** Converte un ImageProxy YUV_420_888 in JPEG orientato, pronto per ImageCodec.decode. */
    fun captureToJpeg(image: ImageProxy, rotationDegrees: Int): ByteArray {
        val nv21 = toNv21(image)
        val yuv = YuvImage(nv21, ImageFormat.NV21, image.width, image.height, null)
        val out = ByteArrayOutputStream()
        yuv.compressToJpeg(Rect(0, 0, image.width, image.height), QUALITY_ORIGINAL, out)
        val raw = BitmapFactory.decodeByteArray(out.toByteArray(), 0, out.size())
            ?: throw IllegalArgumentException("Frame foto non decodificabile")
        val oriented = rotated(raw, rotationDegrees)
        val jpeg = ByteArrayOutputStream()
        oriented.compress(Bitmap.CompressFormat.JPEG, QUALITY_ORIGINAL, jpeg)
        oriented.recycle()
        return jpeg.toByteArray()
    }

    fun exifRotation(bytes: ByteArray): Int = try {
        val exif = ExifInterface(java.io.ByteArrayInputStream(bytes))
        when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90
            ExifInterface.ORIENTATION_ROTATE_180 -> 180
            ExifInterface.ORIENTATION_ROTATE_270 -> 270
            else -> 0
        }
    } catch (_: Exception) {
        0
    }

    /** Crop centrale 4:5 e scala fino a maxLongSide, restituendo anche i byte JPEG. */
    fun prepare(
        argb: IntArray,
        width: Int,
        height: Int,
        quality: Int = QUALITY_ORIGINAL,
        maxLongSide: Int = FrameSpec.CAPTURE_MAX_LONG_SIDE
    ): Result {
        val cropped = crop45(argb, width, height)
        val scaled = scaleMaxSide(cropped.argb, cropped.width, cropped.height, maxLongSide)
        return Result(
            jpeg = encodeJpeg(scaled.argb, scaled.width, scaled.height, quality),
            argb = scaled.argb,
            width = scaled.width,
            height = scaled.height
        )
    }

    fun crop45(argb: IntArray, width: Int, height: Int): DecodedImage {
        val aspect = FrameSpec.VIEW_ASPECT
        var cw = width.toFloat()
        var ch = height.toFloat()
        if (cw / ch > aspect) cw = ch * aspect else ch = cw / aspect
        val left = ((width - cw) / 2f).toInt().coerceIn(0, width - 1)
        val top = ((height - ch) / 2f).toInt().coerceIn(0, height - 1)
        val outW = cw.toInt().coerceAtLeast(1).coerceAtMost(width - left)
        val outH = ch.toInt().coerceAtLeast(1).coerceAtMost(height - top)
        val out = IntArray(outW * outH)
        for (y in 0 until outH) {
            System.arraycopy(argb, (top + y) * width + left, out, y * outW, outW)
        }
        return DecodedImage(out, outW, outH)
    }

    fun scaleMaxSide(argb: IntArray, width: Int, height: Int, maxLongSide: Int): DecodedImage {
        val longSide = max(width, height)
        if (longSide <= maxLongSide) return DecodedImage(argb, width, height)
        val factor = maxLongSide.toFloat() / longSide
        val outW = max(1, (width * factor).toInt())
        val outH = max(1, (height * factor).toInt())
        val out = IntArray(outW * outH)
        for (dy in 0 until outH) {
            val sy = min(height - 1, (dy * height / outH))
            for (dx in 0 until outW) {
                val sx = min(width - 1, (dx * width / outW))
                out[dy * outW + dx] = argb[sy * width + sx]
            }
        }
        return DecodedImage(out, outW, outH)
    }

    fun encodeJpeg(argb: IntArray, width: Int, height: Int, quality: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bitmap.setPixels(argb, 0, width, 0, 0, width, height)
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
        bitmap.recycle()
        return out.toByteArray()
    }

    fun thumbnail(argb: IntArray, width: Int, height: Int, size: Int = 240): ByteArray {
        val scaled = scaleMaxSide(argb, width, height, size)
        return encodeJpeg(scaled.argb, scaled.width, scaled.height, 82)
    }

    private fun fromBitmap(bitmap: Bitmap): DecodedImage {
        val w = bitmap.width
        val h = bitmap.height
        val argb = IntArray(w * h)
        bitmap.getPixels(argb, 0, w, 0, 0, w, h)
        return DecodedImage(argb, w, h)
    }

    private fun rotated(bitmap: Bitmap, degrees: Int): Bitmap {
        val angle = ((degrees % 360) + 360) % 360
        if (angle == 0) return bitmap
        val matrix = Matrix().apply { postRotate(angle.toFloat()) }
        val out = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (out !== bitmap) bitmap.recycle()
        return out
    }

    private fun toNv21(image: ImageProxy): ByteArray {
        val y = image.planes[0]
        val u = image.planes[1]
        val v = image.planes[2]
        val w = image.width
        val h = image.height
        val yBuf = y.buffer.duplicate()
        val uBuf = u.buffer.duplicate()
        val vBuf = v.buffer.duplicate()
        val nv21 = ByteArray(w * h * 3 / 2)
        for (row in 0 until h) {
            yBuf.position(row * y.rowStride)
            yBuf.get(nv21, row * w, w)
        }
        val uvRows = h / 2
        for (row in 0 until uvRows) {
            val uStart = row * u.rowStride
            val vStart = row * v.rowStride
            val dst = w * h + row * w
            for (col in 0 until w / 2) {
                nv21[dst + col * 2] = vBuf.get(vStart + col * v.pixelStride)
                nv21[dst + col * 2 + 1] = uBuf.get(uStart + col * u.pixelStride)
            }
        }
        return nv21
    }
}
