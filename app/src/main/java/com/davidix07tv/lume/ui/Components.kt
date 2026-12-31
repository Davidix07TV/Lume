package com.davidix07tv.lume.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.davidix07tv.lume.ui.theme.LumeAmber
import com.davidix07tv.lume.ui.theme.LumeMuted
import com.davidix07tv.lume.ui.theme.LumeSurface
import com.davidix07tv.lume.ui.theme.LumeSurfaceHigh
import com.davidix07tv.lume.ui.theme.LumeText
import com.davidix07tv.lume.ui.theme.scoreColor
import kotlin.math.max

/** Anello circolare con lo Spot Score 0–100. */
@Composable
fun ScoreRing(
    score: Int,
    modifier: Modifier = Modifier,
    sizeDp: Int = 62,
    showLabel: Boolean = false
) {
    Box(modifier = modifier.size(sizeDp.dp), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val inset = 4.dp.toPx()
            val diameter = size.minDimension - inset * 2
            val radius = diameter / 2
            val center = Offset(size.width / 2, size.height / 2)
            val arcColor = scoreColor(score)
            drawArc(
                color = Color.White.copy(alpha = 0.14f),
                startAngle = -90f, sweepAngle = 360f, useCenter = false,
                topLeft = Offset(center.x - radius, center.y - radius),
                size = androidx.compose.ui.geometry.Size(diameter, diameter),
                style = Stroke(width = 4.dp.toPx())
            )
            val sweep = 360f * (score.coerceIn(0, 100) / 100f)
            drawArc(
                color = arcColor,
                startAngle = -90f, sweepAngle = max(1f, sweep), useCenter = false,
                topLeft = Offset(center.x - radius, center.y - radius),
                size = androidx.compose.ui.geometry.Size(diameter, diameter),
                style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round)
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = score.toString(),
                color = LumeText,
                fontSize = (sizeDp * 0.34).sp,
                fontWeight = FontWeight.SemiBold,
                lineHeight = (sizeDp * 0.36).sp
            )
            if (showLabel) {
                Text(
                    text = "SPOT",
                    color = LumeMuted,
                    fontSize = 8.sp,
                    letterSpacing = 1.sp
                )
            }
        }
    }
}

@Composable
fun HintPill(
    text: String,
    modifier: Modifier = Modifier,
    accent: Color = LumeAmber,
    leadingIcon: LumeIcon? = null,
    textColor: Color = LumeText
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(Color(0xCC10141C))
            .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (leadingIcon != null) {
            LumeIcon(leadingIcon, Modifier.size(18.dp), accent)
            Spacer(Modifier.width(8.dp))
        }
        Text(text, color = textColor, fontSize = 14.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
fun CircularControl(
    icon: LumeIcon,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    sizeDp: Int = 48
) {
    Box(
        modifier = modifier
            .size(sizeDp.dp)
            .clip(CircleShape)
            .background(if (active) LumeAmber.copy(alpha = 0.22f) else Color(0x99151A24))
            .border(1.dp, if (active) LumeAmber else Color.White.copy(alpha = 0.14f), CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        LumeIcon(icon, Modifier.size((sizeDp * 0.55).dp), if (active) LumeAmber else LumeText)
    }
}

@Composable
fun PillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    filled: Boolean = false,
    enabled: Boolean = true
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (filled) LumeAmber else LumeSurfaceHigh)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text,
            color = if (filled) Color(0xFF1A1206) else LumeText,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        modifier = modifier.padding(horizontal = 20.dp, vertical = 8.dp),
        color = LumeMuted,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.6.sp
    )
}

@Composable
fun SettingRow(
    title: String,
    subtitle: String? = null,
    enabled: Boolean? = null,
    onToggle: ((Boolean) -> Unit)? = null,
    trailing: @Composable (() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = LumeText, fontSize = 15.sp)
            if (subtitle != null) {
                Spacer(Modifier.height(2.dp))
                Text(subtitle, color = LumeMuted, fontSize = 12.sp)
            }
        }
        Spacer(Modifier.width(12.dp))
        when {
            trailing != null -> trailing()
            enabled != null && onToggle != null -> androidx.compose.material3.Switch(
                checked = enabled,
                onCheckedChange = onToggle
            )
        }
    }
}

@Composable
fun LumeDialogSurface(content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .background(LumeSurface, RoundedCornerShape(20.dp))
            .padding(16.dp)
    ) {
        content()
    }
}
