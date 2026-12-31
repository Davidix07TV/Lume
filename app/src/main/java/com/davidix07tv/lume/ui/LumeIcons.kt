package com.davidix07tv.lume.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

enum class LumeIcon {
    SHUTTER, TORCH, FLIP, GRID, LEVEL, GALLERY, SETTINGS,
    CLOSE, CHECK, COMPARE, SHARE, DELETE, REFINE, ZOOM_IN, ZOOM_OUT, SCAN
}

/** Icone vettoriali disegnate a mano: nessuna dipendenza aggiuntiva. */
@Composable
fun LumeIcon(
    icon: LumeIcon,
    modifier: Modifier = Modifier,
    tint: Color = Color.White
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val c = Offset(w / 2f, h / 2f)
        val r = minOf(w, h) * 0.36f
        val stroke = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round)
        when (icon) {
            LumeIcon.SHUTTER -> {
                drawCircle(color = tint, radius = r, style = Stroke(width = 2.dp.toPx()))
                drawCircle(color = tint, radius = r * 0.72f)
            }
            LumeIcon.TORCH -> {
                val p = Path().apply {
                    moveTo(c.x - r * 0.45f, c.y - r * 0.6f)
                    lineTo(c.x + r * 0.45f, c.y - r * 0.6f)
                    lineTo(c.x + r * 0.25f, c.y + r * 0.1f)
                    lineTo(c.x + r * 0.1f, c.y + r * 0.1f)
                    lineTo(c.x + r * 0.1f, c.y + r * 0.75f)
                    lineTo(c.x - r * 0.1f, c.y + r * 0.75f)
                    lineTo(c.x - r * 0.1f, c.y + r * 0.1f)
                    lineTo(c.x - r * 0.25f, c.y + r * 0.1f)
                    close()
                }
                drawPath(p, tint)
            }
            LumeIcon.FLIP -> {
                drawArc(
                    color = tint, startAngle = 200f, sweepAngle = 260f,
                    useCenter = false, topLeft = Offset(c.x - r, c.y - r),
                    size = Size(r * 2, r * 2), style = stroke
                )
                drawCircle(color = tint, radius = 2.2.dp.toPx(), center = Offset(c.x + r * 0.85f, c.y - r * 0.4f))
            }
            LumeIcon.GRID -> {
                val box = r * 1.9f
                val tl = Offset(c.x - box / 2, c.y - box / 2)
                drawRect(color = tint, topLeft = tl, size = Size(box, box), style = stroke)
                drawLine(tint, Offset(c.x - box / 6, tl.y), Offset(c.x - box / 6, tl.y + box), 1.5.dp.toPx())
                drawLine(tint, Offset(c.x + box / 6, tl.y), Offset(c.x + box / 6, tl.y + box), 1.5.dp.toPx())
                drawLine(tint, Offset(tl.x, c.y - box / 6), Offset(tl.x + box, c.y - box / 6), 1.5.dp.toPx())
                drawLine(tint, Offset(tl.x, c.y + box / 6), Offset(tl.x + box, c.y + box / 6), 1.5.dp.toPx())
            }
            LumeIcon.LEVEL -> {
                drawLine(tint, Offset(c.x - r, c.y), Offset(c.x + r, c.y), 1.5.dp.toPx())
                drawLine(tint, Offset(c.x, c.y - r * 0.55f), Offset(c.x, c.y + r * 0.55f), 1.5.dp.toPx())
                drawCircle(color = tint, radius = r * 0.45f, style = stroke)
            }
            LumeIcon.GALLERY -> {
                val box = r * 1.8f
                drawRect(
                    color = tint,
                    topLeft = Offset(c.x - box / 2, c.y - box / 2),
                    size = Size(box, box), style = stroke
                )
                drawCircle(color = tint, radius = r * 0.2f, center = Offset(c.x - r * 0.35f, c.y - r * 0.3f))
                drawLine(tint, Offset(c.x - box / 2, c.y + box / 3), Offset(c.x + box / 2, c.y - box / 6), 1.5.dp.toPx())
            }
            LumeIcon.SETTINGS -> {
                drawCircle(color = tint, radius = r * 0.9f, style = stroke)
                drawCircle(color = tint, radius = r * 0.32f, style = stroke)
                for (a in 0..3) {
                    val ang = a * Math.PI / 2
                    drawLine(
                        tint,
                        Offset(c.x + Math.cos(ang).toFloat() * r * 0.55f, c.y + Math.sin(ang).toFloat() * r * 0.55f),
                        Offset(c.x + Math.cos(ang).toFloat() * r * 1.05f, c.y + Math.sin(ang).toFloat() * r * 1.05f),
                        1.8.dp.toPx()
                    )
                }
            }
            LumeIcon.CLOSE -> {
                val d = r * 0.7f
                drawLine(tint, Offset(c.x - d, c.y - d), Offset(c.x + d, c.y + d), 2.dp.toPx())
                drawLine(tint, Offset(c.x + d, c.y - d), Offset(c.x - d, c.y + d), 2.dp.toPx())
            }
            LumeIcon.CHECK -> {
                drawLine(tint, Offset(c.x - r * 0.7f, c.y), Offset(c.x - r * 0.15f, c.y + r * 0.55f), 2.2.dp.toPx())
                drawLine(tint, Offset(c.x - r * 0.15f, c.y + r * 0.55f), Offset(c.x + r * 0.8f, c.y - r * 0.55f), 2.2.dp.toPx())
            }
            LumeIcon.COMPARE -> {
                val box = r * 1.8f
                val tl = Offset(c.x - box / 2, c.y - box / 2)
                drawRect(color = tint, topLeft = tl, size = Size(box, box), style = stroke)
                drawLine(tint, Offset(c.x, tl.y), Offset(c.x, tl.y + box), 1.8.dp.toPx())
            }
            LumeIcon.SHARE -> {
                drawLine(tint, Offset(c.x - r * 0.6f, c.y + r * 0.5f), Offset(c.x + r * 0.6f, c.y - r * 0.5f), 1.8.dp.toPx())
                drawCircle(color = tint, radius = r * 0.25f, center = Offset(c.x + r * 0.65f, c.y - r * 0.55f))
                drawCircle(color = tint, radius = r * 0.25f, center = Offset(c.x - r * 0.65f, c.y + r * 0.55f))
                drawCircle(color = tint, radius = r * 0.25f, center = Offset(c.x + r * 0.55f, c.y + r * 0.65f))
            }
            LumeIcon.DELETE -> {
                drawRect(
                    color = tint,
                    topLeft = Offset(c.x - r * 0.65f, c.y - r * 0.55f),
                    size = Size(r * 1.3f, r * 1.3f), style = stroke
                )
                drawLine(tint, Offset(c.x - r * 0.85f, c.y - r * 0.75f), Offset(c.x + r * 0.85f, c.y - r * 0.75f), 1.8.dp.toPx())
            }
            LumeIcon.REFINE -> {
                val box = r * 1.6f
                val tl = Offset(c.x - box / 2, c.y - box / 2)
                drawLine(tint, tl, Offset(tl.x + box * 0.35f, tl.y), 2.dp.toPx())
                drawLine(tint, tl, Offset(tl.x, tl.y + box * 0.35f), 2.dp.toPx())
                drawLine(tint, Offset(tl.x + box, tl.y + box), Offset(tl.x + box * 0.65f, tl.y + box), 2.dp.toPx())
                drawLine(tint, Offset(tl.x + box, tl.y + box), Offset(tl.x + box, tl.y + box * 0.65f), 2.dp.toPx())
            }
            LumeIcon.ZOOM_IN, LumeIcon.ZOOM_OUT -> {
                drawCircle(color = tint, radius = r * 0.65f, style = stroke)
                drawLine(tint, Offset(c.x + r * 0.45f, c.y + r * 0.45f), Offset(c.x + r, c.y + r), 2.dp.toPx())
                drawLine(tint, Offset(c.x - r * 0.35f, c.y), Offset(c.x + r * 0.35f, c.y), 1.8.dp.toPx())
                if (icon == LumeIcon.ZOOM_IN) {
                    drawLine(tint, Offset(c.x, c.y - r * 0.35f), Offset(c.x, c.y + r * 0.35f), 1.8.dp.toPx())
                }
            }
            LumeIcon.SCAN -> {
                // Stella a quattro punte ✦: il simbolo della scansione.
                val inner = r * 0.22f
                val p = Path().apply {
                    moveTo(c.x, c.y - r)
                    lineTo(c.x + inner, c.y - inner)
                    lineTo(c.x + r, c.y)
                    lineTo(c.x + inner, c.y + inner)
                    lineTo(c.x, c.y + r)
                    lineTo(c.x - inner, c.y + inner)
                    lineTo(c.x - r, c.y)
                    lineTo(c.x - inner, c.y - inner)
                    close()
                }
                drawPath(p, tint)
            }
        }
    }
}
