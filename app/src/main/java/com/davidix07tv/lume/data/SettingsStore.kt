package com.davidix07tv.lume.data

import android.content.Context
import com.davidix07tv.lume.core.CapturePreset

/** Impostazioni persistenti in SharedPreferences (nessun backup cloud). */
class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("lume_settings", Context.MODE_PRIVATE)

    var showGrid: Boolean
        get() = prefs.getBoolean(KEY_GRID, true)
        set(v) = prefs.edit().putBoolean(KEY_GRID, v).apply()

    var autoZoom: Boolean
        get() = prefs.getBoolean(KEY_AUTO_ZOOM, true)
        set(v) = prefs.edit().putBoolean(KEY_AUTO_ZOOM, v).apply()

    var showLevel: Boolean
        get() = prefs.getBoolean(KEY_LEVEL, true)
        set(v) = prefs.edit().putBoolean(KEY_LEVEL, v).apply()

    var haptic: Boolean
        get() = prefs.getBoolean(KEY_HAPTIC, true)
        set(v) = prefs.edit().putBoolean(KEY_HAPTIC, v).apply()

    var preset: CapturePreset
        get() = CapturePreset.fromId(prefs.getString(KEY_PRESET, "auto"))
        set(v) = prefs.edit().putString(KEY_PRESET, v.id).apply()

    var sceneAnalyzerId: String
        get() = prefs.getString(KEY_ANALYZER, "heuristic") ?: "heuristic"
        set(v) = prefs.edit().putString(KEY_ANALYZER, v).apply()

    var enhancerId: String
        get() = prefs.getString(KEY_ENHANCER, "heuristic") ?: "heuristic"
        set(v) = prefs.edit().putString(KEY_ENHANCER, v).apply()

    companion object {
        private const val KEY_AUTO_ZOOM = "auto_zoom"
        private const val KEY_GRID = "show_grid"
        private const val KEY_LEVEL = "show_level"
        private const val KEY_HAPTIC = "haptic"
        private const val KEY_PRESET = "preset"
        private const val KEY_ANALYZER = "scene_analyzer"
        private const val KEY_ENHANCER = "enhancer"
    }
}
