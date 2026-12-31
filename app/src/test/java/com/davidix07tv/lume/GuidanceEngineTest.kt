package com.davidix07tv.lume

import com.davidix07tv.lume.core.GuidanceHint
import com.davidix07tv.lume.core.GuidanceState
import com.davidix07tv.lume.core.GuidancePhase
import com.davidix07tv.lume.core.NormRect
import com.davidix07tv.lume.core.SceneAnalysis
import com.davidix07tv.lume.core.SubjectKind
import com.davidix07tv.lume.guidance.GuidanceEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

internal fun testAnalysis(
    score: Int = 80,
    hint: GuidanceHint = GuidanceHint.NONE,
    crop: NormRect? = null,
    note: String? = null,
    subject: NormRect? = NormRect(0.32f, 0.28f, 0.36f, 0.40f),
    coverage: Float = 0.144f,
    stability: Float = 1f,
    motion: Float = 0f,
    backlight: Float = 0f,
    tiltDeg: Float = 0f,
    tiltConfidence: Float = 0f,
    composition: Float = 0.85f
): SceneAnalysis = SceneAnalysis(
    version = "test",
    meanLuma = 0.5f,
    clippedHighlights = 0.01f,
    clippedShadows = 0.01f,
    contrast = 0.45f,
    colorfulness = 0.25f,
    lightQuality = 0.9f,
    backlight = backlight,
    lightDirection = 0f,
    horizonTiltDeg = tiltDeg,
    horizonConfidence = tiltConfidence,
    subject = subject,
    subjectKind = SubjectKind.PERSON,
    subjectCoverage = coverage,
    subjectClipped = 0f,
    edgeClutter = 0.1f,
    headroom = 0.28f,
    composition = composition,
    lighting = 0.9f,
    stability = stability,
    motion = motion,
    spotScore = score,
    suggestedCrop = crop,
    note = note
)

class GuidanceEngineTest {
    private fun feed(engine: GuidanceEngine, a: SceneAnalysis, times: Int, zoom: Float = 1f) {
        repeat(times) { engine.update(a, zoom, 1_000L + it * 100L) }
    }

    private fun feedAt(engine: GuidanceEngine, a: SceneAnalysis, startMs: Long, times: Int): GuidanceState {
        var state = engine.update(a, 1f, startMs)
        repeat(times - 1) { i -> state = engine.update(a, 1f, startMs + (i + 1) * 100L) }
        return state
    }

    @Test
    fun emaSmoothsScore() {
        val engine = GuidanceEngine()
        feed(engine, testAnalysis(score = 60), 1)
        val second = engine.update(testAnalysis(score = 100), zoomFactor = 1f, nowMs = 2_000L)
        assertEquals(74, second.score) // 60 + 0.35*(100-60)
    }

    @Test
    fun hintRequiresTwoConsecutiveFrames() {
        val engine = GuidanceEngine()
        engine.update(testAnalysis(score = 70, backlight = 0.7f), 1f, 1_000L)
        val first = engine.update(testAnalysis(score = 70, backlight = 0.7f), 1f, 1_100L)
        assertEquals(GuidancePhase.GUIDE, first.phase)
        assertEquals(GuidanceHint.AVOID_BACKLIGHT, first.hint)
    }

    @Test
    fun hintDoesNotLockOnSingleFrame() {
        val engine = GuidanceEngine()
        feed(engine, testAnalysis(score = 70), 1)
        val s = engine.update(testAnalysis(score = 70, backlight = 0.7f), 1f, 1_100L)
        assertNotEquals(GuidanceHint.AVOID_BACKLIGHT, s.hint)
    }

    @Test
    fun readyEntersAt86() {
        val engine = GuidanceEngine()
        feed(engine, testAnalysis(score = 86), 3)
        val s = engine.update(testAnalysis(score = 86), 1f, 2_000L)
        assertEquals(GuidancePhase.READY, s.phase)
        assertTrue(s.ready)
        assertEquals(GuidanceHint.READY.label, s.message)
    }

    @Test
    fun readyExitsBelow82WithHysteresis() {
        val engine = GuidanceEngine()
        feed(engine, testAnalysis(score = 90), 3)
        val mid = engine.update(testAnalysis(score = 85), 1f, 2_000L)
        assertEquals(GuidancePhase.READY, mid.phase)
        feed(engine, testAnalysis(score = 70), 3)
        val out = engine.update(testAnalysis(score = 70), 1f, 5_000L)
        assertFalse(out.ready)
    }

    @Test
    fun hapticOnlyOnReadyEntry() {
        val engine = GuidanceEngine()
        // Il primo frame a 90 entra subito in READY: vibrazione solo lì.
        val first = engine.update(testAnalysis(score = 90), 1f, 1_000L)
        assertTrue(first.haptic)
        val second = engine.update(testAnalysis(score = 90), 1f, 1_100L)
        assertFalse(second.haptic)
    }

    @Test
    fun autoZoomRequiresStableSubjectForFiveFrames() {
        val engine = GuidanceEngine()
        val crop = NormRect(0.3f, 0.3f, 0.4f, 0.4f)
        val a = testAnalysis(score = 68, crop = crop)
        val fourth = feedAt(engine, a, 1_000L, 4)
        assertEquals(GuidancePhase.SEARCHING, fourth.phase)
        assertNull(fourth.suggestedCrop)
        val fifth = engine.update(a, 1f, 1_400L)
        assertEquals(GuidancePhase.SUGGEST, fifth.phase)
        assertEquals(crop, fifth.suggestedCrop)
        assertEquals(GuidanceHint.REFINE, fifth.hint)
    }

    @Test
    fun autoZoomStreakResetsWhenSubjectMoves() {
        val engine = GuidanceEngine()
        val cropA = NormRect(0.10f, 0.30f, 0.4f, 0.4f)
        val cropB = NormRect(0.55f, 0.30f, 0.4f, 0.4f)
        feedAt(engine, testAnalysis(score = 68, crop = cropA), 1_000L, 4)
        val moved = engine.update(testAnalysis(score = 68, crop = cropB), 1f, 1_400L)
        assertNotEquals(GuidancePhase.SUGGEST, moved.phase)
        val fifthB = feedAt(engine, testAnalysis(score = 68, crop = cropB), 1_500L, 4)
        assertEquals(GuidancePhase.SUGGEST, fifthB.phase)
    }

    @Test
    fun autoZoomDisabledWhenZoomedOffOrMoving() {
        val crop = NormRect(0.3f, 0.3f, 0.4f, 0.4f)
        val zoomed = GuidanceEngine()
        val a = testAnalysis(score = 68, crop = crop)
        repeat(6) { i -> zoomed.update(a, 1.2f, 1_000L + i * 100L) }
        assertNotEquals(GuidancePhase.SUGGEST, zoomed.update(a, 1.2f, 1_600L).phase)

        val disabled = GuidanceEngine()
        var last = disabled.update(a, 1f, 3_000L, autoZoomEnabled = false)
        repeat(5) { i -> last = disabled.update(a, 1f, 3_100L + i * 100L, autoZoomEnabled = false) }
        assertNotEquals(GuidancePhase.SUGGEST, last.phase)

        val moving = GuidanceEngine()
        val m = testAnalysis(score = 68, crop = crop, motion = 0.05f)
        var mLast = moving.update(m, 1f, 4_000L)
        repeat(5) { i -> mLast = moving.update(m, 1f, 4_100L + i * 100L) }
        assertNotEquals(GuidancePhase.SUGGEST, mLast.phase)
    }

    @Test
    fun autoZoomCooldownAfterAppliedAndManualZoom() {
        val engine = GuidanceEngine()
        val a = testAnalysis(score = 68, crop = NormRect(0.3f, 0.3f, 0.4f, 0.4f))
        engine.onAutoZoomApplied(nowMs = 10_000L)
        val during = feedAt(engine, a, 10_100L, 5)
        assertNotEquals(GuidancePhase.SUGGEST, during.phase)
        val after = feedAt(engine, a, 22_100L, 5)
        assertEquals(GuidancePhase.SUGGEST, after.phase)

        engine.onManualZoom(nowMs = 30_000L)
        val manual = feedAt(engine, a, 30_100L, 5)
        assertNotEquals(GuidancePhase.SUGGEST, manual.phase)
    }

    @Test
    fun notePrioritiesMapToItalianHints() {
        assertEquals(GuidanceHint.LESS_LIGHT, guidanceFor(testAnalysis(note = "Alte luci")))
        assertEquals(GuidanceHint.MORE_LIGHT, guidanceFor(testAnalysis(note = "Luce scarsa")))
        assertEquals(GuidanceHint.AVOID_BACKLIGHT, guidanceFor(testAnalysis(note = "Controluce")))
    }

    @Test
    fun horizonTiltMapsToRotateDirection() {
        assertEquals(
            GuidanceHint.ROTATE_LEFT,
            guidanceFor(testAnalysis(tiltDeg = -4.85f, tiltConfidence = 0.8f))
        )
        assertEquals(
            GuidanceHint.ROTATE_RIGHT,
            guidanceFor(testAnalysis(tiltDeg = 4.85f, tiltConfidence = 0.8f))
        )
    }

    @Test
    fun offPhaseAndDirectionalHints() {
        val engine = GuidanceEngine()
        engine.setEnabled(false)
        assertEquals(GuidancePhase.OFF, engine.update(testAnalysis(score = 95), 1f, 1_000L).phase)
        assertEquals(
            GuidanceHint.LEFT,
            guidanceFor(testAnalysis(subject = NormRect(0.05f, 0.3f, 0.2f, 0.3f), coverage = 0.06f))
        )
        assertEquals(
            GuidanceHint.FIND_SUBJECT,
            guidanceFor(testAnalysis(subject = null, coverage = 0f, composition = 0.3f))
        )
    }

    @Test
    fun suggestedZoomExposedForPills() {
        val engine = GuidanceEngine()
        val a = testAnalysis(score = 68, crop = NormRect(0.3f, 0.3f, 0.4f, 0.4f))
        val first = engine.update(a, 1f, 1_000L)
        assertEquals(2.5f, first.suggestedZoom, 0.001f)
        val noCrop = GuidanceEngine()
        assertEquals(1f, noCrop.update(testAnalysis(score = 70), 1f, 1_000L).suggestedZoom, 0.001f)
    }

    @Test
    fun scanFramePrefersCropElseSubjectBox() {
        val crop = NormRect(0.25f, 0.25f, 0.4f, 0.4f)
        assertEquals(crop, GuidanceEngine.scanFrame(testAnalysis(crop = crop)))
        val subject = NormRect(0.45f, 0.4f, 0.2f, 0.25f)
        val frame = GuidanceEngine.scanFrame(
            testAnalysis(subject = subject, coverage = 0.05f)
        )
        assertNotNull(frame)
        frame!!
        // Riquadro attorno al soggetto, dentro il viewport.
        assertTrue(frame.x >= subject.x - 0.2f && frame.right <= subject.right + 0.2f)
        assertTrue(frame.x >= 0f && frame.y >= 0f && frame.right <= 1f && frame.bottom <= 1f)
        assertTrue(frame.w > subject.w)
        assertNull(GuidanceEngine.scanFrame(testAnalysis(subject = null, coverage = 0f)))
    }

    @Test
    fun frameInstructionCentersThenSizes() {
        val frame = NormRect(0.3f, 0.3f, 0.4f, 0.4f) // centro (0.5, 0.5), area 0.16
        // Soggetto a sinistra della cornice.
        assertEquals(
            GuidanceHint.LEFT,
            GuidanceEngine.frameInstruction(NormRect(0.05f, 0.4f, 0.2f, 0.25f), frame, 0.05f)
        )
        // Soggetto sopra la cornice.
        assertEquals(
            GuidanceHint.TILT_UP,
            GuidanceEngine.frameInstruction(NormRect(0.4f, 0.05f, 0.2f, 0.25f), frame, 0.05f)
        )
        // Centrato ma troppo piccolo rispetto alla cornice.
        assertEquals(
            GuidanceHint.FORWARD,
            GuidanceEngine.frameInstruction(NormRect(0.45f, 0.45f, 0.1f, 0.1f), frame, 0.05f)
        )
        // Centrato e a misura di cornice: allineato.
        val body = NormRect(0.38f, 0.36f, 0.24f, 0.28f)
        assertEquals(GuidanceHint.NONE, GuidanceEngine.frameInstruction(body, frame, body.area))
        assertTrue(GuidanceEngine.frameAligned(body, frame, body.area))
        // Nessun soggetto.
        assertEquals(
            GuidanceHint.FIND_SUBJECT,
            GuidanceEngine.frameInstruction(null, frame, 0f)
        )
    }

    private fun guidanceFor(a: SceneAnalysis): GuidanceHint {
        val engine = GuidanceEngine()
        feed(engine, a, 3)
        return engine.update(a, 1f, 5_000L).hint
    }

    private fun assertNotEquals(expected: Any?, actual: Any?) {
        org.junit.Assert.assertNotEquals(expected, actual)
    }
}
