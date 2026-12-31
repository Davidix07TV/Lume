package com.davidix07tv.lume.ai.heuristic

import com.davidix07tv.lume.core.CapturePreset
import com.davidix07tv.lume.core.ImageEnhancerProvider

class HeuristicImageEnhancer : ImageEnhancerProvider {
    override val id: String = "heuristic"
    override val version: String = EnhanceCore.VERSION

    override fun enhance(
        argb: IntArray,
        width: Int,
        height: Int,
        preset: CapturePreset
    ): IntArray = EnhanceCore.enhance(argb, width, height, preset)
}
