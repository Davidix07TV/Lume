package com.davidix07tv.lume

import com.davidix07tv.lume.ai.heuristic.EnhanceCore
import com.davidix07tv.lume.core.CapturePreset
import com.davidix07tv.lume.core.MathUtil
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EnhanceCoreTest {
    private fun gray(value: Int, w: Int, h: Int): IntArray =
        IntArray(w * h) { 0xFF000000.toInt() or (value shl 16) or (value shl 8) or value }

    @Test
    fun uniformGrayStaysNeutralAndOpaque() {
        val src = gray(120, 16, 20)
        val out = EnhanceCore.enhance(src, 16, 20, CapturePreset.AUTO)
        assertEquals(src.size, out.size)
        val first = out[0]
        assertEquals(0xFF, (first ushr 24) and 0xFF)
        val r = (first ushr 16) and 0xFF
        val g = (first ushr 8) and 0xFF
        val b = first and 0xFF
        assertEquals(r, g)
        assertEquals(g, b)
    }

    @Test
    fun monoProducesEqualChannels() {
        val src = IntArray(64) { i ->
            0xFF000000.toInt() or ((i * 3 and 0xFF) shl 16) or ((i * 5 and 0xFF) shl 8) or (i * 2 and 0xFF)
        }
        val out = EnhanceCore.enhance(src, 8, 8, CapturePreset.MONO)
        for (p in out) {
            val r = (p ushr 16) and 0xFF
            val g = (p ushr 8) and 0xFF
            val b = p and 0xFF
            assertEquals(r, g)
            assertEquals(g, b)
        }
    }

    @Test
    fun vividoIncreasesSaturationOverNaturale() {
        val src = IntArray(64) { i ->
            val r = if (i % 2 == 0) 220 else 40
            val g = 70
            val b = 50
            0xFF000000.toInt() or (r shl 16) or (g shl 8) or b
        }
        val naturale = EnhanceCore.enhance(src, 8, 8, CapturePreset.NATURALE)
        val vivido = EnhanceCore.enhance(src, 8, 8, CapturePreset.VIVIDO)
        val satN = naturale.sumOf { MathUtil.saturation(it).toDouble() }
        val satV = vivido.sumOf { MathUtil.saturation(it).toDouble() }
        assertTrue("Vivido deve aumentare la saturazione: $satV <= $satN", satV > satN)
    }

    @Test
    fun doesNotMutateInputAndPreservesDimensions() {
        val src = gray(90, 12, 15)
        val copy = src.copyOf()
        val out = EnhanceCore.enhance(src, 12, 15, CapturePreset.AUTO)
        assertEquals(copy.asList(), src.asList())
        assertEquals(12 * 15, out.size)
    }
}
