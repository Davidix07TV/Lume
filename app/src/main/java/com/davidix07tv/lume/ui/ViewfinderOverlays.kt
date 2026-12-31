package com.davidix07tv.lume.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import com.davidix07tv.lume.core.GuidanceHint
import com.davidix07tv.lume.core.GuidancePhase
import com.davidix07tv.lume.core.GuidanceState
import com.davidix07tv.lume.core.NormRect
import com.davidix07tv.lume.ui.theme.LumeAmber
import com.davidix07tv.lume.ui.theme.LumeFilmYellow
import com.davidix07tv.lume.ui.theme.LumeText
import com.davidix07tv.lume.ui.theme.LumeWarn

/**
 * Tutti gli elementi del mirino stile Framed: score, griglia, livella,
 * parentesi sul soggetto, cornice guida (scansione ✦ o disegnata a mano)
 * e una sola istruzione alla volta in giallo film.
 */
@Composable
fun BoxScope.ViewfinderOverlays(
    guidance: GuidanceState,
    showGrid: Boolean,
    showLevel: Boolean,
    scanFrame: NormRect? = null,
    customFrame: NormRect? = null,
    drawingFrame: NormRect? = null,
    onClearCustomFrame: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.matchParentSize()) {
        val w = size.width
        val h = size.height
        if (showGrid) drawThirds(w, h)
        guidance.subject?.let { drawSubjectBrackets(it, w, h) }
        guidance.suggestedCrop?.let { drawFrameGuide(it, w, h, dashed = false) }
        scanFrame?.let { drawFrameGuide(it, w, h, dashed = false) }
        customFrame?.let { drawFrameGuide(it, w, h, dashed = false) }
        drawingFrame?.let { drawFrameGuide(it, w, h, dashed = true) }
        if (showLevel) drawLevel(guidance.horizonTiltDeg, guidance.horizonConfidence, w, h)
    }

    Box(
        modifier = Modifier
            .align(Alignment.TopStart)
            .padding(start = 16.dp, top = 18.dp)
    ) {
        ScoreRing(guidance.score, showLabel = true)
    }
    if (guidance.note != null) {
        HintPill(
            text = guidance.note,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(end = 16.dp, top = 24.dp),
            accent = LumeWarn
        )
    }

    if (customFrame != null) {
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 66.dp)
                .clickable(onClick = onClearCustomFrame)
        ) {
            HintPill(text = "✕ Cornice tua", accent = LumeFilmYellow, textColor = LumeFilmYellow)
        }
    }

    val ready = guidance.phase == GuidancePhase.READY
    val suggest = guidance.phase == GuidancePhase.SUGGEST
    HintPill(
        text = if (ready) {
            "Scatta ora · ${guidance.score}"
        } else {
            guidance.hint.arrow() + guidance.message
        },
        accent = if (ready) LumeFilmYellow else LumeAmber,
        textColor = if (ready || suggest || guidance.phase == GuidancePhase.GUIDE) {
            LumeFilmYellow
        } else {
            LumeText
        },
        leadingIcon = when {
            ready -> LumeIcon.CHECK
            suggest -> LumeIcon.SCAN
            else -> null
        },
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .padding(bottom = 208.dp)
    )
}


private fun GuidanceHint.arrow(): String = when (this) {
    GuidanceHint.LEFT -> "← "
    GuidanceHint.RIGHT -> "→ "
    GuidanceHint.TILT_UP -> "↑ "
    GuidanceHint.TILT_DOWN -> "↓ "
    GuidanceHint.ROTATE_LEFT -> "⟲ "
    GuidanceHint.ROTATE_RIGHT -> "⟳ "
    GuidanceHint.FIND_SUBJECT -> "✦ "
    else -> ""
}

private fun DrawScope.drawThirds(w: Float, h: Float) {
    val color = Color.White.copy(alpha = 0.16f)
    for (i in 1..2) {
        val x = w * i / 3f
        val y = h * i / 3f
        drawLine(color, Offset(x, 0f), Offset(x, h), 1.dp.toPx())
        drawLine(color, Offset(0f, y), Offset(w, y), 1.dp.toPx())
    }
}

/** Parentesi agli angoli attorno al soggetto tracciato. */
private fun DrawScope.drawSubjectBrackets(rect: NormRect, w: Float, h: Float) {
    drawBrackets(rect, w, h, LumeFilmYellow.copy(alpha = 0.85f), 1.8.dp.toPx(), 0.16f)
}

private fun DrawScope.drawBrackets(
    rect: NormRect,
    w: Float,
    h: Float,
    color: Color,
    widthPx: Float,
    lenFactor: Float
) {
    val left = rect.x * w
    val top = rect.y * h
    val right = rect.right * w
    val bottom = rect.bottom * h
    val len = minOf(rect.w * w, rect.h * h) * lenFactor
    val corners = listOf(
        Triple(Offset(left, top), Offset(left + len, top), Offset(left, top + len)),
        Triple(Offset(right, top), Offset(right - len, top), Offset(right, top + len)),
        Triple(Offset(left, bottom), Offset(left + len, bottom), Offset(left, bottom - len)),
        Triple(Offset(right, bottom), Offset(right - len, bottom), Offset(right, bottom - len))
    )
    for ((p, hEnd, vEnd) in corners) {
        drawLine(color, p, hEnd, widthPx, StrokeCap.Round)
        drawLine(color, p, vEnd, widthPx, StrokeCap.Round)
    }
}

/**
 * Cornice guida stile Framed: rettangolo arrotondato giallo, tacche spesse
 * agli angoli, datum centrale tratteggiato e mirino al centro.
 */
private fun DrawScope.drawFrameGuide(rect: NormRect, w: Float, h: Float, dashed: Boolean) {
    val left = rect.x * w
    val top = rect.y * h
    val box = Size(rect.w * w, rect.h * h)
    val right = left + box.width
    val bottom = top + box.height
    val color = LumeFilmYellow.copy(alpha = if (dashed) 0.75f else 0.95f)
    val strokeWidth = 2.dp.toPx()
    val effect = if (dashed) {
        PathEffect.dashPathEffect(floatArrayOf(10.dp.toPx(), 8.dp.toPx()))
    } else {
        null
    }
    drawRoundRect(
        color = color,
        topLeft = Offset(left, top),
        size = box,
        cornerRadius = CornerRadius(16.dp.toPx()),
        style = Stroke(width = strokeWidth, pathEffect = effect)
    )
    if (!dashed) {
        // Tacche d'angolo più spesse, come i segni di crop delle fotocamere pellicola.
        drawBrackets(rect, w, h, color, 3.dp.toPx(), 0.14f)
        // Datum centrale tratteggiato (orizzontale e verticale).
        val cx = left + box.width / 2f
        val cy = top + box.height / 2f
        val dash = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 7.dp.toPx()))
        val datumColor = color.copy(alpha = 0.75f)
        drawLine(datumColor, Offset(left + 10.dp.toPx(), cy), Offset(right - 10.dp.toPx(), cy), 1.2.dp.toPx(), pathEffect = dash)
        drawLine(datumColor, Offset(cx, top + 10.dp.toPx()), Offset(cx, bottom - 10.dp.toPx()), 1.2.dp.toPx(), pathEffect = dash)
        // Mirino centrale: cerchio e quattro tacche.
        val r = 9.dp.toPx()
        drawCircle(datumColor, radius = r, center = Offset(cx, cy), style = Stroke(width = 1.4.dp.toPx()))
        val tick = 6.dp.toPx()
        val gap = r + 3.dp.toPx()
        drawLine(datumColor, Offset(cx - gap - tick, cy), Offset(cx - gap, cy), 1.4.dp.toPx(), StrokeCap.Round)
        drawLine(datumColor, Offset(cx + gap, cy), Offset(cx + gap + tick, cy), 1.4.dp.toPx(), StrokeCap.Round)
        drawLine(datumColor, Offset(cx, cy - gap - tick), Offset(cx, cy - gap), 1.4.dp.toPx(), StrokeCap.Round)
        drawLine(datumColor, Offset(cx, cy + gap), Offset(cx, cy + gap + tick), 1.4.dp.toPx(), StrokeCap.Round)
    }
}

private fun DrawScope.drawLevel(tiltDeg: Float, confidence: Float, w: Float, h: Float) {
    val active = confidence > 0.45f && kotlin.math.abs(tiltDeg) > 3.2f
    val color = if (active) LumeWarn.copy(alpha = 0.9f) else Color.White.copy(alpha = 0.42f)
    val cy = h * 0.5f
    val half = w * 0.22f
    rotate(tiltDeg, pivot = Offset(w / 2f, cy)) {
        drawLine(color, Offset(w / 2f - half, cy), Offset(w / 2f - 28.dp.toPx(), cy), 1.5.dp.toPx())
        drawLine(color, Offset(w / 2f + 28.dp.toPx(), cy), Offset(w / 2f + half, cy), 1.5.dp.toPx())
        val p = Path().apply {
            moveTo(w / 2f, cy - 6.dp.toPx())
            lineTo(w / 2f + 5.dp.toPx(), cy)
            lineTo(w / 2f - 5.dp.toPx(), cy)
            lineTo(w / 2f, cy + 6.dp.toPx())
            close()
        }
        drawPath(p, color)
    }
}
