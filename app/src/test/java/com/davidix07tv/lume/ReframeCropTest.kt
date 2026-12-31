package com.davidix07tv.lume

import com.davidix07tv.lume.camera.ReframeCrop
import com.davidix07tv.lume.core.IntRect
import com.davidix07tv.lume.core.NormRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class ReframeCropTest {
    private val active = IntRect(0, 0, 4000, 3000)
    private val analysisCrop = IntRect(500, 0, 3500, 3000) // 4:3 nel buffer di analisi

    @Test
    fun desiredRectExpandsToBufferAspect() {
        val d = ReframeCrop.desiredRect(NormRect(0.3f, 0.3f, 0.4f, 0.4f))
        val pixelAspect = (d.w * 4000f) / (d.h * 3000f)
        assertTrue(" aspect atteso 4:3, ottenuto $pixelAspect", abs(pixelAspect - 4f / 3f) < 0.02f)
    }

    @Test
    fun desiredRectKeepsCenter() {
        val view = NormRect(0.2409f, 0.4177f, 0.4f, 0.4f)
        val d = ReframeCrop.desiredRect(view)
        // Centro del viewport 4:5 nel buffer 4:3: 0.2 + 0.8 * cx
        val expectedCx = 0.2f + 0.6f * view.cx
        assertTrue(abs(d.cx - expectedCx) < 0.02f)
        assertTrue(abs(d.cy - view.cy) < 0.02f)
    }

    @Test
    fun desiredRectClampsInsideUnitSquare() {
        val d = ReframeCrop.desiredRect(NormRect(0.75f, 0.75f, 0.4f, 0.4f))
        assertTrue(d.x >= 0f && d.y >= 0f && d.right <= 1f && d.bottom <= 1f)
    }

    @Test
    fun cropRegionStaysInsideActiveArrayForAllRotations() {
        val desired = ReframeCrop.desiredRect(NormRect(0.2409f, 0.4177f, 0.4f, 0.4f))
        for (rot in listOf(0, 90, 180, 270)) {
            val r = ReframeCrop.cropRegion(desired, 640, 480, analysisCrop, rot, active)
            assertTrue("rot $rot", r.left >= active.left && r.top >= active.top)
            assertTrue("rot $rot", r.right <= active.right && r.bottom <= active.bottom)
            assertTrue("rot $rot", r.width > 0 && r.height > 0)
        }
    }

    @Test
    fun cropRegionMatchesBufferAspect() {
        val desired = ReframeCrop.desiredRect(NormRect(0.3f, 0.3f, 0.4f, 0.4f))
        val r = ReframeCrop.cropRegion(desired, 480, 640, analysisCrop, 90, active)
        val aspect = r.width.toFloat() / r.height
        assertTrue("aspect $aspect", abs(aspect - 4f / 3f) < 0.04f)
    }

    @Test
    fun interpolateStartsAtFullViewAndEndsAtTarget() {
        val target = NormRect(0.3f, 0.3f, 0.4f, 0.4f)
        val start = ReframeCrop.interpolate(null, target, 0f)
        assertEquals(0f, start.x, 0.001f)
        assertEquals(1f, start.w, 0.001f)
        val end = ReframeCrop.interpolate(null, target, 1f)
        assertEquals(target, end)
        val mid = ReframeCrop.interpolate(null, target, 0.5f)
        // smoothstep(0.5) = 0.5: metà animazione = metà strada in tutti i campi.
        assertEquals(0.15f, mid.x, 0.001f)
        assertEquals(0.7f, mid.w, 0.001f)
        assertTrue(mid.x >= 0f && mid.right <= 1f && mid.bottom <= 1f)
    }

    @Test
    fun interpolateClampsOutsideRange() {
        val target = NormRect(0.3f, 0.3f, 0.4f, 0.4f)
        assertEquals(target, ReframeCrop.interpolate(null, target, 2f))
        assertEquals(1f, ReframeCrop.interpolate(null, target, -1f).w, 0.001f)
    }

    @Test
    fun zoomForCropIsInverseOfFraction() {
        assertEquals(2.5f, ReframeCrop.zoomFor(NormRect(0.3f, 0.3f, 0.4f, 0.4f)), 0.001f)
        assertEquals(4f, ReframeCrop.zoomFor(NormRect(0.4f, 0.4f, 0.15f, 0.15f)), 0.001f)
    }
}
