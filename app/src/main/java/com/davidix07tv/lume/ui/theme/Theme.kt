package com.davidix07tv.lume.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val LumeBackground = Color(0xFF0B0D12)
val LumeSurface = Color(0xFF151922)
val LumeSurfaceHigh = Color(0xFF1F2531)
val LumeAmber = Color(0xFFF0B65A)
/** Giallo "pellicola" stile Framed: istruzioni, cornice guida, scatto pronto, Scan. */
val LumeFilmYellow = Color(0xFFFFD21F)
val LumeAmberSoft = Color(0x33F0B65A)
val LumeGood = Color(0xFF7ADFA0)
val LumeWarn = Color(0xFFF6C460)
val LumeBad = Color(0xFFFF8A7A)
val LumeText = Color(0xFFF2F4F8)
val LumeMuted = Color(0xFF9AA3B2)

private val DarkScheme = darkColorScheme(
    primary = LumeAmber,
    onPrimary = Color(0xFF1A1206),
    secondary = LumeGood,
    background = LumeBackground,
    surface = LumeSurface,
    surfaceContainerHighest = LumeSurfaceHigh,
    onBackground = LumeText,
    onSurface = LumeText,
    onSurfaceVariant = LumeMuted,
    error = LumeBad
)

@Composable
fun LumeTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkScheme,
        content = content
    )
}

fun scoreColor(score: Int): Color = when {
    score >= 86 -> LumeGood
    score >= 68 -> LumeWarn
    else -> LumeBad
}
