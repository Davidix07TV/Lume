package com.davidix07tv.lume.core

import kotlin.math.max
import kotlin.math.min

/** Rettangolo in pixel interi, estremi inclusi (come i rettangoli Camera2). */
data class IntRect(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int get() = max(0, right - left)
    val height: Int get() = max(0, bottom - top)
    val area: Long get() = width.toLong() * height.toLong()

    fun clampTo(bounds: IntRect): IntRect = IntRect(
        left = MathUtil.clamp(left, bounds.left, bounds.right),
        top = MathUtil.clamp(top, bounds.top, bounds.bottom),
        right = MathUtil.clamp(right, bounds.left, bounds.right),
        bottom = MathUtil.clamp(bottom, bounds.top, bounds.bottom)
    )

    fun translated(dx: Int, dy: Int): IntRect =
        IntRect(left + dx, top + dy, right + dx, bottom + dy)
}

/** Rettangolo normalizzato in [0, 1], origine in alto a sinistra. */
data class NormRect(val x: Float, val y: Float, val w: Float, val h: Float) {
    val cx: Float get() = x + w / 2f
    val cy: Float get() = y + h / 2f
    val right: Float get() = x + w
    val bottom: Float get() = y + h
    val area: Float get() = w * h

    fun clamp01(): NormRect {
        val nx = MathUtil.clamp01(x)
        val ny = MathUtil.clamp01(y)
        return NormRect(
            nx,
            ny,
            MathUtil.clamp01(min(w, 1f - nx)),
            MathUtil.clamp01(min(h, 1f - ny))
        )
    }

    fun contains(px: Float, py: Float): Boolean =
        px >= x && px <= right && py >= y && py <= bottom

    fun intersection(other: NormRect): NormRect {
        val ix = max(x, other.x)
        val iy = max(y, other.y)
        val ir = min(right, other.right)
        val ib = min(bottom, other.bottom)
        return NormRect(ix, iy, max(0f, ir - ix), max(0f, ib - iy))
    }
}

/** Dimensioni fisse del frame di analisi e geometria comune a tutti gli stream. */
object FrameSpec {
    const val ANALYSIS_WIDTH = 144
    const val ANALYSIS_HEIGHT = 180
    const val VIEW_ASPECT = 0.8f // 4:5
    const val BUFFER_ASPECT = 4f / 3f
    const val CAPTURE_MAX_LONG_SIDE = 1920
    const val ZOOM_MIN = 1.0f
    const val ZOOM_MAX = 4.0f
}

enum class SubjectKind { NONE, PERSON, OBJECT }

enum class GuidanceHint(val label: String) {
    NONE(""),
    LEFT("Spostati a sinistra"),
    RIGHT("Spostati a destra"),
    FORWARD("Fai un passo avanti"),
    BACKWARD("Fai un passo indietro"),
    TILT_UP("Alza leggermente l'angolo"),
    TILT_DOWN("Abbassa leggermente l'angolo"),
    ROTATE_LEFT("Ruota a sinistra"),
    ROTATE_RIGHT("Ruota a destra"),
    AVOID_BACKLIGHT("Evita il controluce"),
    MORE_LIGHT("Cerca più luce"),
    LESS_LIGHT("Attenua la luce"),
    FIND_SUBJECT("Inquadra un soggetto"),
    HOLD_STILL("Tieni fermo"),
    SEARCHING("Inquadratura…"),
    REFINE("Zoom automatico"),
    READY("Scatta ora")
}

/** Risultato dell'analisi euristica su un frame 144×180 ARGB. Tutto in [0, 1] salvo annotazioni. */
data class SceneAnalysis(
    val version: String,
    val meanLuma: Float,
    val clippedHighlights: Float,
    val clippedShadows: Float,
    val contrast: Float,
    val colorfulness: Float,
    val lightQuality: Float,
    val backlight: Float,
    val lightDirection: Float,
    val horizonTiltDeg: Float,
    val horizonConfidence: Float,
    val subject: NormRect?,
    val subjectKind: SubjectKind,
    val subjectCoverage: Float,
    val subjectClipped: Float,
    val edgeClutter: Float,
    val headroom: Float,
    val composition: Float,
    val lighting: Float,
    val stability: Float,
    val motion: Float,
    val spotScore: Int,
    val suggestedCrop: NormRect?,
    val note: String? = null,
    /** Griglia 12×15 di luminanza usata per la stabilità fra frame consecutivi. */
    val grid: FloatArray = FloatArray(0)
) {
    val hasSubject: Boolean get() = subject != null && subjectKind != SubjectKind.NONE

    /** Fattore di zoom equivalente al riquadro suggerito (es. crop 0.4 → 2.5×). */
    val suggestedZoom: Float
        get() = suggestedCrop?.let { 1f / max(0.05f, min(it.w, it.h)) } ?: 1f
}

enum class GuidancePhase { OFF, SEARCHING, SUGGEST, GUIDE, READY }

data class GuidanceState(
    val phase: GuidancePhase = GuidancePhase.SEARCHING,
    val score: Int = 0,
    val hint: GuidanceHint = GuidanceHint.SEARCHING,
    val message: String = GuidanceHint.SEARCHING.label,
    val suggestedCrop: NormRect? = null,
    /** Zoom suggerito dall'analisi corrente (1× se nessuno): evidenzia la pill corretta. */
    val suggestedZoom: Float = 1f,
    val ready: Boolean = false,
    val haptic: Boolean = false,
    val note: String? = null,
    val subject: NormRect? = null,
    val horizonTiltDeg: Float = 0f,
    val horizonConfidence: Float = 0f
)

/** Metadati persistenti di uno scatto, salvati come meta.json nella cartella della foto. */
data class PhotoMeta(
    val id: String,
    val createdAtMs: Long,
    val presetId: String,
    val score: Int,
    val hint: String,
    val lens: String,
    val zoom: Float,
    val analyzerVersion: String
)
