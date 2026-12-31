package com.davidix07tv.lume.ai

import com.davidix07tv.lume.BuildConfig
import com.davidix07tv.lume.ai.heuristic.HeuristicImageEnhancer
import com.davidix07tv.lume.ai.heuristic.HeuristicSceneAnalyzer
import com.davidix07tv.lume.core.ImageEnhancerProvider
import com.davidix07tv.lume.core.SceneAnalyzerProvider

/**
 * Registry dei provider reali on-device: analisi e miglioramento girano
 * sempre sul motore euristico locale, direttamente sui frame della fotocamera.
 * Gli id restano configurabili da BuildConfig (-Plume.sceneAnalyzer / -Plume.enhancer).
 */
object Providers {
    private val analyzers: Map<String, () -> SceneAnalyzerProvider> = mapOf(
        "heuristic" to { HeuristicSceneAnalyzer() }
    )
    private val enhancers: Map<String, () -> ImageEnhancerProvider> = mapOf(
        "heuristic" to { HeuristicImageEnhancer() }
    )

    val sceneAnalyzer: SceneAnalyzerProvider
        get() = (analyzers[BuildConfig.SCENE_ANALYZER_ID] ?: analyzers.getValue("heuristic"))()

    val imageEnhancer: ImageEnhancerProvider
        get() = (enhancers[BuildConfig.IMAGE_ENHANCER_ID] ?: enhancers.getValue("heuristic"))()
}
