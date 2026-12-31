package com.davidix07tv.lume.core

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Funzioni numeriche condivise dai nuclei puri Kotlin (nessuna dipendenza Android). */
object MathUtil {
    fun clamp(v: Float, lo: Float, hi: Float): Float = when {
        v < lo -> lo
        v > hi -> hi
        else -> v
    }

    fun clamp(v: Int, lo: Int, hi: Int): Int = when {
        v < lo -> lo
        v > hi -> hi
        else -> v
    }

    fun clamp(v: Double, lo: Double, hi: Double): Double = when {
        v < lo -> lo
        v > hi -> hi
        else -> v
    }

    fun clamp01(v: Float): Float = clamp(v, 0f, 1f)

    fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

    fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        if (edge1 <= edge0) return if (x >= edge1) 1f else 0f
        val t = clamp01((x - edge0) / (edge1 - edge0))
        return t * t * (3f - 2f * t)
    }

    /** Luminanza percettiva BT.601 in [0, 1]. */
    fun luma(argb: Int): Float {
        val r = (argb ushr 16) and 0xFF
        val g = (argb ushr 8) and 0xFF
        val b = argb and 0xFF
        return (0.299f * r + 0.587f * g + 0.114f * b) / 255f
    }

    /** Saturazione HSV approssimata in [0, 1], economica per analisi per-pixel. */
    fun saturation(argb: Int): Float {
        val r = ((argb ushr 16) and 0xFF) / 255f
        val g = ((argb ushr 8) and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f
        val mx = max(r, max(g, b))
        val mn = min(r, min(g, b))
        val d = mx - mn
        return if (mx <= 0f) 0f else d / mx
    }

    /** Distanza euclidea fra due punti normalizzati. */
    fun dist(ax: Float, ay: Float, bx: Float, by: Float): Float {
        val dx = ax - bx
        val dy = ay - by
        return sqrt(dx * dx + dy * dy)
    }

    /** Media mobile pesata usata per stabilizzare i punteggi. */
    fun ema(previous: Float, current: Float, alpha: Float): Float =
        previous + alpha * (current - previous)

    fun wrapAngle(deg: Float): Float {
        var a = deg % 180f
        if (a > 90f) a -= 180f
        if (a < -90f) a += 180f
        return a
    }

    fun absDiff(a: Float, b: Float): Float = abs(a - b)
}
