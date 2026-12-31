package com.davidix07tv.lume.ai.heuristic

import com.davidix07tv.lume.core.SceneAnalysis
import com.davidix07tv.lume.core.SceneAnalyzerProvider

class HeuristicSceneAnalyzer : SceneAnalyzerProvider {
    override val id: String = "heuristic"
    override val version: String = SceneAnalysisCore.VERSION

    override fun analyze(
        argb: IntArray,
        width: Int,
        height: Int,
        previous: SceneAnalysis?
    ): SceneAnalysis = SceneAnalysisCore.analyze(argb, width, height, previous)
}
