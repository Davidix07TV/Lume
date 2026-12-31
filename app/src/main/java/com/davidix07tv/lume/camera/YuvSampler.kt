package com.davidix07tv.lume.camera

import com.davidix07tv.lume.core.FrameSpec
import com.davidix07tv.lume.core.MathUtil
import java.nio.ByteBuffer
import kotlin.math.max
import kotlin.math.min

/**
 * Converte un frame YUV_420_888 in ARGB 144×180, pura Kotlin (nessuna dipendenza Android).
 *
 * - crop centrale 4:5 nello spazio ruotato, in modo che analisi, preview e foto coprano
 *   la stessa regione;
 * - rotazione 0/90/180/270;
 * - planar e semi-planar con stride arbitrari;
 * - mirror per la fotocamera frontale.
 */
object YuvSampler {
    fun sample(
        yPlane: ByteBuffer,
        uPlane: ByteBuffer,
        vPlane: ByteBuffer,
        lumaRowStride: Int,
        chromaRowStride: Int,
        chromaPixelStride: Int,
        width: Int,
        height: Int,
        rotationDegrees: Int,
        mirror: Boolean = false,
        outWidth: Int = FrameSpec.ANALYSIS_WIDTH,
        outHeight: Int = FrameSpec.ANALYSIS_HEIGHT
    ): IntArray {
        require(width > 0 && height > 0 && outWidth > 0 && outHeight > 0)
        val rot = ((rotationDegrees % 360) + 360) % 360 / 90 * 90
        val dw = if (rot == 90 || rot == 270) height else width
        val dh = if (rot == 90 || rot == 270) width else height
        val targetAspect = outWidth.toFloat() / outHeight

        val cropW: Float
        val cropH: Float
        if (dw.toFloat() / dh > targetAspect) {
            cropH = dh.toFloat()
            cropW = cropH * targetAspect
        } else {
            cropW = dw.toFloat()
            cropH = cropW / targetAspect
        }
        val left = (dw - cropW) * 0.5f
        val top = (dh - cropH) * 0.5f

        val out = IntArray(outWidth * outHeight)
        val cStride = max(1, chromaPixelStride)
        // I piani semi-planari condividono un buffer: U a position 0, V a position 1.
        // Gli accessi assoluti (get(index)) ignorano la position, va sommata come base.
        val yBase = yPlane.position()
        val uBase = uPlane.position()
        val vBase = vPlane.position()

        for (dy in 0 until outHeight) {
            val ry = top + (dy + 0.5f) * cropH / outHeight
            for (dx in 0 until outWidth) {
                var rx = left + (dx + 0.5f) * cropW / outWidth
                if (mirror) rx = dw - 1f - rx

                val bx: Int
                val by: Int
                when (rot) {
                    0 -> { bx = MathUtil.clamp(rx.toInt(), 0, width - 1); by = MathUtil.clamp(ry.toInt(), 0, height - 1) }
                    90 -> { bx = MathUtil.clamp(ry.toInt(), 0, width - 1); by = MathUtil.clamp((height - 1f - rx).toInt(), 0, height - 1) }
                    180 -> { bx = MathUtil.clamp((width - 1f - rx).toInt(), 0, width - 1); by = MathUtil.clamp((height - 1f - ry).toInt(), 0, height - 1) }
                    else -> { bx = MathUtil.clamp((width - 1f - ry).toInt(), 0, width - 1); by = MathUtil.clamp(rx.toInt(), 0, height - 1) }
                }

                val yIdx = min(by * lumaRowStride + bx, yPlane.capacity() - 1 - yBase)
                val y = yPlane.get(max(yBase, yBase + yIdx)).toInt() and 0xFF
                val cIdx = (by / 2) * chromaRowStride + (bx / 2) * cStride
                val uIdx = cIdx + uBase
                val vIdx = cIdx + vBase
                val u = if (uIdx in 0 until uPlane.capacity()) uPlane.get(uIdx).toInt() and 0xFF else 128
                val v = if (vIdx in 0 until vPlane.capacity()) vPlane.get(vIdx).toInt() and 0xFF else 128

                val c = y - 16
                val d = u - 128
                val e = v - 128
                val r = MathUtil.clamp((298 * c + 409 * e + 128) shr 8, 0, 255)
                val g = MathUtil.clamp((298 * c - 100 * d - 208 * e + 128) shr 8, 0, 255)
                val b = MathUtil.clamp((298 * c + 516 * d + 128) shr 8, 0, 255)
                out[dy * outWidth + dx] = 0xFF000000.toInt() or (r shl 16) or (g shl 8) or b
            }
        }
        return out
    }
}
