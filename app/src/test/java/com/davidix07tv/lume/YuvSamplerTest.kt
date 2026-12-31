package com.davidix07tv.lume

import com.davidix07tv.lume.camera.YuvSampler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer

class YuvSamplerTest {
    private data class Planes(
        val y: ByteBuffer, val u: ByteBuffer, val v: ByteBuffer,
        val yStride: Int, val uvStride: Int, val uvPixelStride: Int
    )

    /** Costruisce un frame YUV con report opzionale per testare gli stride. */
    private fun makePlanes(
        width: Int, height: Int,
        yValue: (Int, Int) -> Int, uValue: Int = 128, vValue: Int = 128,
        semiPlanar: Boolean = false, rowPad: Int = 0
    ): Planes {
        val yStride = width + rowPad
        val uvStride = (width + rowPad + 1) / 2
        val y = ByteBuffer.allocate(yStride * height)
        for (row in 0 until height)
            for (col in 0 until width)
                y.put(row * yStride + col, yValue(col, row).toByte())

        val uvSize = uvStride * (height / 2) * (if (semiPlanar) 2 else 1)
        val uv = ByteBuffer.allocate(uvSize)
        val pixelStride = if (semiPlanar) 2 else 1
        for (row in 0 until height / 2) {
            for (col in 0 until width / 2) {
                val idx = row * uvStride + col * pixelStride
                uv.put(idx, uValue.toByte())
                if (semiPlanar) uv.put(idx + 1, vValue.toByte())
            }
        }
        return if (semiPlanar) {
            val uView = uv.duplicate().apply { position(0) }
            val vView = uv.duplicate().apply { position(1) }
            Planes(y, uView, vView, yStride, uvStride, pixelStride)
        } else {
            val u = ByteBuffer.allocate(uvSize).also {
                for (i in 0 until it.capacity()) it.put(i, uValue.toByte())
            }
            val v = ByteBuffer.allocate(uvSize).also {
                for (i in 0 until it.capacity()) it.put(i, vValue.toByte())
            }
            Planes(y, u, v, yStride, uvStride, 1)
        }
    }

    @Test
    fun neutralYuvBecomesNeutralArgb() {
        val p = makePlanes(640, 480, { _, _ -> 126 }, 128, 128)
        val out = YuvSampler.sample(p.y, p.u, p.v, p.yStride, p.uvStride, p.uvPixelStride, 640, 480, 90)
        assertEquals(144 * 180, out.size)
        val px = out[90 * 144 + 72]
        assertEquals(0xFF, (px ushr 24) and 0xFF)
        val r = (px ushr 16) and 0xFF
        val g = (px ushr 8) and 0xFF
        val b = px and 0xFF
        assertEquals(r, g)
        assertEquals(g, b)
    }

    @Test
    fun planarAndSemiPlanarGiveSameResultWithStride() {
        val a = makePlanes(640, 480, { x, y -> (40 + x / 8 + y / 8) % 220 }, 110, 150, false, 32)
        val b = makePlanes(640, 480, { x, y -> (40 + x / 8 + y / 8) % 220 }, 110, 150, true, 32)
        val outA = YuvSampler.sample(a.y, a.u, a.v, a.yStride, a.uvStride, a.uvPixelStride, 640, 480, 90)
        val outB = YuvSampler.sample(b.y, b.u, b.v, b.yStride, b.uvStride, b.uvPixelStride, 640, 480, 90)
        assertEquals(outA.asList(), outB.asList())
    }

    @Test
    fun rotationChangesSamplePosition() {
        val p = makePlanes(100, 100, { x, _ -> if (x < 50) 40 else 220 })
        val r0 = YuvSampler.sample(p.y, p.u, p.v, p.yStride, p.uvStride, p.uvPixelStride, 100, 100, 0)
        val r180 = YuvSampler.sample(p.y, p.u, p.v, p.yStride, p.uvStride, p.uvPixelStride, 100, 100, 180)
        val left0 = (r0[90 * 144 + 20] ushr 16) and 0xFF
        val left180 = (r180[90 * 144 + 20] ushr 16) and 0xFF
        assertTrue("Rotazione 180 deve invertire i lati: $left0 vs $left180", left0 < left180)
    }

    @Test
    fun mirrorFlipsLeftAndRight() {
        val p = makePlanes(100, 100, { x, _ -> if (x < 50) 40 else 220 })
        val normal = YuvSampler.sample(p.y, p.u, p.v, p.yStride, p.uvStride, p.uvPixelStride, 100, 100, 0, false)
        val mirrored = YuvSampler.sample(p.y, p.u, p.v, p.yStride, p.uvStride, p.uvPixelStride, 100, 100, 0, true)
        val left = (normal[90 * 144 + 20] ushr 16) and 0xFF
        val leftMirrored = (mirrored[90 * 144 + 20] ushr 16) and 0xFF
        assertTrue("Mirror deve invertire: $left vs $leftMirrored", left < leftMirrored)
    }

    @Test
    fun central45CropIsApplied() {
        // Colonna super luminosa solo ai bordi orizzontali: il crop 4:5 deve tagliarla via.
        val p = makePlanes(400, 300, { x, _ -> if (x < 30 || x > 369) 235 else 120 })
        val out90 = YuvSampler.sample(p.y, p.u, p.v, p.yStride, p.uvStride, p.uvPixelStride, 400, 300, 90)
        var bright = 0
        for (px in out90) if (((px ushr 16) and 0xFF) > 200) bright++
        assertTrue("Bordi esclusi dal crop 4:5, ma trovati $bright pixel chiari", bright < out90.size / 10)
    }
}
