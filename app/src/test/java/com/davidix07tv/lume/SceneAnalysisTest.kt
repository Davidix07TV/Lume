package com.davidix07tv.lume

import com.davidix07tv.lume.ai.heuristic.SceneAnalysisCore
import com.davidix07tv.lume.core.FrameSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class SceneAnalysisTest {
    private val w = FrameSpec.ANALYSIS_WIDTH
    private val h = FrameSpec.ANALYSIS_HEIGHT

    private fun rgb(r: Int, g: Int, b: Int): Int =
        0xFF000000.toInt() or (r shl 16) or (g shl 8) or b

    private fun frame(paint: (Int, Int) -> Int): IntArray =
        IntArray(w * h) { i -> paint(i % w, i / w) }

    private fun analyze(pixels: IntArray, previous: com.davidix07tv.lume.core.SceneAnalysis? = null) =
        SceneAnalysisCore.analyze(pixels, w, h, previous)

    /** Soggetto caldo e strutturato su sfondo neutro. */
    private fun subjectFrame(
        left: Int, top: Int, right: Int, bottom: Int, shift: Int = 0
    ): IntArray = frame { x, y ->
        val inside = x + shift in left until right && y in top until bottom
        if (inside) {
            val stripe = if (((x + y) / 6) % 2 == 0) 18 else -18
            rgb(
                (205 + stripe).coerceIn(0, 255),
                (150 + stripe).coerceIn(0, 255),
                (108 + stripe).coerceIn(0, 255)
            )
        } else {
            rgb(88, 96, 104)
        }
    }

    @Test
    fun overexposedFrameGetsBrightNoteAndNoCrop() {
        val a = analyze(frame { _, _ -> rgb(252, 252, 250) })
        assertTrue("meanLuma ${a.meanLuma}", a.meanLuma > 0.62f)
        assertEquals("Alte luci", a.note)
        assertNull(a.suggestedCrop)
    }

    @Test
    fun darkFrameGetsLowLightNoteAndCap66() {
        val a = analyze(frame { x, y -> val v = 18 + ((x + y) % 5); rgb(v, v, v + 2) })
        assertTrue("meanLuma ${a.meanLuma}", a.meanLuma < 0.24f)
        assertEquals("Luce scarsa", a.note)
        assertTrue("score ${a.spotScore}", a.spotScore <= 66)
        assertNull(a.suggestedCrop)
    }

    @Test
    fun structuredSubjectIsDetectedAndScoresWell() {
        val a = analyze(subjectFrame(42, 44, 102, 132))
        assertNotNull(a.subject)
        assertTrue("coverage ${a.subjectCoverage}", a.subjectCoverage > 0.05f)
        assertTrue("score ${a.spotScore}", a.spotScore >= 70)
    }

    @Test
    fun motionBetweenFramesLowersStabilityAndCapsScore() {
        val first = analyze(subjectFrame(42, 44, 102, 132))
        val second = analyze(subjectFrame(42, 44, 102, 132, shift = 28), first)
        assertTrue("motion ${second.motion}", second.motion > 0.042f)
        assertTrue("stability ${second.stability}", second.stability < 0.4f)
        assertTrue("score ${second.spotScore}", second.spotScore <= 78)
    }

    @Test
    fun tiltedHorizonProducesTiltAndCap84() {
        val slope = kotlin.math.tan(Math.toRadians(-6.0)).toFloat()
        val tilted = frame { x, y ->
            val boundary = h * 0.55f + slope * (x - w / 2f)
            if (y < boundary) rgb(190, 210, 232) else rgb(48, 78, 96)
        }
        val a = analyze(tilted)
        assertTrue("tilt ${a.horizonTiltDeg}", abs(a.horizonTiltDeg) > 3.2f)
        assertTrue("confidence ${a.horizonConfidence}", a.horizonConfidence > 0.45f)
        assertTrue("score ${a.spotScore}", a.spotScore <= 84)
    }

    @Test
    fun smallSubjectSuggestsCropWithZoomAbout25x() {
        val a = analyze(subjectFrame(56, 72, 80, 108))
        assertNotNull("crop atteso", a.suggestedCrop)
        val zoom = a.suggestedZoom
        assertTrue("zoom $zoom", zoom in 1.5f..4.0f)
        assertTrue("score ${a.spotScore}", a.spotScore <= 82)
    }
}
