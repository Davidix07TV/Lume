package com.davidix07tv.lume.core

/** Preset di miglioramento on-device applicati all'anteprima e al salvataggio. */
enum class CapturePreset(val id: String, val label: String) {
    AUTO("auto", "Auto"),
    NATURALE("naturale", "Naturale"),
    VIVIDO("vivido", "Vivido"),
    MONO("mono", "Bianco e Nero");

    companion object {
        fun fromId(id: String?): CapturePreset =
            entries.firstOrNull { it.id == id } ?: AUTO
    }
}
