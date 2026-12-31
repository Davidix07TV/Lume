package com.davidix07tv.lume.guidance

import com.davidix07tv.lume.core.FrameSpec
import com.davidix07tv.lume.core.GuidanceHint
import com.davidix07tv.lume.core.GuidancePhase
import com.davidix07tv.lume.core.GuidanceState
import com.davidix07tv.lume.core.MathUtil
import com.davidix07tv.lume.core.NormRect
import com.davidix07tv.lume.core.SceneAnalysis
import com.davidix07tv.lume.core.SubjectKind
import kotlin.math.abs

/**
 * Trasforma SceneAnalysis in guida stabile per il mirino:
 * - EMA sul punteggio;
 * - isteresi di 2 frame sugli hint;
 * - isteresi READY (entra >= 86, esce < 82) + vibrazione soft all'ingresso;
 * - zoom automatico: dopo [AUTO_ZOOM_FRAMES] frame consecutivi con lo stesso
 *   soggetto (centro e dimensione stabili), a zoom < 1.02 e fuori cooldown,
 *   lo stato espone `suggestedCrop` in fase SUGGEST. Il ViewModel applica
 *   subito lo zoom reale sul soggetto: nessuna azione manuale dell'utente.
 */
class GuidanceEngine {
    private var emaScore: Float = -1f
    private var ready: Boolean = false
    private var hintCandidate: GuidanceHint = GuidanceHint.NONE
    private var hintStreak: Int = 0
    private var stableHint: GuidanceHint = GuidanceHint.NONE
    private var cropStreak: Int = 0
    private var lastCropCx: Float = -1f
    private var lastCropCy: Float = -1f
    private var lastCropSize: Float = -1f
    private var lastAutoZoomAtMs: Long = Long.MIN_VALUE
    private var phase: GuidancePhase = GuidancePhase.SEARCHING

    fun update(
        analysis: SceneAnalysis,
        zoomFactor: Float = 1f,
        nowMs: Long = System.currentTimeMillis(),
        autoZoomEnabled: Boolean = true
    ): GuidanceState {
        if (phase == GuidancePhase.OFF) {
            return GuidanceState(
                phase = GuidancePhase.OFF,
                score = analysis.spotScore,
                hint = GuidanceHint.NONE,
                message = "",
                suggestedZoom = suggestedZoomOf(analysis)
            )
        }
        emaScore = if (emaScore < 0f) {
            analysis.spotScore.toFloat()
        } else {
            MathUtil.ema(emaScore, analysis.spotScore.toFloat(), SCORE_ALPHA)
        }
        val score = MathUtil.clamp((emaScore + 0.5f).toInt(), 0, 100)

        val candidate = resolveHint(analysis)
        if (candidate == hintCandidate) hintStreak++
        else {
            hintCandidate = candidate
            hintStreak = 1
        }
        if (hintStreak >= HINT_FRAMES) stableHint = candidate

        // Attenzione: con lastAutoZoomAtMs = Long.MIN_VALUE la sottrazione va in
        // overflow e il cooldown risulterebbe sempre attivo. Sentinella esplicita.
        val inCooldown = lastAutoZoomAtMs != Long.MIN_VALUE && nowMs - lastAutoZoomAtMs < COOLDOWN_MS
        val crop = analysis.suggestedCrop
        val canAutoZoom = autoZoomEnabled &&
            !inCooldown &&
            zoomFactor < 1.02f &&
            crop != null &&
            analysis.subject != null &&
            analysis.subjectKind != SubjectKind.NONE &&
            analysis.motion < MOTION_MAX &&
            analysis.backlight <= BACKLIGHT_MAX
        cropStreak = if (canAutoZoom && crop != null) {
            val size = minOf(crop.w, crop.h)
            val centerMoved = lastCropCx < 0f ||
                MathUtil.dist(crop.cx, crop.cy, lastCropCx, lastCropCy) > CENTER_TOLERANCE
            val sizeChanged = lastCropSize <= 0f ||
                size / lastCropSize < SIZE_RATIO_MIN || size / lastCropSize > SIZE_RATIO_MAX
            lastCropCx = crop.cx
            lastCropCy = crop.cy
            lastCropSize = size
            if (centerMoved || sizeChanged) 1 else cropStreak + 1
        } else {
            lastCropCx = -1f
            lastCropCy = -1f
            lastCropSize = -1f
            0
        }

        val wasReady = ready
        if (!ready && score >= READY_ENTER) ready = true
        else if (ready && score < READY_EXIT) ready = false
        val justBecameReady = ready && !wasReady

        val nextPhase: GuidancePhase
        val hint: GuidanceHint
        val message: String
        val suggested: NormRect?

        when {
            ready -> {
                nextPhase = GuidancePhase.READY
                hint = GuidanceHint.READY
                message = GuidanceHint.READY.label
                suggested = null
            }
            cropStreak >= AUTO_ZOOM_FRAMES && crop != null -> {
                nextPhase = GuidancePhase.SUGGEST
                hint = GuidanceHint.REFINE
                message = "${GuidanceHint.REFINE.label} · ${formatZoom(analysis.suggestedZoom)}"
                // suggestedCrop è il comando per il ViewModel: zoom automatico reale.
                suggested = crop
            }
            stableHint != GuidanceHint.NONE -> {
                nextPhase = GuidancePhase.GUIDE
                hint = stableHint
                message = stableHint.label
                suggested = null
            }
            else -> {
                nextPhase = GuidancePhase.SEARCHING
                hint = GuidanceHint.SEARCHING
                message = GuidanceHint.SEARCHING.label
                suggested = null
            }
        }
        phase = nextPhase
        return GuidanceState(
            phase = phase,
            score = score,
            hint = hint,
            message = message,
            suggestedCrop = suggested,
            suggestedZoom = suggestedZoomOf(analysis),
            ready = ready,
            haptic = justBecameReady,
            note = analysis.note,
            subject = analysis.subject,
            horizonTiltDeg = analysis.horizonTiltDeg,
            horizonConfidence = analysis.horizonConfidence
        )
    }

    /**
     * Chiamata dal ViewModel quando lo zoom automatico è stato applicato:
     * azzera EMA/READY/streak e avvia il cooldown, così l'app non continua
     * a zoomare sullo stesso soggetto appena inquadrato.
     */
    fun onAutoZoomApplied(nowMs: Long = System.currentTimeMillis()) {
        lastAutoZoomAtMs = nowMs
        cropStreak = 0
        lastCropCx = -1f
        lastCropCy = -1f
        lastCropSize = -1f
        emaScore = -1f
        ready = false
    }

    /** Compat: nome storico dell'hook di inizio cooldown. */
    fun onRefineAccepted(nowMs: Long = System.currentTimeMillis()) = onAutoZoomApplied(nowMs)

    /** Zoom manuale dell'utente (pinch/pulsanti): niente zoom automatico per il cooldown. */
    fun onManualZoom(nowMs: Long = System.currentTimeMillis()) {
        lastAutoZoomAtMs = nowMs
        cropStreak = 0
        lastCropCx = -1f
        lastCropCy = -1f
        lastCropSize = -1f
    }

    fun setEnabled(enabled: Boolean) {
        reset()
        phase = if (enabled) GuidancePhase.SEARCHING else GuidancePhase.OFF
    }

    fun reset() {
        emaScore = -1f
        ready = false
        hintCandidate = GuidanceHint.NONE
        hintStreak = 0
        stableHint = GuidanceHint.NONE
        cropStreak = 0
        lastCropCx = -1f
        lastCropCy = -1f
        lastCropSize = -1f
        phase = GuidancePhase.SEARCHING
    }

    private fun resolveHint(a: SceneAnalysis): GuidanceHint {
        when (a.note) {
            "Alte luci" -> return GuidanceHint.LESS_LIGHT
            "Luce scarsa" -> return GuidanceHint.MORE_LIGHT
            "Controluce" -> return GuidanceHint.AVOID_BACKLIGHT
        }
        if (a.backlight > 0.55f) return GuidanceHint.AVOID_BACKLIGHT
        if (a.motion >= 0.042f) return GuidanceHint.HOLD_STILL
        if (abs(a.horizonTiltDeg) > 3.2f && a.horizonConfidence > 0.45f) {
            return if (a.horizonTiltDeg < 0f) GuidanceHint.ROTATE_LEFT else GuidanceHint.ROTATE_RIGHT
        }
        val subject = a.subject
        if (subject == null || a.subjectKind == SubjectKind.NONE || a.subjectCoverage < 0.025f) {
            return if (a.composition < 0.62f) GuidanceHint.FIND_SUBJECT else GuidanceHint.NONE
        }
        return when {
            subject.cx < 0.30f -> GuidanceHint.LEFT
            subject.cx > 0.70f -> GuidanceHint.RIGHT
            a.subjectCoverage > 0.50f -> GuidanceHint.BACKWARD
            a.subjectCoverage < 0.07f -> GuidanceHint.FORWARD
            subject.cy < 0.24f -> GuidanceHint.TILT_UP
            else -> GuidanceHint.NONE
        }
    }

    private fun suggestedZoomOf(a: SceneAnalysis): Float =
        MathUtil.clamp(a.suggestedZoom, 1f, FrameSpec.ZOOM_MAX)

    private fun formatZoom(zoom: Float): String {
        val z = MathUtil.clamp(zoom, 1f, 10f)
        return if (abs(z - z.toInt()) < 0.05f) "${z.toInt()}×" else "%.1f×".format(z)
    }

    companion object {
        const val SCORE_ALPHA = 0.35f
        const val HINT_FRAMES = 2
        const val AUTO_ZOOM_FRAMES = 5
        /** Vecchio nome: ora è il numero di frame stabili prima dello zoom automatico. */
        const val CROP_FRAMES = AUTO_ZOOM_FRAMES
        const val READY_ENTER = 86
        const val READY_EXIT = 82
        const val COOLDOWN_MS = 12_000L
        private const val CENTER_TOLERANCE = 0.12f
        private const val SIZE_RATIO_MIN = 0.65f
        private const val SIZE_RATIO_MAX = 1.55f
        private const val MOTION_MAX = 0.042f
        private const val BACKLIGHT_MAX = 0.55f

        /**
         * Cornice proposta dalla scansione ✦: il crop suggerito dall'analisi se c'è,
         * altrimenti un riquadro attorno al soggetto con margine. Null senza soggetto.
         */
        fun scanFrame(a: SceneAnalysis): NormRect? {
            if (!a.hasSubject) return null
            a.suggestedCrop?.let { return it }
            val subject = a.subject ?: return null
            val size = MathUtil.clamp(maxOf(subject.w, subject.h) * 1.45f, 0.34f, 0.92f)
            val x = MathUtil.clamp(subject.cx - size / 2f, 0f, 1f - size)
            val y = MathUtil.clamp(subject.cy - size / 2f, 0f, 1f - size)
            return NormRect(x, y, size, size)
        }

        /**
         * Una istruzione alla volta per allineare [subject] dentro la cornice [frame]
         * disegnata dall'utente: prima il centro, poi la dimensione. NONE = allineato.
         */
        fun frameInstruction(subject: NormRect?, frame: NormRect, coverage: Float): GuidanceHint {
            if (subject == null || coverage < 0.025f) return GuidanceHint.FIND_SUBJECT
            val dx = subject.cx - frame.cx
            val dy = subject.cy - frame.cy
            if (dx < -CENTER_OFFSET) return GuidanceHint.LEFT
            if (dx > CENTER_OFFSET) return GuidanceHint.RIGHT
            if (dy < -CENTER_OFFSET) return GuidanceHint.TILT_UP
            if (dy > CENTER_OFFSET) return GuidanceHint.TILT_DOWN
            val ratio = subject.area / maxOf(frame.area, 0.0001f)
            if (ratio < SIZE_TOO_SMALL) return GuidanceHint.FORWARD
            if (ratio > SIZE_TOO_LARGE) return GuidanceHint.BACKWARD
            return GuidanceHint.NONE
        }

        fun frameAligned(subject: NormRect?, frame: NormRect, coverage: Float): Boolean =
            frameInstruction(subject, frame, coverage) == GuidanceHint.NONE

        private const val CENTER_OFFSET = 0.10f
        private const val SIZE_TOO_SMALL = 0.40f
        private const val SIZE_TOO_LARGE = 1.70f
    }
}
