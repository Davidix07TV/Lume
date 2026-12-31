package com.davidix07tv.lume.ai.heuristic

import com.davidix07tv.lume.core.CapturePreset
import com.davidix07tv.lume.core.MathUtil
import kotlin.math.max
import kotlin.math.min

/**
 * Pipeline di miglioramento pura Kotlin: nessun Android, nessuna rete.
 * Lavora su array ARGB (0xAARRGGBB) e restituisce un nuovo array.
 */
object EnhanceCore {
    const val VERSION = "1.0.0"

    private data class Recipe(
        val whiteBalance: Float,
        val levels: Float,
        val contrast: Float,
        val saturation: Float,
        val clarity: Float,
        val monochrome: Boolean
    )

    private fun recipe(preset: CapturePreset): Recipe = when (preset) {
        CapturePreset.AUTO -> Recipe(0.45f, 0.45f, 1.10f, 1.08f, 0.22f, false)
        CapturePreset.NATURALE -> Recipe(0.22f, 0.22f, 1.04f, 1.02f, 0.08f, false)
        CapturePreset.VIVIDO -> Recipe(0.60f, 0.70f, 1.22f, 1.28f, 0.32f, false)
        CapturePreset.MONO -> Recipe(0.20f, 0.55f, 1.14f, 0f, 0.25f, true)
    }

    fun enhance(
        argb: IntArray,
        width: Int,
        height: Int,
        preset: CapturePreset
    ): IntArray {
        require(width > 0 && height > 0 && argb.size >= width * height)
        val n = width * height
        val r = recipe(preset)
        val out = IntArray(n)

        // 1. Statistiche globali: luminanza e bilanciamento gray-world.
        val luma = FloatArray(n)
        var sumR = 0.0
        var sumG = 0.0
        var sumB = 0.0
        for (i in 0 until n) {
            val px = argb[i]
            val cr = (px ushr 16) and 0xFF
            val cg = (px ushr 8) and 0xFF
            val cb = px and 0xFF
            sumR += cr
            sumG += cg
            sumB += cb
            luma[i] = (0.299f * cr + 0.587f * cg + 0.114f * cb) / 255f
        }
        val mean = (sumR + sumG + sumB) / (3.0 * n * 255.0)
        val gainR = MathUtil.clamp(mean / (sumR / (n * 255.0)).coerceAtLeast(0.001), 0.86, 1.14).toFloat()
        val gainG = MathUtil.clamp(mean / (sumG / (n * 255.0)).coerceAtLeast(0.001), 0.86, 1.14).toFloat()
        val gainB = MathUtil.clamp(mean / (sumB / (n * 255.0)).coerceAtLeast(0.001), 0.86, 1.14).toFloat()

        val black = percentile(luma, 0.015f)
        val white = max(percentile(luma, 0.985f), black + 0.12f)
        val wGain = r.whiteBalance
        val bGain = 1f + (gainR - 1f) * wGain
        val gGain = 1f + (gainG - 1f) * wGain
        val oGain = 1f + (gainB - 1f) * wGain

        // 2. Livelli, curva di contrasto, saturazione.
        val base = IntArray(n)
        val adjustedLuma = FloatArray(n)
        for (i in 0 until n) {
            val px = argb[i]
            var cr = (((px ushr 16) and 0xFF) / 255f) * bGain
            var cg = (((px ushr 8) and 0xFF) / 255f) * gGain
            var cb = ((px and 0xFF) / 255f) * oGain

            // Stretch dei livelli limitato per non bruciare le alte luci.
            val lv = MathUtil.clamp01((luma[i] - black) / (white - black))
            val stretched = MathUtil.lerp(luma[i], lv, r.levels)
            val shift = stretched - luma[i]
            cr += shift
            cg += shift
            cb += shift

            val y = MathUtil.clamp01(0.299f * cr + 0.587f * cg + 0.114f * cb)
            val curved = toneCurve(y, r.contrast)
            adjustedLuma[i] = curved

            if (r.monochrome) {
                val v = (curved * 255f).toInt().coerceIn(0, 255)
                base[i] = 0xFF000000.toInt() or (v shl 16) or (v shl 8) or v
            } else {
                val sat = r.saturation
                cr = MathUtil.clamp01(curved + (cr - y) * sat)
                cg = MathUtil.clamp01(curved + (cg - y) * sat)
                cb = MathUtil.clamp01(curved + (cb - y) * sat)
                base[i] = pack(cr, cg, cb)
            }
        }

        // 3. Clarity leggera (unsharp mask sulla luminanza) senza aloni forti.
        if (r.clarity <= 0.001f) {
            for (i in 0 until n) out[i] = base[i] or 0xFF000000.toInt()
            return out
        }

        for (y in 0 until height) {
            for (x in 0 until width) {
                val i = y * width + x
                var acc = 0f
                var cnt = 0
                for (dy in -1..1) {
                    val ny = y + dy
                    if (ny < 0 || ny >= height) continue
                    for (dx in -1..1) {
                        val nx = x + dx
                        if (nx < 0 || nx >= width) continue
                        acc += adjustedLuma[ny * width + nx]
                        cnt++
                    }
                }
                val blur = acc / cnt
                val detail = MathUtil.clamp(adjustedLuma[i] - blur, -0.10f, 0.10f)
                val delta = (detail * r.clarity * 255f).toInt()
                val p = base[i]
                val pr = MathUtil.clamp(((p ushr 16) and 0xFF) + delta, 0, 255)
                val pg = MathUtil.clamp(((p ushr 8) and 0xFF) + delta, 0, 255)
                val pb = MathUtil.clamp((p and 0xFF) + delta, 0, 255)
                out[i] = 0xFF000000.toInt() or (pr shl 16) or (pg shl 8) or pb
            }
        }
        return out
    }

    private fun toneCurve(y: Float, contrast: Float): Float {
        // S-curve morbida ancorata a 0.5.
        val centered = y - 0.5f
        return MathUtil.clamp01(0.5f + centered * contrast * (1f - 0.25f * kotlin.math.abs(centered)))
    }

    private fun percentile(values: FloatArray, q: Float): Float {
        if (values.isEmpty()) return 0f
        val hist = IntArray(256)
        for (v in values) {
            val idx = MathUtil.clamp((v * 255f).toInt(), 0, 255)
            hist[idx]++
        }
        val target = values.size * q
        var acc = 0
        for (i in 0 until 256) {
            acc += hist[i]
            if (acc >= target) return i / 255f
        }
        return 1f
    }

    private fun pack(r: Float, g: Float, b: Float): Int {
        val ir = MathUtil.clamp((r * 255f).toInt(), 0, 255)
        val ig = MathUtil.clamp((g * 255f).toInt(), 0, 255)
        val ib = MathUtil.clamp((b * 255f).toInt(), 0, 255)
        return (ir shl 16) or (ig shl 8) or ib
    }
}
