package com.davidix07tv.lume.core

/** Contratti dei provider AI: nuclei puri Kotlin, sostituibili via BuildConfig. */
interface SceneAnalyzerProvider {
    val id: String
    val version: String
    fun analyze(
        argb: IntArray,
        width: Int,
        height: Int,
        previous: SceneAnalysis? = null
    ): SceneAnalysis
}

interface ImageEnhancerProvider {
    val id: String
    val version: String
    fun enhance(
        argb: IntArray,
        width: Int,
        height: Int,
        preset: CapturePreset
    ): IntArray
}
