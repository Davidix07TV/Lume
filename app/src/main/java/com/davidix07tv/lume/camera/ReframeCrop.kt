package com.davidix07tv.lume.camera

import com.davidix07tv.lume.core.FrameSpec
import com.davidix07tv.lume.core.IntRect
import com.davidix07tv.lume.core.MathUtil
import com.davidix07tv.lume.core.NormRect
import kotlin.math.max
import kotlin.math.min

/**
 * Matematica pura del reframing: dal riquadro suggerito WYSIWYG (frazioni del viewport 4:5)
 * alla SCALER_CROP_REGION in pixel dell'active array, passando per il buffer 4:3 di analisi.
 */
object ReframeCrop {
    /**
     * Espande il riquadro 4:5 all'aspetto del buffer 4:3 attorno al centro,
     * mantenendo la stessa regione visibile e rispettando i bordi [0, 1].
     */
    fun desiredRect(
        viewCrop: NormRect,
        viewAspect: Float = FrameSpec.VIEW_ASPECT,
        bufferAspect: Float = FrameSpec.BUFFER_ASPECT
    ): NormRect {
        val crop = viewCrop.clamp01()
        // Il viewport 4:5 occupa il 60% della larghezza del buffer 4:3.
        val viewWidthInBuffer = viewAspect / bufferAspect
        val cxBuffer = (0.5f - viewWidthInBuffer / 2f) + crop.cx * viewWidthInBuffer
        val cyBuffer = crop.cy
        val h = MathUtil.clamp(crop.h, 0.05f, 1f)
        // In coordinate normalizzate del buffer 4:3, u = v dà pixel aspect 4:3.
        var w = h
        var x = cxBuffer - w / 2f
        var y = cyBuffer - h / 2f
        if (x < 0f) { x = 0f; w = min(w, cxBuffer * 2f) }
        if (x + w > 1f) w = 1f - x
        if (y < 0f) y = 0f
        if (y + h > 1f) y = 1f - h
        // Riallinea l'aspetto dopo il clamp.
        w = MathUtil.clamp(w, 0.05f, 1f)
        return NormRect(x, y, w, h).clamp01()
    }

    /**
     * Mappe desiredRect (normalizzato sul buffer di analisi ruotato) nell'active array
     * del sensore, usando resolutionInfo (risoluzione + cropRect) e rotazione CameraX.
     */
    fun cropRegion(
        desired: NormRect,
        bufferWidth: Int,
        bufferHeight: Int,
        cropRect: IntRect,
        rotationDegrees: Int,
        activeArray: IntRect
    ): IntRect {
        require(bufferWidth > 0 && bufferHeight > 0)
        val rot = ((rotationDegrees % 360) + 360) % 360 / 90 * 90
        val corners = listOf(
            desired.x to desired.y,
            desired.right to desired.y,
            desired.x to desired.bottom,
            desired.right to desired.bottom
        )
        var l = Int.MAX_VALUE; var t = Int.MAX_VALUE
        var r = Int.MIN_VALUE; var b = Int.MIN_VALUE
        for ((u, v) in corners) {
            val (sx, sy) = mapToSensor(u, v, cropRect, rot)
            l = minOf(l, sx); r = maxOf(r, sx)
            t = minOf(t, sy); b = maxOf(b, sy)
        }
        var rect = IntRect(l, t, r, b).clampTo(activeArray)
        // La crop region Camera2 deve mantenere l'aspetto del buffer effettivo.
        val desiredAspect = if (rot == 90 || rot == 270) {
            bufferHeight.toFloat() / bufferWidth
        } else {
            bufferWidth.toFloat() / bufferHeight
        }
        rect = fitAspect(rect, desiredAspect, activeArray)
        return rect
    }

    private fun mapToSensor(u: Float, v: Float, crop: IntRect, rot: Int): Pair<Int, Int> {
        val w = crop.width.toFloat()
        val h = crop.height.toFloat()
        return when (rot) {
            0 -> (crop.left + u * w).toInt() to (crop.top + v * h).toInt()
            90 -> (crop.right - v * w).toInt() to (crop.top + u * h).toInt()
            180 -> (crop.right - u * w).toInt() to (crop.bottom - v * h).toInt()
            else -> (crop.left + v * w).toInt() to (crop.bottom - u * h).toInt()
        }
    }

    private fun fitAspect(rect: IntRect, aspect: Float, bounds: IntRect): IntRect {
        if (rect.width <= 0 || rect.height <= 0) return rect
        val current = rect.width.toFloat() / rect.height
        var w = rect.width
        var h = rect.height
        if (current > aspect) w = (h * aspect).toInt().coerceAtLeast(1)
        else h = (w / aspect).toInt().coerceAtLeast(1)
        if (w > bounds.width) {
            w = bounds.width
            h = (w / aspect).toInt().coerceAtLeast(1)
        }
        if (h > bounds.height) {
            h = bounds.height
            w = (h * aspect).toInt().coerceAtLeast(1)
        }
        val cx = (rect.left + rect.right) / 2
        val cy = (rect.top + rect.bottom) / 2
        var l = cx - w / 2
        var t = cy - h / 2
        if (l < bounds.left) l = bounds.left
        if (t < bounds.top) t = bounds.top
        if (l + w > bounds.right) l = bounds.right - w
        if (t + h > bounds.bottom) t = bounds.bottom - h
        return IntRect(l, t, l + w, t + h)
    }

    /** Fattore di zoom equivalente all'area del crop richiesto, limitato a [1, 4]. */
    fun zoomFor(desired: NormRect): Float =
        MathUtil.clamp(1f / maxOf(0.25f, minOf(desired.w, desired.h)), 1f, FrameSpec.ZOOM_MAX)

    /**
     * Punto intermedio dell'animazione di zoom automatico fra due riquadri desiderati
     * (spazio buffer 4:3). [t] viene smussato con smoothstep: partenza e arrivo dolci.
     * `from == null` significa "vista intera 1×" (buffer completo).
     */
    fun interpolate(
        from: NormRect?,
        to: NormRect,
        t: Float
    ): NormRect {
        val start = from ?: NormRect(0f, 0f, 1f, 1f)
        // Estremi esatti: a t=0 si parte dalla vista intera, a t=1 si arriva al target.
        if (t <= 0f) return start.clamp01()
        if (t >= 1f) return to.clamp01()
        val e = MathUtil.smoothstep(0f, 1f, MathUtil.clamp01(t))
        return NormRect(
            MathUtil.lerp(start.x, to.x, e),
            MathUtil.lerp(start.y, to.y, e),
            MathUtil.lerp(start.w, to.w, e),
            MathUtil.lerp(start.h, to.h, e)
        ).clamp01()
    }
}
